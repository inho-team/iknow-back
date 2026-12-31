"""Rotate closed iKnow archives in one explicitly managed directory."""
import argparse
import re
import stat
from datetime import date, datetime, timedelta, timezone
from pathlib import Path

NAME = re.compile(r"iknow-([0-9]{4}-[0-9]{2}-[0-9]{2})\.(log\.gz|dump)")


def rotate(root: Path, now: datetime, apply: bool):
    if not root.is_absolute() or root.resolve(strict=True) != root or root == Path("/"):
        raise ValueError("Select an absolute, non-symlink archive directory")
    candidates = []
    restored = False
    for path in root.iterdir():
        match = NAME.fullmatch(path.name)
        if not match:
            continue
        info = path.lstat()
        if not stat.S_ISREG(info.st_mode) or info.st_nlink != 1:
            continue
        try:
            day = date.fromisoformat(match[1])
        except ValueError:
            continue
        backup = match[2] == "dump"
        age = timedelta(days=14 if backup else 30)
        cutoff = now - age
        if backup and cutoff.date() <= day <= now.date() and info.st_size > 0:
            marker = Path(str(path) + ".restored")
            if marker.is_file() and not marker.is_symlink() and marker.stat().st_mtime_ns >= info.st_mtime_ns:
                restored = True
        if day < cutoff.date() and info.st_mtime < cutoff.timestamp():
            candidates.append((path, info, backup))
    counts = [0, 0]
    for path, info, backup in candidates:
        if backup and not restored:
            continue
        hold = Path(str(path) + ".hold")
        if hold.exists() or hold.is_symlink() or path.lstat() != info:
            continue
        if apply:
            path.unlink()
            marker = Path(str(path) + ".restored")
            if backup and marker.is_file() and not marker.is_symlink():
                marker.unlink()
        counts[int(backup)] += 1
    return tuple(counts)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("directory", type=Path)
    parser.add_argument("--apply", action="store_true")
    args = parser.parse_args()
    logs, backups = rotate(args.directory, datetime.now(timezone.utc), args.apply)
    print(f"apply={args.apply} logs={logs} backups={backups}")
