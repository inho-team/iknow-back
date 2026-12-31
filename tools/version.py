"""Advance the library and example together, without changing published versions."""
import re
import sys
from pathlib import Path

def version(value):
    if not re.fullmatch(r'(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)', value):
        raise ValueError('Expected major.minor.patch')
    return tuple(map(int, value.split('.')))

def advance(root, target):
    changes = {}
    current = None
    for name, key in [('gradle.properties', 'version'), ('example/gradle.properties', 'iknowStandardVersion')]:
        path = root / name
        text = path.read_text()
        pattern = rf'(?m)^{key}=(.+)$'
        old, = re.findall(pattern, text)
        if current is not None and current != old:
            raise ValueError('Resolve the example version mismatch first')
        if version(target) <= version(old):
            raise ValueError('Choose a higher version')
        current = old
        changes[path] = re.sub(pattern, key + '=' + target, text)
    for path, content in changes.items():
        path.write_text(content)

if __name__ == '__main__':
    advance(Path(__file__).resolve().parents[1] / 'spring', sys.argv[1])
