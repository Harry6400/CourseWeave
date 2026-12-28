"""Build text-only local Dify DSLs from the reviewed graph workflow."""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
SCENES = {
    'graph': ('knowledge-graph', 'course_context', '课件构图'),
    'catalog': ('course-catalog', 'catalog_context', '大纲识别'),
    'chat': ('chat', 'chat_context', '课程答疑'),
    'paper': ('paper-generate', 'paper_context', '选题组卷'),
    'recommendation': ('learning-recommendation', 'recommendation_context', '学习建议'),
    'homework': ('homework-grading', 'homework_context', '作业初评'),
    'exam': ('exam-grading', 'grading_context', '主观题初评'),
}

def variable(scene):
    return 'SMART_COURSE_DIFY_' + SCENES[scene][0].upper().replace('-', '_') + '_WORKFLOW_KEY'

def build(scene):
    _, field, label = SCENES[scene]
    spec = json.loads((HERE / 'graph.yml').read_text(encoding='utf-8').replace('course_context', field))
    spec['app'].update(name='文枢 · '+label, description='本机 Qwen 文本工作流。仅处理获准材料，教师复核后使用。')
    start, pack, model, parse, end = [n['data'] for n in spec['workflow']['graph']['nodes']]
    start['title'] = '课程任务与文本'
    start['variables'][1]['max_length'] = 40000
    pack['title'] = '核对输入并组装模型请求'
    model['title'] = '本机 Qwen · '+label
    parse['title'] = '核对模型响应'
    end['title'] = '返回文枢校验'
    if scene != 'chat':
        parse['code'] = parse['code'].replace('    return {"result":raw}', '''    raw = raw.strip()
    if raw.startswith("```") and raw.endswith("```"):
        raw = raw.split("\\n", 1)[1][:-3].strip()
    if not isinstance(json.loads(raw), dict):
        raise ValueError("需要结构化的对象")
    return {"result":raw}''')
    return json.dumps(spec, ensure_ascii=False, indent=2)

if __name__ == '__main__':
    import argparse
    parser = argparse.ArgumentParser()
    parser.add_argument('out', type=Path, help='新的 DSL 导出目录')
    folder = parser.parse_args().out
    folder.mkdir(parents=True, exist_ok=False)
    for name in SCENES:
        (folder / (name+'.yml')).write_text(build(name), encoding='utf-8')
        print(name, variable(name))
