#!/usr/bin/env python3
"""Keep docs/DEPENDENCIES.md and gradle/libs.versions.toml in step (docs/ARCHITECTURE.md §8).

Every [libraries] alias in the version catalog must be named in the last column ("版本目錄") of the first table in
docs/DEPENDENCIES.md, and every alias named there must still exist in the catalog. Exit 1 with one line per problem.
Usage: check_dependencies.py [repo_root]
"""
import pathlib, re, sys, tomllib

root = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".")
catalog = set(tomllib.loads((root / "gradle/libs.versions.toml").read_text(encoding="utf-8")).get("libraries", {}))

documented = {}
in_table = False
for n, line in enumerate((root / "docs/DEPENDENCIES.md").read_text(encoding="utf-8").splitlines(), 1):
    if line.startswith("|") and "版本目錄" in line:
        in_table = True
        continue
    if in_table and not line.startswith("|"):
        break  # first table only
    if in_table and not line.startswith("|---"):
        last = [c.strip() for c in line.strip().strip("|").split("|")][-1]
        for alias in re.findall(r"`([^`]+)`", last):
            documented.setdefault(alias, n)

errors = []
if not in_table:
    errors.append("docs/DEPENDENCIES.md: no table with a 版本目錄 column")
for alias in sorted(catalog - documented.keys()):
    errors.append(f"gradle/libs.versions.toml: library `{alias}` has no row in docs/DEPENDENCIES.md")
for alias, n in sorted(documented.items()):
    if alias not in catalog:
        errors.append(f"docs/DEPENDENCIES.md:{n}: `{alias}` is not a library in gradle/libs.versions.toml")

for e in errors:
    print(e)
print(f"dependencies: {'FAIL' if errors else 'OK'} ({len(errors)} errors, {len(catalog)} catalog libraries)")
sys.exit(1 if errors else 0)
