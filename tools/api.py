"""Deterministic JDK public/protected surface and Spring configuration contract."""
import hashlib
import re
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
API = ROOT / "spring/api"


def version(text):
    if not re.fullmatch(r"\d+\.\d+\.\d+", text):
        raise ValueError(text)
    return tuple(map(int, text.split(".")))


def snapshot(jars):
    lines = set()
    for jar in jars:
        module = jar.name.rsplit("-", 1)[0]
        lines.add("module " + module)
        with zipfile.ZipFile(jar) as archive:
            names = []
            for entry in archive.namelist():
                if entry.endswith("AutoConfiguration.imports"):
                    for name in archive.read(entry).decode().splitlines():
                        if name.strip() and not name.startswith("#"):
                            lines.add(f"{module} auto {name.strip()}")
                if not entry.endswith(".class") or entry.endswith("package-info.class"):
                    continue
                for key in re.findall(rb"\$\{(iknow\.[a-z0-9.-]+)[:}]", archive.read(entry)):
                    lines.add(f"{module} property {key.decode()}")
                names.append(entry[:-6].replace("/", "."))
                for key in re.findall(rb"iknow\.[a-z0-9.-]+\.enabled\b", archive.read(entry)):
                    lines.add(f"{module} property {key.decode()}")
            if not names:
                continue
        output = subprocess.check_output(["javap", "-J-Dfile.encoding=UTF-8", "-J-Dstdout.encoding=UTF-8", "-classpath", str(jar), "-protected", "-constants", "-v",
                                          *sorted(names)], text=True, encoding="utf8", errors="replace")
        for block in re.split(r"(?m)^Classfile ", output)[1:]:
            for key in re.findall(r'"(?:\$\{)?(iknow\.[a-z0-9.-]+)(?=[:}"])', block):
                lines.add(f"{module} property {key}")
            header = re.search(r"(?m)^(public|protected) .*(?:class|interface|enum) ([^ <\n]+).*", block)
            if not header:
                continue
            owner = header[2]
            signature = f"{module} {header[0]}"
            lines.add(signature)
            body, trailer = block.split("\n}", 1)
            deprecation(trailer, signature, lines)
            for member in re.split(r"(?m)^  (?=(?:public|protected) )", body)[1:]:
                declaration = member.splitlines()[0]
                item = f"{module} {owner} {declaration}"
                lines.add(item)
                deprecation(member, item, lines)
    return lines


def deprecation(block, item, lines):
    if "Deprecated: true" not in block:
        return
    info = re.search(r"java\.lang\.Deprecated\((.*?)\)", block, re.S)
    since = re.search(r'since="([0-9]+\.[0-9]+\.[0-9]+)"', info[1]) if info else None
    removal = re.search(r"forRemoval=(true|false)", info[1]) if info else None
    if not since or not removal:
        raise ValueError("Explicit @Deprecated(since, forRemoval) required: " + item)
    lines.add(f"deprecated {since[1]} {removal[1]} {item}")


def compare(old, current, previous, candidate, guide):
    def split(lines):
        annotations = {}
        for row in lines:
            if row.startswith("deprecated "):
                _, since, removal, item = row.split(" ", 3)
                annotations[item] = (version(since), removal)
        return {x for x in lines if not x.startswith("deprecated ")}, annotations

    before, prior = split(old)
    after, now = split(current)
    section = re.search(r"(?m)^## 호환되지 않는 변경[ \t]*$", guide)
    body = re.split(r"(?m)^#{1,2}[ \t]+", guide[section.end():], maxsplit=1)[0] if section else ""
    exceptions = set(re.findall(r"(?m)^\|[ \t]*`([^`\n]+)`[ \t]*\|[ \t]*[^|\s][^|\n]*\|", body))
    errors = []
    for item in sorted(before - after):
        if item not in exceptions or candidate[0] <= previous[0]:
            errors.append("incompatible: " + item)
        if item in prior and previous[:2] <= prior[item][0][:2]:
            errors.append("deprecated for less than one minor: " + item)
    for item, (since, removal) in now.items():
        if since > candidate or (item in prior and prior[item][0] != since):
            errors.append("invalid since: " + item)
        if removal == "true" and (item not in prior or since[:2] >= candidate[:2]):
            errors.append("premature forRemoval: " + item)
    for item in prior.keys() & after:
        if item not in now:
            errors.append("missing deprecation: " + item)
    if errors:
        raise ValueError("\n".join(errors))


