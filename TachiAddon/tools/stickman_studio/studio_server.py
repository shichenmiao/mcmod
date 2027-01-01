"""Loopback-only bridge. Serialize Blender jobs to avoid competing writes."""
import argparse
import json
import re
import subprocess
import sys
import webbrowser
from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from pathlib import Path
from threading import Lock

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1] / 'preview/studio_exports'
SCRIPT = HERE.parent / 'stickman_to_blender.py'
BLENDER = Path(r'D:\blender.exe')
PREFIX = 'STICKMAN_BLENDER_RESULT: '
EXPORT_LOCK = Lock()


def safe_name(name):
    value = re.sub(r'[^A-Za-z0-9_\u4e00-\u9fff-]+', '_', name).strip('_') or 'custom_anim'
    if re.fullmatch(r'CON|PRN|AUX|NUL|COM\d|LPT\d', value, re.I):
        value = 'anim_' + value
    return value[:80]


def export(doc, launch):
    name = doc['name'] = safe_name(doc.get('name', ''))
    folder = ROOT / name
    if folder.resolve().parent != ROOT.resolve():
        raise ValueError('Unsafe output directory')
    folder.mkdir(parents=True, exist_ok=True)
    source = folder / (name + '.stickman.json')
    if any(p.is_symlink() for p in folder.iterdir()):
        raise ValueError('Unexpected symbolic link in output directory')
    source.write_text(json.dumps(doc, ensure_ascii=False, allow_nan=False), encoding='utf8')
    cmd = [str(BLENDER), '-b', '--factory-startup', '--python-exit-code', '1',
           '-P', str(SCRIPT), '--', str(source)]
    proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          timeout=120, encoding='utf8', errors='replace')
    line = next((s for s in reversed(proc.stdout.splitlines()) if s.startswith(PREFIX)), None)
    if proc.returncode or not line:
        print(proc.stdout[-3000:], flush=True)
        raise RuntimeError('Blender 导出失败，请查看工作室启动窗口')
    result = json.loads(line[len(PREFIX):])
    if launch:
        flags = (subprocess.DETACHED_PROCESS | subprocess.CREATE_NEW_PROCESS_GROUP
                 if sys.platform == 'win32' else 0)
        subprocess.Popen([str(BLENDER), result['blend']], creationflags=flags)
    return dict(result, ok=True, stickmanJson=str(source), openedBlender=bool(launch))


class Handler(SimpleHTTPRequestHandler):
    def __init__(self, *args):
        super().__init__(*args, directory=str(HERE))

    def reply(self, code, **payload):
        data = json.dumps(payload).encode()
        self.send_response(code)
        self.send_header('Content-Type', 'application/json; charset=utf-8')
        self.send_header('Content-Length', str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if self.path == '/api/health':
            return self.reply(200, ok=True, blender=str(BLENDER), blenderExists=BLENDER.is_file())
        super().do_GET()

    def do_POST(self):
        if self.path != '/api/export-blender':
            return self.reply(404, ok=False)
        local = r'(?:127\.0\.0\.1|localhost)(?::[0-9]{1,5})?'
        if (len(self.headers.get_all('Host', [])) != 1
                or not re.fullmatch(local, self.headers['Host'], re.I)
                or any(not re.fullmatch('https?://' + local, origin, re.I)
                       for origin in self.headers.get_all('Origin', []))):
            return self.reply(403, ok=False)
        try:
            size = int(self.headers.get('Content-Length', '0'))
            if not 0 < size <= 10 * 1024**2:
                return self.reply(413, ok=False)
            body = json.loads(self.rfile.read(size))
            doc = body['doc']
            if not isinstance(doc, dict) or not doc.get('keyframes'):
                raise ValueError('Missing keyframes')
            with EXPORT_LOCK:
                result = export(doc, body.get('openBlender'))
        except (TypeError, ValueError, KeyError, RecursionError) as exc:
            return self.reply(400, ok=False, error=str(exc))
        except (OSError, RuntimeError, subprocess.TimeoutExpired) as exc:
            return self.reply(500, ok=False, error=str(exc))
        self.reply(200, **result)


def serve(port):
    for number in range(port, 8791):
        try:
            return ThreadingHTTPServer(('127.0.0.1', number), Handler)
        except OSError:
            if number == 8790:
                raise
    raise ValueError('Port must be <= 8790')


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--open', action='store_true')
    parser.add_argument('--port', type=int, default=8776)
    args = parser.parse_args()
    with serve(args.port) as server:
        url = f'http://127.0.0.1:{server.server_port}/'
        print(url, flush=True)
        if args.open:
            webbrowser.open(url)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass
