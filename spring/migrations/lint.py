"""Review the complete version chain, including files introduced in earlier PRs."""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parent
FORBIDDEN = re.compile(
    r"\b(?:drop|rename|truncate|update|delete|begin|commit)\b|alter\s+column\b.*?\btype\b"
    r"|create\s+(?:unique\s+)?index\b(?!\s+concurrently\b)|\bset\s+not\s+null\b",
    re.I | re.S)


def check(source):
    header = re.match(r"^-- contract: (docs/upgrading/[0-9]+\.[0-9]+\.[0-9]+\.md)\s*$", source, re.M)
    if header and header.start() == 0 and (ROOT.parents[1] / header[1]).is_file():
        return
    sql = re.sub(r"/\*.*?\*/|--[^\n]*", " ", source, flags=re.S)
    for statement in sql.split(";"):
        if not statement.strip():
            continue
        if (FORBIDDEN.search(statement) or "\\" in statement
                or not re.match(r"^\s*(create\s+(?:table|(?:unique\s+)?index)|alter\s+table\b.*?\badd)\b", statement, re.I | re.S)
                or (re.match(r"^\s*alter\s+table\b", statement, re.I)
                    and any(re.search(r"\bnot\s+null\b", col, re.I) and not re.search(r"\bdefault\b", col, re.I)
                       for col in statement.split(",")))):
            raise ValueError("blocking or destructive DDL: " + statement.strip())


if __name__ == "__main__":
    check("CREATE TABLE IF NOT EXISTS x (id BIGINT NOT NULL, value TEXT NOT NULL)")
    for bad in ["CREATE TABLE x (id int); ALTER TABLE x ADD value TEXT NOT NULL",
                "DROP TABLE x", "ALTER TABLE x RENAME COLUMN a TO b", "ALTER TABLE x ALTER COLUMN a TYPE text",
                "ALTER TABLE x ADD n int NOT NULL", "CREATE INDEX idx ON x(n)", "UPDATE x SET n=1",
                "CREATE UNIQUE INDEX idx ON x(n)", "BEGIN; CREATE INDEX CONCURRENTLY idx ON x(n)"]:
        try:
            check(bad)
        except ValueError:
            continue
        raise AssertionError(bad)
    for version, path in enumerate(sorted((ROOT / "versions").glob("*.sql"),
                                          key=lambda p: int(p.name.split("_")[0][1:])), 4):
        if not re.fullmatch(fr"V{version}__[a-z0-9_]+\.sql", path.name):
            raise ValueError(path)
        check(path.read_text(encoding="utf8"))
    print("Online DDL checks and negative fixtures passed")