def reproduce(repo, release):
    jars = []
    for line in (ROOT / f"spring/SHA256SUMS-{release}").read_text().splitlines():
        expected, path = line.split()
        jar = repo / path
        if path.endswith(".jar") and not path.endswith(("-sources.jar", "-javadoc.jar")) and "/iknow-back-java-conventions/" not in path:
            if hashlib.sha256(jar.read_bytes()).hexdigest() != expected:
                raise ValueError("Published checksum mismatch for " + path)
            jars.append(jar)
    if not jars:
        raise ValueError("No published JARs")
    return snapshot(jars)


def render(lines):
    return "".join(line + "\n" for line in sorted(lines))


def fixture():
    with tempfile.TemporaryDirectory() as temp:
        root = Path(temp)
        source = root / "Demo.java"
        jar = root / "demo-1.0.0.jar"

        def compile_api(member):
            source.write_text("public class Demo { " + member + " }")
            subprocess.run(["javac", "--release", "17", str(source)], check=True)
            with zipfile.ZipFile(jar, "w") as output:
                output.write(root / "Demo.class", "Demo.class")
            return snapshot([jar])

        old = compile_api("public int value() {return 0;}")
        prior = compile_api('@Deprecated(since="1.0.0",forRemoval=false) public int value(){return 0;}')
        removed = compile_api("")
        row = "| `demo Demo public int value();` | call replacement |"
        heading = "## 호환되지 않는 변경\n"
        guide = heading + row
        for invalid in [row, "## 전환\n" + row, heading + "## 검증\n" + row,
                        heading + row.replace("call replacement", "  ")]:
            try:
                compare(prior, removed, (1, 1, 0), (2, 0, 0), invalid)
            except ValueError as error:
                if "incompatible" not in str(error):
                    raise
            else:
                raise AssertionError("Undocumented API removal accepted")
        try:
            compare(prior, removed, (1, 0, 0), (2, 0, 0), guide)
        except ValueError as error:
            if "less than one minor" not in str(error):
                raise
            print("Rejected fixture: removed too early")
        else:
            raise AssertionError("minor grace period")
        compare(prior, removed, (1, 1, 0), (2, 0, 0), guide)
        for member, reason in [("", "incompatible"), ("public long value(){return 0;}", "incompatible"),
                               ("@Deprecated public int value(){return 0;}", "Explicit"),
                               ('@Deprecated(since="1.0.0",forRemoval=true) public int value(){return 0;}', "premature")]:
            try:
                compare(old, compile_api(member), (1, 0, 0), (1, 1, 0), "")
            except ValueError as error:
                if reason not in str(error):
                    raise
                print("Rejected fixture:", reason)
            else:
                raise AssertionError(member)


if __name__ == "__main__":
    action, repo, release = sys.argv[1:4]
    repo = Path(repo)
    if action in ("baseline", "reproduce"):
        data = render(reproduce(repo, release))
        destination = API / (release + ".txt")
        if action == "baseline":
            if destination.exists() and destination.read_text() != data:
                raise ValueError("Refusing to overwrite released API snapshot")
            destination.write_bytes(data.encode())
        elif data != destination.read_text():
            raise ValueError("Released API snapshot drift")
    elif action == "fixture":
        fixture()
    elif action in ("check", "candidate"):
        source = repo / "run/iknow/back"
        jars = [source / f"iknow-back-{name}/{release}/iknow-back-{name}-{release}.jar"
                for name in ("actuator", "audit", "clock", "idempotency", "optimistic-lock", "pagination", "search", "security-headers", "soft-delete", "tenant", "web-mvc", "webflux")]
        lines = snapshot(jars)
        previous = max(API.glob("*.txt"), key=lambda path: version(path.stem))
        guide = (ROOT / f"docs/upgrading/{release}.md").read_text(encoding="utf8")
        compare(previous.read_text().splitlines(), lines, version(previous.stem), version(release), guide)
        target = API / "candidate" / (release + ".txt")
        if action == "candidate":
            target.parent.mkdir(exist_ok=True)
            target.write_bytes(render(lines).encode())
        elif target.read_text() != render(lines):
            raise ValueError("Review API drift and run apiBaseline")
        print(f"Verified {previous.stem} -> {release}")
    else:
        raise ValueError(action)
