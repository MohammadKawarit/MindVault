#!/usr/bin/env python3
"""Export source without history, local state, or model binaries."""
import re
import shutil
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEST = ROOT / "dist" / "public-source"
SECRET = re.compile(
    rb"hf_[A-Za-z0-9]{20,}|sk-[A-Za-z0-9_-]{20,}|"
    rb"-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----|"
    rb"gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,}"
)


def main():
    if DEST.exists():
        raise SystemExit("Export exists; move it aside before creating another.")
    result = subprocess.check_output(
        ["git", "ls-files", "--cached", "--others", "--exclude-standard", "-z"], cwd=ROOT
    )
    paths = sorted(set(p for p in result.split(b"\0") if p))
    ignored = subprocess.run(
        ["git", "check-ignore", "--no-index", "-z", "--stdin"], cwd=ROOT,
        input=b"\0".join(paths) + b"\0", capture_output=True,
    )
    if ignored.returncode not in (0, 1):
        raise SystemExit("Could not evaluate ignore rules.")
    excluded = set(ignored.stdout.split(b"\0"))
    sources = []
    for raw in paths:
        if raw in excluded:
            continue
        relative = Path(raw.decode())
        source = ROOT / relative
        if source.is_symlink():
            raise SystemExit(f"Review symbolic link before export: {relative}")
        if not source.is_file():
            continue
        if source.stat().st_size > 10 * 1024 * 1024:
            raise SystemExit(f"Review large file before export: {relative}")
        if SECRET.search(source.read_bytes()):
            raise SystemExit(f"Potential credential in {relative}; export stopped.")
        sources.append((relative, source))
    for relative, source in sources:
        target = DEST / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, target)
    print(f"Exported {len(sources)} files to {DEST}; no Git history included.")


if __name__ == "__main__":
    main()
