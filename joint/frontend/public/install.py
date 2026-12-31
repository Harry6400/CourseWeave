"""Install the local Wenshu CLI. Keep this stream ASCII for Windows PowerShell."""
import hashlib
import http.client
import io
import os
from pathlib import Path
import shlex
import shutil
import subprocess
import sys
import tempfile
import zipfile


def interpreter():
    if sys.version_info >= (3, 10):
        return sys.executable
    for minor in range(15, 9, -1):
        candidate = shutil.which('python3.' + str(minor))
        if candidate:
            return candidate
    sys.exit('Python 3.10+ required. Please install Python and retry.')


def can_update(path, marker):
    if path.is_symlink():
        return False
    if not path.exists():
        return True
    if not path.is_file():
        return False
    with path.open('rb') as stream:
        return stream.read(len(marker)) == marker.encode()


def install():
    python = interpreter()
    connection = http.client.HTTPConnection('127.0.0.1', int(sys.argv[1]), timeout=15)
    try:
        connection.request('GET', '/wenshu-cli.zip')
        response = connection.getresponse()
        if response.status != 200:
            sys.exit('Cannot download wenshu-cli.zip')
        data = response.read()
    finally:
        connection.close()

    # Keep existing MCP paths and user-edited practice files intact on upgrade.
    base = Path.home() / '.local' / 'share' / 'wenshu'
    base.mkdir(mode=0o700, parents=True, exist_ok=True)
    target = base / hashlib.sha256(data).hexdigest()[:16]
    if not target.exists():
        with tempfile.TemporaryDirectory(dir=base) as temp:
            with zipfile.ZipFile(io.BytesIO(data)) as archive:
                archive.extractall(temp)
            source = Path(temp) / 'wenshu'
            subprocess.run([python, '-B', source/'agent.py', 'config'],
                           stdout=subprocess.DEVNULL, check=True)
            source.rename(target)

    command = [python, '-B', str(target/'wenshu.py')]
    if os.name == 'nt':
        cli = '& ' + ' '.join("'" + arg.replace("'", "''") + "'" for arg in command)
    else:
        folder = Path.home() / '.local' / 'bin'
        folder.mkdir(parents=True, exist_ok=True)
        launcher = folder / 'wenshu'
        marker = '#!/bin/sh\n# Wenshu CLI launcher\n'
        cli = shlex.join(command)
        if can_update(launcher, marker):
            with tempfile.TemporaryDirectory(dir=folder) as temp:
                script = Path(temp) / 'wenshu'
                script.write_text(marker + 'exec ' + cli + ' "$@"\n', encoding='utf8')
                script.chmod(0o700)
                script.replace(launcher)
            cli = 'wenshu' if shutil.which('wenshu') == str(launcher) else shlex.quote(str(launcher))

    print('Wenshu CLI installed. MCP configuration:', flush=True)
    subprocess.run([python, '-B', target/'agent.py', 'config'], check=True)
    print('Login (enter your key only at the prompt):', cli, 'login')
    print('Check connection:', cli, 'status')


if __name__ == '__main__':
    install()
