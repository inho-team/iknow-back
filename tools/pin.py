import re
import sys
from pathlib import Path

path, sha, digest = sys.argv[1:]
if not re.fullmatch('[0-9a-f]{40}', sha) or not re.fullmatch('[0-9a-f]{64}', digest):
    sys.exit('Invalid commit or checksum')
content = Path(path).read_text()
for name, value in [('TAG', 'spring-workflows-' + sha), ('SHA256', digest)]:
    content, count = re.subn(r'(?m)^( +SPRING_FIXTURE_' + name + r': )\S+$',
                             lambda match: match[1] + value, content)
    if count != 1:
        sys.exit('Expected one fixture ' + name)
print(content, end='')
