"""Teste HTTP de ponta a ponta. Execute depois de mvn package."""
import io, json, os, pathlib, subprocess, tempfile, time, urllib.request, urllib.parse, zipfile
import sys
from urllib.error import HTTPError

from concurrent.futures import ThreadPoolExecutor
from uuid import uuid4

external = os.getenv('FIAPX_URL')
base = external or 'http://127.0.0.1:18088'
ffmpeg = os.getenv('FFMPEG', 'ffmpeg')
restart_test = '--restart-test' in sys.argv
if restart_test and base != 'http://127.0.0.1:8080':
    raise SystemExit('O teste de reinício exige FIAPX_URL=http://127.0.0.1:8080 e Compose local isolado')

def compose(*args):
    subprocess.run(['docker','compose',*args],check=True,timeout=120)

def client(name):
    browser = urllib.request.build_opener(urllib.request.HTTPCookieProcessor())
    def request(path, data=None):
        headers = {}
        if data is not None:
            headers['X-CSRF-TOKEN'] = json.loads(request('/csrf'))['token']
            if isinstance(data, dict):
                data = urllib.parse.urlencode(data).encode()
            else:
                headers['Content-Type'] = 'multipart/form-data; boundary=fixture'
                data = (b'--fixture\r\nContent-Disposition: form-data; name="video"; filename="demo.mp4"\r\n\r\n'
                        + data + b'\r\n--fixture--\r\n')
        with browser.open(urllib.request.Request(base+path, data, headers),timeout=10) as response:
            return response.read()
    credentials = dict(username=name+uuid4().hex,password=uuid4().hex)
    request('/register', credentials)
    request('/login', credentials)
    request.login = lambda: request('/login', credentials)
    return request

with tempfile.TemporaryDirectory() as tmp:
    video = pathlib.Path(tmp)/'demo.mp4'
    subprocess.run([ffmpeg,'-v','error','-f','lavfi','-i','color=blue:s=96x64:d=3','-c:v','mpeg4',str(video)],check=True)
    app = None if external else subprocess.Popen(['java','-jar','target/fiapx-1.0.0-exec.jar','--server.port=18088',
                            '--server.address=127.0.0.1','--spring.datasource.url=jdbc:h2:mem:videos',
                            '--storage='+tmp,'--ffmpeg='+ffmpeg])
    try:
        for _ in range(80):
            if app and app.poll() is not None: raise RuntimeError('Aplicação encerrou')
            try:
                urllib.request.urlopen(base+'/csrf',timeout=1).close()
                break
            except OSError: time.sleep(.5)
        try: urllib.request.urlopen(base+'/api/status')
        except HTTPError as error: assert error.code==401
        else: raise AssertionError('Acesso sem login')
        alice = client('alice')
        bob = client('bob')
        def upload(data):
            result = json.loads(alice('/upload',data))
            assert result['status']=='QUEUED'
            return result['id']

        if restart_test:
            compose('stop','worker')
        try:
            # O login troca a sessão. Inicialize o CSRF antes dos POSTs concorrentes.
            alice('/csrf')
            with ThreadPoolExecutor(max_workers=6) as pool:
                accepted = set(pool.map(upload,[video.read_bytes()]*12))
            assert len(accepted)==12
            invalid = upload(b'invalid')
            if restart_test:
                pending = json.loads(alice('/api/status'))['files']
                assert len(pending)==13 and all(f['status']=='QUEUED' for f in pending)
                compose('restart','db')
                compose('up','-d','--wait','db')
                compose('restart','api')
                for _ in range(60):
                    try:
                        alice.login()
                        break
                    except (OSError, ConnectionError):
                        time.sleep(1)
                else: raise RuntimeError('API indisponível após reinício')
                bob.login()
                recovered = json.loads(alice('/api/status'))['files']
                assert {f['id'] for f in recovered}==accepted | {invalid}
                print('OK - 13 IDs preservados após reinício')
        finally:
            if restart_test:
                compose('start','worker')
        print('13 uploads aceitos',flush=True)
        for _ in range(180):
            files = json.loads(alice('/api/status'))['files']
            assert len(files)==13 and {f['id'] for f in files}==accepted | {invalid}
            if all(f['status']==('FAILED' if f['id']==invalid else 'DONE') for f in files): break
            time.sleep(.5)
        else: raise AssertionError(files)
        assert json.loads(bob('/api/status'))['total']==0
        for f in files:
            if f['id']==invalid: continue
            url = f['download_url']
            with zipfile.ZipFile(io.BytesIO(alice(url))) as archive:
                assert archive.namelist()==['frame_%04d.png'%i for i in range(1,4)]
                assert archive.testzip() is None
        try: bob(url)
        except HTTPError as error: assert error.code==404
        else: raise AssertionError('Download indevido')
        print('OK - 12 ZIPs, falha, autenticação e isolamento')
    finally:
        if app:
            app.terminate()
            app.wait()
