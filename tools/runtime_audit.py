"""Build a CycloneDX inventory from resolved Gradle runtime JARs and their Maven POMs."""
from hashlib import sha256
import json
import os
import re
from functools import cache
from urllib.request import urlopen
from pathlib import Path
import sys
from urllib.parse import quote
from xml.etree import ElementTree

from central import GROUP, ROOT, check_license

gradle_cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
reports = Path("spring/example/core/application/build/audit")
allowed = set(Path("tools/runtime-licenses.txt").read_text(encoding="utf8").splitlines())


@cache
def licenses(group, name, version, depth=0):
    if depth > 12 or not all((group, name, version)):
        return []
    if not all(re.fullmatch(r"[A-Za-z0-9_][A-Za-z0-9_.+-]*", part) for part in (group, name, version)):
        return []
    if group == GROUP:
        pom = ROOT / "build/repository" / group.replace(".", "/") / name / version / f"{name}-{version}.pom"
        check_license(ElementTree.parse(pom).getroot(), pom)
        return ["Apache-2.0"]
    paths = sorted((gradle_cache / group / name / version).glob(f"*/{name}-{version}.pom"))
    if len(paths) == 1:
        pom = ElementTree.parse(paths[0])
    else:
        path = f"{group.replace('.', '/')}/{name}/{version}/{name}-{version}.pom"
        with urlopen("https://repo.maven.apache.org/maven2/" + path, timeout=20) as source:
            pom = ElementTree.parse(source)
    names = [tag.text.strip() for tag in pom.findall("./{*}licenses/{*}license/{*}name") if tag.text]
    if names:
        return names
    parent = pom.find("./{*}parent")
    if parent is None:
        return []
    return licenses(*(parent.findtext("{*}" + key) for key in ("groupId", "artifactId", "version")), depth + 1)


components = {}
rows = []
rejected = []
smoke = sys.argv[1:] == ["--smoke"]
prefix = "smoke-" if smoke else ""
for storage in (["smoke"] if smoke else ["jdbc", "mybatis", "jpa"]):
    inventory = (reports / ("smoke.tsv" if smoke else f"runtime-{storage}.tsv")).read_text(encoding="utf8").splitlines()
    if not inventory:
        sys.exit("Empty runtime inventory for " + storage)
    for line in inventory:
        group, name, version, jar = line.split("\t")
        purl = f"pkg:maven/{quote(group)}/{quote(name)}@{quote(version)}"
        if purl in components:
            continue
        names = licenses(group, name, version) or ["UNKNOWN"]
        # JNA 5.18.1 explicitly offers a choice of LGPL or Apache in its published POM.
        if (smoke and (group, name, version) == ("net.java.dev.jna", "jna", "5.18.1")
                and names == ["LGPL-2.1-or-later", "Apache-2.0"]):
            names = ["Apache-2.0"]
        row = purl + "\t" + " | ".join(names)
        rows.append(row)
        if " | ".join(names) not in allowed:
            rejected.append(row)
        components[purl] = {
            "type": "library", "group": group, "name": name, "version": version,
            "bom-ref": purl, "purl": purl,
            "hashes": [{"alg": "SHA-256", "content": sha256(Path(jar).read_bytes()).hexdigest()}],
            "licenses": [{"license": {"name": license_name}} for license_name in names],
        }

bom = {"bomFormat": "CycloneDX", "specVersion": "1.5", "version": 1, "components": list(components.values())}
(reports / f"{prefix}bom.json").write_text(json.dumps(bom, indent=2), encoding="utf8")
(reports / f"{prefix}licenses.tsv").write_text("\n".join(sorted(rows)) + "\n", encoding="utf8")
if rejected:
    sys.exit("Review runtime licenses:\n" + "\n".join(rejected))
