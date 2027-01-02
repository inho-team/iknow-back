"""Prepare a signed Maven Central bundle or verify its published checksums."""
import argparse
import hashlib
from pathlib import Path
import re
import subprocess
from urllib.request import urlopen
from xml.etree import ElementTree
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1] / "spring"
GROUP = "run.iknow.back"
PLUGIN = GROUP + ".java-conventions"
LIBS = {"iknow-back-" + name for name in ("actuator", "audit", "clock", "idempotency", "optimistic-lock", "pagination", "search", "security-headers", "soft-delete", "tenant", "web-mvc", "webflux")}
LICENSE_NAME = "The Apache License, Version 2.0"
LICENSE_URL = "https://www.apache.org/licenses/LICENSE-2.0.txt"


def check_license(root, pom):
    entries = root.findall("{*}licenses/{*}license")
    actual = [(entry.findtext("{*}name"), entry.findtext("{*}url")) for entry in entries]
    if actual != [(LICENSE_NAME, LICENSE_URL)]:
        raise ValueError(f"Unexpected license in {pom}: {actual!r}")


def artifacts(repo, version):
    coordinates = [(GROUP, name) for name in sorted(LIBS | {"iknow-back-bom", "iknow-back-java-conventions"})]
    coordinates.append((PLUGIN, PLUGIN + ".gradle.plugin"))
    for group, name in coordinates:
        stem = repo / group.replace(".", "/") / name / version / f"{name}-{version}"
        pom = Path(str(stem) + ".pom")
        root = ElementTree.parse(pom).getroot()
        check_license(root, pom)
        for field in ("name", "description", "url",
                      "developers/developer/name", "scm/url", "scm/connection"):
            if not root.findtext("/".join("{*}" + part for part in field.split("/"))):
                raise ValueError(f"{pom} lacks {field}")
        for field, expected in (("groupId", group), ("artifactId", name), ("version", version)):
            if root.findtext("{*}" + field) != expected:
                raise ValueError(f"Unexpected {field} in {pom}")
        if name == "iknow-back-bom":
            deps = root.findall("{*}dependencyManagement/{*}dependencies/{*}dependency")
            actual = {(d.findtext("{*}groupId"), d.findtext("{*}artifactId"), d.findtext("{*}version")) for d in deps}
            if actual != {(GROUP, lib, version) for lib in LIBS}:
                raise ValueError("Unexpected BOM constraints")
        yield pom
        if name != "iknow-back-bom" and group != PLUGIN:
            for suffix in (".jar", "-sources.jar", "-javadoc.jar"):
                path = Path(str(stem) + suffix)
                with ZipFile(path) as jar:
                    for doc in ("LICENSE", "NOTICE"):
                        if jar.read("META-INF/" + doc) != (ROOT.parent / doc).read_bytes():
                            raise ValueError(f"Unexpected {doc} in {path}")
                yield path
        module = Path(str(stem) + ".module")
        if module.exists():
            yield module


def check_content(path, data):
    def check(blob):
        if not blob or any(token in blob for token in (b"PRIVATE KEY-----", b"/Users/", b"/home/runner/work/")):
            raise ValueError(f"Review content of {path.name}")

    check(data)
    if path.suffix == ".jar":
        with ZipFile(path) as jar:
            for item in jar.infolist():
                if item.file_size:
                    check(jar.read(item))


def bundle(version, config, manifest):
    repo = ROOT / "build/repository"
    key = (config / "fingerprint").read_text().strip()
    gpg = ["gpg", "--homedir", str(config / "gnupg"), "--batch"]
    out = ROOT / "build" / f"iknow-back-{version}.zip"
    paths = list(artifacts(repo, version))
    lines = []
    tmp = out.with_suffix(".tmp")
    with ZipFile(tmp, "w", ZIP_DEFLATED) as archive:
        for path in paths:
            name = path.relative_to(repo).as_posix()
            data = path.read_bytes()
            check_content(path, data)
            archive.writestr(name, data)
            for algo in ("md5", "sha1", "sha256", "sha512"):
                digest = hashlib.new(algo, data, usedforsecurity=False).hexdigest()
                archive.writestr(name + "." + algo, digest)
                if algo == "sha256":
                    lines.append(f"{digest}  {name}\n")
            sig = subprocess.run(gpg + ["--pinentry-mode", "loopback", "--passphrase-file", str(config / "signing-pass"),
                                        "--local-user", key, "--armor", "--detach-sign", "--output", "-"],
                                 input=data, stdout=subprocess.PIPE, check=True).stdout
            subprocess.run(gpg + ["--verify", "-", str(path)], input=sig, stderr=subprocess.PIPE, check=True)
            archive.writestr(name + ".asc", sig)
    checksums = "".join(sorted(lines, key=lambda line: line.split()[1]))
    if manifest.exists() and manifest.read_text() != checksums:
        raise ValueError("Checksum manifest already exists with different contents")
    manifest.write_text(checksums)
    tmp.replace(out)
    print(f"Verified {len(paths)} signatures in {out.name}")


def verify(manifest):
    lines = manifest.read_text().splitlines()
    if not lines:
        raise ValueError("Empty checksum manifest")
    for line in lines:
        expected, name = line.split()
        with urlopen("https://repo.maven.apache.org/maven2/" + name, timeout=60) as response:
            if hashlib.sha256(response.read()).hexdigest() != expected:
                raise ValueError("Checksum mismatch for " + name)
    print(f"Verified {len(lines)} files on Maven Central")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=["check", "bundle", "verify"])
    parser.add_argument("version")
    parser.add_argument("--config", type=Path, default=Path.home() / ".config/iknow/central")
    args = parser.parse_args()
    if not re.fullmatch(r"\d+\.\d+\.\d+", args.version):
        parser.error("Expected major.minor.patch")
    target = ROOT / f"SHA256SUMS-{args.version}"
    if args.action == "verify":
        verify(target)
    else:
        if f"version={args.version}" not in (ROOT / "gradle.properties").read_text().splitlines():
            parser.error("Version does not match the project")
        if args.action == "check":
            for path in artifacts(ROOT / "build/repository", args.version):
                if not path.is_file() or not path.stat().st_size:
                    raise ValueError(f"Missing or empty candidate artifact: {path}")
        else:
            bundle(args.version, args.config, target)
