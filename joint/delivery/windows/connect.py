"""One launch, one local setup form. Credentials go only to the selected service and Java."""
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
from urllib.parse import urlsplit
from urllib.request import Request, build_opener, ProxyHandler, HTTPRedirectHandler
from urllib.error import HTTPError
import json
import re
import secrets
import time
import webbrowser

SCENES = {
    'homework': ('HOMEWORK_GRADING','homework_context','作业批改'),
    'exam': ('EXAM_GRADING','grading_context','主观题批改'),
    'chat': ('CHAT','chat_context','答疑与补练'),
    'graph': ('KNOWLEDGE_GRAPH','course_context','知识图谱'),
    'catalog': ('COURSE_CATALOG','catalog_context','课程目录'),
    'paper': ('PAPER_GENERATE','paper_context','组卷'),
    'recommendation': ('LEARNING_RECOMMENDATION','recommendation_context','学习建议'),
}


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def validate_key(value):
    if not isinstance(value,str) or not re.fullmatch(r'[!-~]{6,500}',value) or '$' in value:
        raise ValueError('请粘贴完整密钥，不加 Bearer 或空格。')
    return value


def endpoint(value):
    if not isinstance(value,str) or len(value)>300 or not re.fullmatch(r'https?://[a-zA-Z0-9.:-]+(?:/[a-zA-Z0-9._~-]+)*/?',value):
        raise ValueError('填写服务 API 的根地址，例如 https://api.dify.ai/v1。')
    url=urlsplit(value)
    if not url.hostname or url.netloc.endswith(':') or url.port==0 or not url.path.rstrip('/').endswith('/v1'):
        raise ValueError('请使用以 /v1 结尾的服务 API 地址。')
    if url.scheme!='https' and url.hostname not in ('127.0.0.1','localhost'):
        raise ValueError('远程服务须使用 HTTPS。')
    return value.rstrip('/')


def parameters(base,key,label):
    request=Request(base+'/parameters',headers={'Authorization':'Bearer '+key})
    try:
        with build_opener(ProxyHandler({}),NoRedirect()).open(request,timeout=8) as response:
            data=json.loads(response.read(1024*1024))
        return {field['variable'] for item in data['user_input_form'] for field in item.values() if 'variable' in field}
    except HTTPError as exc:
        raise ValueError(f'{label}连接失败（HTTP {exc.code}）。请核对应用密钥和服务地址。') from None
    except (OSError,ValueError,KeyError,TypeError,AttributeError):
        raise ValueError(f'{label}未能读取应用参数，请检查网络、证书和服务 API 地址。') from None


def settings(data):
    mode=data.get('mode')
    if mode=='basic':
        return {},'基础模式'
    if mode in ('GEMINI','SILICONFLOW'):
        key=validate_key(data.get('key'))
        env={'AI_ENABLED':'true','AI_PROVIDER':mode,mode+'_API_KEY':key}
        if mode=='SILICONFLOW':
            env['AI_BASE_URL']=endpoint(data.get('base'))
            model=data.get('model','')
            if not isinstance(model,str) or not re.fullmatch(r'[A-Za-z0-9_.:/-]{1,120}',model):
                raise ValueError('请填写服务商提供的模型名称。')
            env['AI_MODEL']=model
        return env,'模型 API · '+('Gemini' if mode=='GEMINI' else env['AI_MODEL'])
    if mode!='DIFY':
        raise ValueError('请选择启动模式。')
    base=endpoint(data.get('base'))
    env=dict(AI_ENABLED='true',AI_PROVIDER='DIFY',SMART_COURSE_DIFY_BASE_URL=base)
    active=[]
    for name,(variable,field,label) in SCENES.items():
        key=data.get(name)
        env['AI_SCENES_'+name.upper()+'_PROVIDER']='DIFY' if key else 'DISABLED'
        if not key:
            continue
        fields=parameters(base,validate_key(key),label)
        if name=='chat' and not fields:
            env['SMART_COURSE_DIFY_APP_KEY']=key
        elif {field,'system_prompt'}<=fields:
            env['SMART_COURSE_DIFY_'+variable+'_WORKFLOW_KEY']=key
        else:
            raise ValueError(f'{label}的输入不匹配。请确认选择了对应应用，并检查 {field} 和 system_prompt。')
        active.append(label)
    if not active:
        raise ValueError('至少填写一个场景的应用密钥。可先只填作业批改。')
    return env,'Dify · '+'、'.join(active)


def choose(open_browser,entry,boot):
    token=secrets.token_urlsafe(32)
    form=Path(__file__).with_name('setup.html').read_bytes()
    result=[]
    class Handler(BaseHTTPRequestHandler):
        def setup(self):
            self.request.settimeout(5)
            super().setup()

        def log_message(self,*args):
            pass

        def send(self,status,body,content='text/plain'):
            self.send_response(status)
            self.send_header('Content-Type',content+'; charset=utf-8')
            self.send_header('Content-Length',str(len(body)))
            self.send_header('Cache-Control','no-store')
            self.send_header('Referrer-Policy','no-referrer')
            self.send_header('X-Frame-Options','DENY')
            self.send_header('Content-Security-Policy',"default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; form-action 'none'; frame-ancestors 'none'")
            self.end_headers()
            self.wfile.write(body)

        def valid(self):
            return self.path=='/'+token and self.headers.get('Host')==address

        def do_GET(self):
            if self.valid():
                self.send(200,form,'text/html')
            else:
                self.send(404,b'')

        def do_POST(self):
            if not self.valid() or self.headers.get('Origin')!=origin or self.headers.get('Content-Type')!='application/json':
                return self.send(403,b'')
            try:
                length=int(self.headers.get('Content-Length','0'))
                if not 0<length<=12000:
                    return self.send(400,b'')
                data=json.loads(self.rfile.read(length))
                if not isinstance(data,dict):
                    return self.send(400,b'')
                selected=settings(data)
            except (json.JSONDecodeError,UnicodeError,RecursionError):
                return self.send(400,b'')
            except ValueError as exc:
                return self.send(400,str(exc).encode())
            try:
                boot(*selected)
            except (OSError,RuntimeError) as exc:
                result.append(exc)
                return self.send(500,'课程未启动，请查看启动窗口和 data/course.log。'.encode())
            result.append(True)
            self.send(200,entry.encode())

    with HTTPServer(('127.0.0.1',0),Handler) as server:
        address='127.0.0.1:'+str(server.server_port)
        origin='http://'+address
        url=origin+'/'+token
        print('选择启动模式，地址仅本次有效。\n'+url,flush=True)
        if open_browser:
            webbrowser.open(url)
        server.timeout=1
        deadline=time.monotonic()+900
        while not result:
            if time.monotonic()>deadline:
                raise RuntimeError('设置页面已超时，请重新打开 START.cmd。')
            server.handle_request()
    if isinstance(result[0],Exception):
        raise result[0]
