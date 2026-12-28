"""Provision only the dedicated local demo Dify runtime. Never print credentials."""
import argparse
import base64
import http.cookiejar
import json
import os
from pathlib import Path
import secrets
import subprocess
import time
import urllib.request as net
from urllib.error import HTTPError, URLError
from workflows import HERE, SCENES, build, variable

HOST = 'http://127.0.0.1:18400'
ROOT = Path.home()/'.wenshu-local-ai'
EMAIL = 'teacher-local@example.com'

def create(path, data):
    with path.open('x',encoding='utf8') as f:
        f.write(data)

def console(password, email, initialize):
    jar = http.cookiejar.CookieJar()
    client = net.build_opener(net.ProxyHandler({}),net.HTTPCookieProcessor(jar))
    def post(path, data=None):
        headers = {'Content-Type':'application/json','Origin':HOST}
        for cookie in jar:
            if 'csrf' in cookie.name:
                headers['X-CSRF-Token'] = cookie.value
        req = net.Request(HOST+'/console/api/'+path, headers=headers,
                          data=None if data is None else json.dumps(data).encode())
        with client.open(req,timeout=45) as res:
            return json.load(res)
    user = dict(email=email,password=password)
    if initialize and post('setup')['step']=='not_started':
        post('init',dict(password=password))
        post('setup',dict(user,name='Teacher',language='zh-Hans'))
    post('login',dict(user,password=base64.b64encode(password.encode()).decode(),
                      language='zh-Hans',remember_me=True))
    return post

def publish(post, root, names):
    for name in names:
        out = root/(name+'.key')
        if out.is_file() and out.stat().st_size:
            print(SCENES[name][2], '保留已有配置')
            continue
        imported = post('apps/imports',dict(mode='yaml-content',yaml_content=build(name)))
        app = imported['app_id']
        if not app:
            raise RuntimeError('工作流导入失败，请核对 Dify 版本')
        post('apps/'+app+'/workflows/publish',{'marked_name':'wenshu-local'})
        create(out,post('apps/'+app+'/api-keys',{})['token'])
        print(SCENES[name][2], '已发布到本机')

def configure(root):
    env = dict(AI_ENABLED='true',AI_PROVIDER='DIFY',SMART_COURSE_DIFY_BASE_URL=HOST+'/v1',
               AI_SCENES_HOMEWORK_ALLOW_FILES='false',TEACHING_LOCAL_MODEL='true')
    for name in SCENES:
        key = root/(name+'.key')
        ok = key.is_file() and bool(key.read_text().strip())
        env['AI_SCENES_'+name.upper()+'_PROVIDER'] = 'DIFY' if ok else 'DISABLED'
        if ok:
            env[variable(name)] = key.read_text().strip()
    return env

def compose(*args):
    subprocess.run(['docker','compose','--env-file',str(ROOT/'.env'),'-f',str(HERE/'compose.yaml'),*args],
                   check=True,cwd=ROOT)

def install():
    ROOT.mkdir(mode=0o700, exist_ok=True)
    if ROOT.is_symlink():
        raise RuntimeError('密钥目录不能是符号链接')
    if os.name == 'posix':
        ROOT.chmod(0o700)
    if not (ROOT/'.env').exists():
        fields = ['DB_PASSWORD','REDIS_PASSWORD','SECRET_KEY','PLUGIN_DAEMON_KEY','INNER_API_KEY','CODE_EXECUTION_API_KEY']
        create(ROOT/'.env',''.join(k+'='+secrets.token_hex(24)+'\n' for k in fields)+'INIT_PASSWORD=Aa9'+secrets.token_hex(10)+'\n')
    compose('up','-d')
    for i in range(240):
        try:
            with net.build_opener(net.ProxyHandler({})).open(HOST+'/health',timeout=2) as res:
                if json.load(res).get('status')=='ok':
                    break
        except (OSError, ValueError):
            pass
        time.sleep(1)
    else:
        raise RuntimeError('Dify 未就绪，请检查 Docker 日志')
    env = dict(line.split('=',1) for line in (ROOT/'.env').read_text().splitlines())
    publish(console(env['INIT_PASSWORD'], EMAIL, True),ROOT,SCENES)

def check():
    client = net.build_opener(net.ProxyHandler({}))
    with client.open('http://127.0.0.1:18402/',timeout=4) as res:
        if res.read(50)!=b'wenshu-local-7':
            raise RuntimeError('请先启动本项目的 model.py')
    env = configure(ROOT)
    for name in SCENES:
        if variable(name) not in env:
            raise RuntimeError('缺少工作流，请先执行 install')
        req = net.Request(HOST+'/v1/parameters',headers={'Authorization':'Bearer '+env[variable(name)]})
        with client.open(req,timeout=8) as res:
            fields = {v.get('variable') for item in json.load(res)['user_input_form'] for v in item.values()}
            if fields != {'system_prompt',SCENES[name][1]}:
                raise RuntimeError('工作流参数不匹配 '+name)
            print(SCENES[name][2], '已连接，输入字段一致')

if __name__=='__main__':
    os.umask(0o077)
    p = argparse.ArgumentParser()
    p.add_argument('action', choices=['install','check','start','stop'])
    task = p.parse_args().action
    try:
        if task=='install':
            install()
        elif task=='stop':
            compose('stop')
        else:
            check()
            if task=='start':
                backend = HERE.parents[2]/'backend'
                jar = backend/'target/backend-0.0.1-SNAPSHOT.jar'
                if not jar.is_file():
                    raise RuntimeError('请先打包 Java 后端')
                subprocess.run(['java','-jar',str(jar)],cwd=backend,check=True,
                               env=dict(os.environ,**configure(ROOT),SERVER_ADDRESS='127.0.0.1'))
    except (HTTPError,URLError,OSError,RuntimeError,subprocess.CalledProcessError,KeyError) as error:
        raise SystemExit('本地服务未就绪，请核对端口、Docker 和模型。'+str(error))
