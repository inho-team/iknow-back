"""Exercise the Nexus publication task against a disposable local Maven repository."""
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
import threading
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer


class Repository(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_PUT(self):
        path = Path(self.translate_path(self.path))
        if Path(self.directory).resolve() not in path.resolve().parents:
            self.send_error(400)
            return
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(self.rfile.read(int(self.headers['Content-Length'])))
        self.send_response(201)
        self.end_headers()


def check(folder):
    def handler(*args):
        return Repository(*args, directory=folder)

    manifest = subprocess.check_output(['./spring/checksums.sh'], text=True)
    with ThreadingHTTPServer(('127.0.0.1', 0), handler) as server:
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            env = dict(os.environ, NEXUS_CANDIDATE_URL=f'http://127.0.0.1:{server.server_port}/',
                       ORG_GRADLE_PROJECT_nexusUsername='test', ORG_GRADLE_PROJECT_nexusPassword='local-test')
            subprocess.run(['./tools/stage.sh'], env=env, check=True)
            for line in manifest.splitlines():
                digest, name = line.split()
                if hashlib.sha256((Path(folder) / name).read_bytes()).hexdigest() != digest:
                    raise ValueError(f'Candidate checksum mismatch for {name}')
            print('Verified staged files:', len(manifest.splitlines()))
        finally:
            server.shutdown()
            thread.join()


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as directory:
        check(directory)
