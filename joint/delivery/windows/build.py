"""Build reproducible-input Windows demo archives without a local config or account."""
import hashlib
import json
from pathlib import Path
from shutil import copyfile, copytree, ignore_patterns
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_STORED, ZIP_DEFLATED
from seed import fixtures

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parents[1]
PINS = json.loads((HERE/'dependencies.json').read_text(encoding='utf8'))


def digest(path):
    with path.open('rb') as stream:
        value = hashlib.sha256()
        for chunk in iter(lambda:stream.read(1024*1024), b''):
            value.update(chunk)
        return value.hexdigest()


def command(dest, text):
    script = ['@echo off','setlocal','chcp 65001 >nul','cd /d "%~dp0"',
              'set PYTHONUTF8=1',*text,'if errorlevel 1 pause','']
    dest.write_bytes('\r\n'.join(script).encode('ascii'))


def assemble(root, files):
    root.mkdir()
    jar = PROJECT/'backend/target/backend-0.0.1-SNAPSHOT.jar'
    with ZipFile(jar) as app:
        if app.read('BOOT-INF/classes/application.properties') != (PROJECT/'backend/config/application-defaults.properties.example').read_bytes():
            raise ValueError('请使用默认配置清洁构建后端')
        app.getinfo('BOOT-INF/classes/com/smartcourse/backend/config/PortableDemo.class')
    copyfile(jar,root/'course.jar')
    copyfile(files['h2.jar'],root/'h2.jar')
    copytree(PROJECT/'frontend/dist',root/'web',ignore=ignore_patterns('*.map','.DS_Store','.env*'))
    copytree(PROJECT/'cli/wenshu_cli',root/'cli/wenshu_cli',ignore=ignore_patterns('__pycache__','*.pyc','.DS_Store'))
    copyfile(PROJECT/'cli/workbuddy.py',root/'cli/workbuddy.py')
    copyfile(PROJECT/'cli/示例/课前两问.csv',root/'cli/practice.csv')
    (root/'seed.json').write_text(json.dumps(fixtures(),ensure_ascii=False),encoding='utf8')
    for file in ('start.py','README.html','dependencies.json'):
        copyfile(HERE/file,root/file)
    for file in ('setup_local.py','model.py','compose.yaml','workflows.py','graph.yml'):
        copyfile(HERE.parent/'dify/local-graph'/file,root/file)
    with ZipFile(files['jdk.zip']) as jre:
        jre.extractall(root)
        (root/jre.namelist()[0].split('/')[0]).rename(root/'java')
    with ZipFile(files['python.zip']) as python:
        python.extractall(root/'python')
    (root/'python/python311._pth').write_text('python311.zip\n.\n..\n..\\cli\nimport site\n',encoding='ascii')
    py = r'"python\python.exe" -X utf8 -B '
    for name,flags in [('START',''),('BASIC',' --basic'),('DIFY',' --dify')]:
        command(root/(name+'.cmd'),[py+'start.py'+flags])
    command(root/'STOP-DIFY.cmd',[py+'setup_local.py stop'])
    command(root/'WORKBUDDY.cmd',['set WENSHU_TOKEN=','set WENSHU_BASE_URL=http://127.0.0.1:18438',
            'set WENSHU_WEB_PORT=18438',py+r'cli\workbuddy.py config',py+r'cli\workbuddy.py connect --questions cli\practice.csv'])
    for exe in ('java/bin/java.exe','python/python.exe','web/index.html'):
        if not (root/exe).is_file():
            raise ValueError(exe)


def archive(root, target, model=None):
    with ZipFile(target,'w',compression=ZIP_DEFLATED,compresslevel=5) as out:
        for path in sorted(root.rglob('*')):
            if path.is_file():
                out.write(path,path.relative_to(root.parent),compress_type=ZIP_STORED if path.suffix=='.jar' else ZIP_DEFLATED)
        if model:
            out.write(model,'Wenshu/qwen.gguf',compress_type=ZIP_STORED)
    with ZipFile(target) as check:
        bad=check.testzip()
        if bad:
            raise ValueError(bad)
    return digest(target)+'  '+target.name


def build(vendor,model,h2,output):
    files={name:vendor/name for name in PINS}
    files.update({'qwen.gguf':model,'h2.jar':h2})
    for name,path in files.items():
        if digest(path)!=PINS[name]['sha256']:
            raise ValueError('SHA-256 校验失败 '+name)
    output.mkdir(parents=True,exist_ok=True)
    with TemporaryDirectory() as stage:
        root=Path(stage)/'Wenshu'
        assemble(root,files)
        sums=[archive(root,output/'文枢基础版-Win64.zip')]
        for name,path in files.items():
            if name.endswith('.whl'):
                with ZipFile(path) as wheel:
                    for entry in wheel.namelist():
                        if not entry.startswith(('bin/','include/','lib/')) and not entry.endswith('.lib'):
                            wheel.extract(entry,root/'python')
        copyfile(files['redist.exe'],root/'VC_redist.x64.exe')
        copyfile(files['qwen-license'],root/'Qwen-LICENSE.txt')
        sums.append(archive(root,output/'文枢教师版-Win64.zip',model))
    (output/'SHA256SUMS.txt').write_text('\n'.join(sums)+'\n',encoding='utf8')
    copyfile(HERE/'README.html',output/'先读我.html')
    print(*sums,sep='\n')


if __name__=='__main__':
    build(*(Path(arg).resolve() for arg in sys.argv[1:]))
