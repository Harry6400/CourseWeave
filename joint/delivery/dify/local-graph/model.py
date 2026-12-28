"""Loopback-only, bounded text inference for the local course workflows."""
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from threading import Lock
import json
import re
import sys
import os
from pathlib import Path
if os.name=='nt' and (Path(sys.executable).parent.parent/'java/bin').is_dir():
    _runtime = os.add_dll_directory(str(Path(sys.executable).parent.parent/'java/bin'))
from llama_cpp import Llama, LlamaGrammar

PREFIXES = ('从本次材料正文提取课程知识点。', '你是课程目录识别助手', '你是课程知识图谱助手',
            '你是《Python编程与数据分析基础》的课程答疑助理', '你是智能组卷助手',
            '你是文枢智慧课程平台的个性化学习内容推荐助手', '评阅 Python 本科课程',
            '你是文枢智慧课程平台的主观题批改助手', '你是文枢智慧课程平台的作业批改助手')

def prompt(data):
    system, user = data['messages']
    if (data['model'] != 'Qwen3-4B-Instruct-2507' or data['temperature'] not in (.2,.7) or not 1 <= data['max_tokens'] <= 4096
            or system['role'] != 'system' or user['role'] != 'user'
            or not system['content'].startswith(PREFIXES) or not user['content'].strip()
            or any('<|im_' in m['content'] for m in (system, user))):
        raise ValueError()
    grammar = None
    if system['content'].startswith('评阅 Python 本科课程'):
        # The small local model tends to repeat the entire schema as its answer.
        # Keep the assessment rules, present a compact example of the field types,
        # and leave all evidence and scoring checks to the existing Java validators.
        rules, sep, rest = system['content'].partition('仅输出符合以下结构的 JSON ')
        if sep:
            schema, end = json.JSONDecoder().raw_decode(rest)
            def sample(field):
                kind = field['type']
                if kind == 'object':
                    return {key:sample(value) for key,value in field['properties'].items()}
                if kind == 'array':
                    return [sample(field['items'])] if field['items']['type']=='object' else []
                if kind in ('integer','number'):
                    return 0
                return field.get('enum',['文字'])[0]
            shape = sample(schema)
            if 'dimensions' in shape:
                shape['dimensions'] = [dict(shape['dimensions'][0],dimensionCode=c) for c in 'RLKI']
            if 'teacherNote' not in json.loads(user['content']):
                shape.pop('teacherReply',None)
            # Rebuild only plain primitive/object/array types. Never resolve schema references.
            def constrained(field,depth=0):
                if depth > 6:
                    raise ValueError()
                kind = field['type']
                if kind == 'object':
                    props = {k:constrained(v,depth+1) for k,v in field['properties'].items()
                             if k.isascii() and k.isalpha() and (depth or k in shape)}
                    for key, value in props.items():
                        if key in ('name','comment','analysis','reason','issue','overallComment','teacherReply','strengths','issues','improvement') and value.get('type') == 'string':
                            value['minLength'] = 1
                    return dict(type=kind,properties=props,required=list(props),additionalProperties=False)
                if kind == 'array':
                    return dict(type=kind,items=constrained(field['items'],depth+1))
                if kind not in ('number','integer','string'):
                    raise ValueError()
                return dict(type=kind)
            spec = constrained(schema)
            material = json.loads(user['content'])
            if material.get('reviewHistory'):
                # In a short context the previous prose tends to be copied verbatim.
                # Keep the teacher's question, the prior marks and all original answers.
                material['reviewHistory'] = [
                    {key:row[key] for key in ('teacherNote','score') if key in row}
                    for row in material['reviewHistory']]
                note = material.pop('teacherNote', '')
                material['teacherNote'] = note
                user = dict(user, content=json.dumps(material,ensure_ascii=False))
            fields = spec['properties']
            for key in ('questions','dimensions','knowledgePoints'):
                if key not in fields:
                    continue
                count = 4 if key == 'dimensions' else len(material[key])
                if count > 100:
                    raise ValueError()
                if count:
                    fields[key].update(minItems=count,maxItems=count)
                else:
                    fields[key] = {'const':[]}
            # Constrain short submissions to exact passages, never manufacture
            # or repair quotations after generation. Longer texts still go
            # through the same Java substring checks.
            if 'dimensions' in fields:
                blocks = material['submitText']
                if sum(len(b['text']) for b in blocks) <= 1200:
                    quotes = []
                    for block in blocks:
                        for part in re.split(r'[，。！？；\n]',block['text']):
                            part = part.strip()
                            # Prefer intact clauses over a trailing mid-word cutoff.
                            for end in range(len(part),0,-15):
                                piece = part[max(end-16,0):end]
                                if len(piece)>=4:
                                    quotes.append(piece)
                    if quotes:
                        fields['dimensions']['items']['properties']['evidence']['enum'] = list(dict.fromkeys(quotes))
            if 'questions' in fields:
                ids = [q['questionId'] for q in material['questions']]
                if not all(type(i) is int for i in ids):
                    raise ValueError()
                fields['questions']['items']['properties']['questionId']['enum'] = ids
                points = fields['questions']['items']['properties']['gradingPoints']
                points.update(minItems=1,maxItems=12)
                if len(ids)==1 and not material['questions'][0].get('points'):
                    points['maxItems'] = 1
                    points['items']['properties']['maxScore']={'const':material['questions'][0]['maxScore']}
            grammar = LlamaGrammar.from_json_schema(json.dumps(spec),verbose=False)
            system = dict(system,content=rules+rest[end:]+'\n只输出一个 JSON 对象。下方仅示范字段类型，编号、得分和文字须按本次材料填写。每道题的 comment 给学生一句具体反馈，analysis 解释依据，均不得留空。无问题的字符串填“无”，无知识点时 knowledgePoints 返回空数组。所有字段都要保留。复核时先逐字检查所有输入、输出和边界用例。不得将额外用例当作必答点。任务要求不是学生已做到的证据。没有展示代码或实际输出时，只能描述学生自述，明确写出无法验证，不得断言使用了什么语句、运行通过或结果正确。指出缺漏前通读全部作答，不因同义表达、篇幅或未要求的扩展扣分。\n'+json.dumps(shape,ensure_ascii=False))
    return ''.join('<|im_start|>'+m['role']+'\n'+m['content']+'<|im_end|>\n' for m in (system,user))+'<|im_start|>assistant\n', grammar

