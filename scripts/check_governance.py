#!/usr/bin/env python3
"""Fail-closed repository governance check. Usage: check_governance.py [repo_root]"""
import json
import re
import sys
from pathlib import Path

REQUIRED = [
    "README.md", "LICENSE", "AGENTS.md", "SECURITY.md", "CONTRIBUTING.md",
    "docs/INDEX.md", "docs/SPEC.md", "docs/ARCHITECTURE.md",
    "governance/labels.json", ".github/pull_request_template.md",
    ".github/workflows/ci.yml", ".github/ISSUE_TEMPLATE/bug.yml", ".github/ISSUE_TEMPLATE/task.yml",
]
LINK = re.compile(r"\]\(([^)#\s]+)(?:#[^)]*)?\)")


def check(root: Path) -> list[str]:
    errors = [f"missing required file: {p}" for p in REQUIRED if not (root / p).is_file()]

    try:
        data = json.loads((root / "governance/labels.json").read_text(encoding="utf-8"))
        labels = data["labels"]
        if data.get("schemaVersion") != 1 or not isinstance(labels, list) or not labels:
            errors.append("labels.json: schemaVersion must be 1 with a non-empty labels list")
            labels = []
        seen = set()
        for x in labels:
            name = x.get("name", "")
            if not name or name != name.strip() or len(name) > 50:
                errors.append(f"labels.json: bad name {name!r}")
            if name.lower() in seen:
                errors.append(f"labels.json: duplicate {name!r}")
            seen.add(name.lower())
            if not re.fullmatch(r"[0-9a-fA-F]{6}", x.get("color", "")):
                errors.append(f"labels.json: bad color for {name!r}")
            if not isinstance(x.get("description"), str) or len(x["description"]) > 100:
                errors.append(f"labels.json: bad description for {name!r}")
    except (OSError, ValueError, KeyError, TypeError, AttributeError) as e:
        errors.append(f"labels.json unreadable: {e}")

    for md in root.rglob("*.md"):
        if ".git" in md.parts:
            continue
        for target in LINK.findall(md.read_text(encoding="utf-8")):
            if re.match(r"[a-z]+:", target):
                continue  # external URL or mailto
            if not (md.parent / target).exists():
                errors.append(f"{md.relative_to(root)}: broken link {target}")
    return errors


if __name__ == "__main__":
    root = Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()
    errs = check(root)
    for e in errs:
        print(f"ERROR {e}")
    print(f"governance check: {'FAIL' if errs else 'OK'} ({len(errs)} errors)")
    sys.exit(1 if errs else 0)
