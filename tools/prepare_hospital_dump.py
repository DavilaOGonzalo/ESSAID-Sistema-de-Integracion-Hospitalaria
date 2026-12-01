"""Make MariaDB 13 backups importable by MariaDB 10.4 without editing originals."""
from pathlib import Path
import re
import sys


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit("uso: prepare_hospital_dump.py <entrada.sql> <salida.sql>")
    source, target = map(Path, sys.argv[1:])
    text = source.read_text(encoding="utf-8-sig")
    text = re.sub(r"^/\*M!999999\\-.*\r?\n", "", text, count=1)
    current_table = None
    output = []
    for line in text.splitlines(keepends=True):
        start = re.search(r"CREATE TABLE `([^`]+)`", line)
        if start:
            current_table = start.group(1)
        if current_table:
            line = re.sub(
                r"CONSTRAINT `([^`]+)`",
                lambda m: "CONSTRAINT `fk_{}_{}_{}`".format(
                    re.sub(r"[^A-Za-z0-9_]", "_", current_table)[:32],
                    re.sub(r"[^A-Za-z0-9_]", "_", m.group(1))[:20],
                    len(output),
                ),
                line,
            )
        output.append(line)
        if current_table and re.search(r"\) ENGINE=", line):
            current_table = None
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text("".join(output), encoding="utf-8")
    print(f"Preparado {target} ({target.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