class Local(BaseHTTPRequestHandler):
    def do_GET(self):
        self.send_response(200)
        self.end_headers()
        self.wfile.write(b'wenshu-local-7')

    def do_POST(self):
        try:
            n = int(self.headers['Content-Length'])
            if self.path != '/v1/chat/completions' or not 0 < n <= 180000:
                return self.send_error(400)
            request = json.loads(self.rfile.read(n))
            if not inference.acquire(timeout=5):
                return self.send_error(503, 'Local model busy')
            try:
                text, grammar = prompt(request)
                available = model.n_ctx() - len(model.tokenize(text.encode()))
                if available < 768:
                    return self.send_error(413)
                model.reset()
                out = model.create_completion(text, grammar=grammar, temperature=.2, seed=21, max_tokens=min(4096,available),
                                              stop=['<|im_end|>'])
                body = json.dumps({'choices':[{'message':{'role':'assistant','content':out['choices'][0]['text']}}],
                                   'usage':out['usage']},ensure_ascii=False).encode()
            finally:
                inference.release()
        except (ValueError, KeyError, TypeError, AttributeError):
            return self.send_error(400)
        self.send_response(200)
        self.send_header('Content-Type','application/json; charset=utf-8')
        self.send_header('Content-Length',str(len(body)))
        self.end_headers()
        self.wfile.write(body)

if __name__ == '__main__':
    if '--managed' in sys.argv:
        from threading import Thread
        def monitor():
            sys.stdin.buffer.read(1)
            os._exit(0)
        Thread(target=monitor, daemon=True).start()
    inference = Lock()
    model = Llama(model_path=sys.argv[1], n_ctx=12288, n_threads=4, n_gpu_layers=-1, verbose=False, seed=21)
    ThreadingHTTPServer(('127.0.0.1',18402), Local).serve_forever()
