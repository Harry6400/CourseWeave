"""Teacher demo launcher. Keep all persistent state separate from the supplied fixtures."""
from contextlib import ExitStack
import connect
import os
from pathlib import Path
import secrets
import shutil
import tempfile
import socket
import subprocess
import sys
import time
import urllib.request
import webbrowser

ROOT = Path(__file__).resolve().parent
PORT = 18438
URL = f'http://127.0.0.1:{PORT}'
JAVA = ROOT/'java/bin/java.exe'
http = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def busy(port):
    with socket.socket() as probe:
        probe.settimeout(.5)
        return probe.connect_ex(('127.0.0.1',port)) == 0


def wait_for(child,url,expected):
    for _ in range(100):
        if child.poll() is not None:
            return False
        try:
            with http.open(url,timeout=2) as response:
                if response.read(100)==expected:
                    return True
        except OSError:
            pass
        time.sleep(1)
    return False


def close(child):
    if child.poll() is None:
        child.stdin.close()
        try:
            child.wait(15)
        except subprocess.TimeoutExpired:
            child.terminate()
            child.wait()


def runtime(stack, env):
    # Some Windows launchers use the ANSI code page to locate java.dll.
    if os.name!='nt' or str(JAVA).isascii():
        return JAVA
    def works(path):
        check=subprocess.run([str(path),'-version'],stdin=subprocess.DEVNULL,
                             stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,
                             timeout=25,env=env)
        return check.returncode==0
    if works(JAVA):
        return JAVA
    print('检测到路径兼容问题，正在临时加载随包运行库。',flush=True)
    folder=Path(stack.enter_context(tempfile.TemporaryDirectory(prefix='Wenshu-',ignore_cleanup_errors=True)))
    destination=folder/'java'
    shutil.copytree(ROOT/'java',destination)
    temp_java=destination/'bin/java.exe'
    if not works(temp_java):
        raise RuntimeError('此电脑无法从当前路径加载 Java。请将整个 Wenshu 文件夹移到可写的纯英文短路径后再启动。')
    return temp_java


def launch():
    os.chdir(ROOT)
    if busy(PORT):
        raise RuntimeError('18438 端口已有服务。请先检查是否已启动文枢。')
    state = ROOT/'data'
    state.mkdir(exist_ok=True)
    account = state/'demo-password.txt'
    if not account.is_file():
        if (state/'course.mv.db').exists():
            raise RuntimeError('原演示库的口令文件缺失，请恢复原 data 目录或另行解压一份。')
        with account.open('x',encoding='ascii') as handle:
            handle.write(secrets.token_hex(8))
    password = account.read_text(encoding='ascii').strip()
    # Never inherit cloud model settings, old class databases, or real mail credentials.
    base = {k:v for k,v in os.environ.items() if not k.upper().startswith(
        ('AI_', 'DIFY_', 'SILICONFLOW_', 'JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS', 'JDK_JAVA_OPTIONS', 'SPRING_', 'SMART_COURSE_', 'WENSHU_', 'TEACHING_', 'SERVER_', 'GEMINI_', 'FILE_UPLOAD_', 'LOADER_'))}
    env = dict(base,SPRING_PROFILES_ACTIVE='portable',SPRING_DATASOURCE_USERNAME='sa',
               SPRING_DATASOURCE_PASSWORD='',SPRING_DATASOURCE_DRIVER_CLASS_NAME='org.h2.Driver',
               SPRING_DATASOURCE_URL='jdbc:h2:file:./data/course;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE,LEVEL',
               SPRING_JPA_HIBERNATE_DDL_AUTO='update',SPRING_WEB_RESOURCES_STATIC_LOCATIONS='file:./web/',
               SMART_COURSE_CATALOG_EDITORS='41001',SMART_COURSE_MAIL_ENABLED='false',
               SERVER_ADDRESS='127.0.0.1',SERVER_PORT=str(PORT),FILE_UPLOAD_DIR='data/uploads',
               AI_ENABLED='false',AI_PROVIDER='DISABLED',AI_SCENES_HOMEWORK_ALLOW_FILES='false',
               TEACHING_LOCAL_MODEL='false',WENSHU_DEMO_PASSWORD=password,WENSHU_MONITOR='1')
    with ExitStack() as stack:
        def start(cmd,params,log):
            output=stack.enter_context((state/log).open('wb'))
            process=subprocess.Popen(cmd,stdin=subprocess.PIPE,stdout=output,stderr=subprocess.STDOUT,env=params)
            stack.callback(close,process)
            return process
        entry=URL+'/teacher/tasks/71022/submissions?studentId=700001&classId=700'
        def boot(options,mode):
            print('正在打开课程，首次启动会初始化演示库。',flush=True)
            server=start([str(runtime(stack,base)),'-Xmx1024m','-Dfile.encoding=UTF-8','-Duser.timezone=Asia/Shanghai',
                          '-cp','course.jar'+os.pathsep+'h2.jar','org.springframework.boot.loader.launch.JarLauncher'],
                         dict(env,**options),'course.log')
            if not wait_for(server,URL+'/portable-ready',b'course-ready'):
                raise RuntimeError('课程服务未就绪。请检查 data/course.log，保留原 data 目录。')
            print('\n文枢 · '+mode+'\n'+entry+'\n教师 demoTeacher    学生 demo01\n本机演示密码 '+password,flush=True)
        if '--basic' in sys.argv:
            boot({},'基础模式')
            if '--no-open' not in sys.argv:
                webbrowser.open(entry)
        else:
            connect.choose('--no-open' not in sys.argv,entry,boot)
        input('使用期间保持此窗口开启。按回车结束本次服务。')


if __name__=='__main__':
    try:
        launch()
    except KeyboardInterrupt:
        pass
    except (OSError,RuntimeError,ValueError,subprocess.CalledProcessError) as exc:
        print('未完成启动',exc)
        sys.exit(1)
