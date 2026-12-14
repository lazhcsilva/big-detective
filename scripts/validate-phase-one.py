"""Validação local com banco, sessão de navegador e projeto descartáveis."""
import argparse
import json
import os
import secrets
import shutil
import subprocess as sp
import tempfile
import time
import urllib.request
from pathlib import Path

args = argparse.ArgumentParser()
args.add_argument('--analysis', action='store_true', help='Validar o fluxo da etapa 2.11')
analysis = args.parse_args().analysis
script = 'analysis-ui.mjs' if analysis else 'phase-one.mjs'
root = Path(__file__).resolve().parents[1]
version = json.loads((root / 'frontend/package.json').read_text())['version']
lock = json.loads((root / 'frontend/package-lock.json').read_text())
if version != lock['version'] or version != lock['packages']['']['version']:
    raise SystemExit('Versões divergentes no frontend e no lockfile.')
jar = root / 'backend/build/libs' / f'bug-detective-{version}.jar'
if not jar.is_file() or not (root / 'frontend/dist/index.html').exists():
    raise SystemExit('Execute os builds do backend e do frontend antes da validação.')

with tempfile.TemporaryDirectory(prefix='bd-validation-') as tmp:
    work = Path(tmp)
    fixture = work / 'fixture'
    fixture.mkdir()
    sp.run(['npm', 'install', '--prefix', tmp, '--ignore-scripts', '--no-audit', '--no-fund',
            'playwright-core@1.56.1'], check=True)
    shutil.copy(root / 'scripts' / script, work)
    password = secrets.token_hex(24)
    container = sp.check_output([
        'docker', 'run', '--rm', '-d', '-p', '127.0.0.1::5432',
        '-e', 'POSTGRES_USER=bug_detective', '-e', 'POSTGRES_PASSWORD', 'postgres:17-alpine'
    ], env={**os.environ, 'POSTGRES_PASSWORD': password}, text=True).strip()
    api = None
    try:
        port = sp.check_output(['docker', 'port', container, '5432/tcp'], text=True).strip().split(':')[-1]
        for _ in range(60):
            if sp.run(['docker', 'exec', container, 'pg_isready', '-h', '127.0.0.1',
                       '-U', 'bug_detective'], stdout=sp.DEVNULL).returncode == 0:
                break
            time.sleep(0.5)
        else:
            raise RuntimeError('PostgreSQL temporário indisponível')
        env = {k: os.environ[k] for k in ('PATH', 'HOME', 'JAVA_HOME', 'LANG') if k in os.environ}
        env.update(DB_URL=f'jdbc:postgresql://127.0.0.1:{port}/bug_detective',
                   DB_PASSWORD=password, BUG_DETECTIVE_SOURCE_ROOT=str(fixture))
        options = []
        if analysis:
            sp.run(['git', 'clone', '--local', '--no-hardlinks', '--no-checkout', str(root), str(fixture)], check=True)
            revision = sp.check_output(['git', '-C', str(fixture), 'rev-parse', 'HEAD'], text=True).strip()
            project = '11111111-1111-4111-8111-111111111111'
            version = '22222222-2222-4222-8222-222222222222'
            case = '33333333-3333-4333-8333-333333333333'
            options.append(f'--bugdetective.classification.projects.{project}[0]=example.server')
        with (work / 'api.log').open('w') as log:
            api = sp.Popen(['java', '-jar', jar, '--server.port=0', *options], cwd=work,
                           env=env, stdout=log, stderr=sp.STDOUT)
        for _ in range(120):
            logs = (work / 'api.log').read_text()
            if 'Started BugDetectiveApplication' in logs:
                break
            if api.poll() is not None:
                raise RuntimeError(logs[-1400:])
            time.sleep(0.5)
        else:
            raise RuntimeError('Tempo de inicialização excedido')
        http = logs.split('Tomcat started on port ')[-1].split()[0]
        origin = 'http://127.0.0.1:' + str(int(http))
        with urllib.request.urlopen(origin + '/actuator/health', timeout=5) as response:
            assert response.status == 200
        if analysis:
            sp.run(['docker', 'exec', '-i', container, 'psql', '-v', 'ON_ERROR_STOP=1',
                    '-U', 'bug_detective', '-v', f'path={fixture}'], check=True, text=True, input=f"""
                INSERT INTO project(id, name, source_path) VALUES ('{project}', 'Projeto local', :'path');
                INSERT INTO project_version(id, project_id, revision) VALUES ('{version}', '{project}', '{revision}');
                INSERT INTO investigation(id, project_version_id, title, description)
                    VALUES ('{case}', '{version}', 'Falha de inicialização', 'Teste de integração');
            """)
        sp.run(['node', work / script, origin, fixture, root / 'frontend'],
               cwd=work, check=True, timeout=150)
        if analysis:
            logs = (work / 'api.log').read_text()
            for marker in ('Falha de inicialização', 'SpringApplication.run(BugDetectiveApplication.class, args);'):
                if marker in logs:
                    raise RuntimeError('O log da API contém conteúdo do anexo ou do arquivo de teste.')
            print('Marcadores do anexo e do código ausentes no log da API.')
    finally:
        if api and api.poll() is None:
            api.terminate()
            try:
                api.wait(timeout=12)
            except sp.TimeoutExpired:
                api.kill()
                api.wait()
        sp.run(['docker', 'stop', container], check=True, stdout=sp.DEVNULL)
