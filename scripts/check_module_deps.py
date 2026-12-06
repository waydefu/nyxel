#!/usr/bin/env python3
"""Enforce the module boundaries in governance/module-deps.json.

1. Every `project(":x")` in a module's build.gradle.kts must be in that module's allow list.
2. Restricted packages (youtubedl-android, WorkManager, Room) may only be imported by the modules listed.
3. Every module in settings.gradle.kts must have an entry, so a new module cannot skip the rules.
Exit 1 with one line per violation. Usage: check_module_deps.py [repo_root]
"""
import json, pathlib, re, sys

root = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".")
rules = json.loads((root / "governance/module-deps.json").read_text())
allowed, imports = rules["modules"], rules["imports"]
errors = []

settings = (root / "settings.gradle.kts").read_text()
included = set(re.findall(r'"(:[\w-]+)"', settings.split("include(", 1)[1].split(")", 1)[0]))
for mod in sorted(included - allowed.keys()):
    errors.append(f"{mod}: not listed in governance/module-deps.json")

def mod_dir(mod):
    return root / mod.lstrip(":")

for mod in sorted(included & allowed.keys()):
    build = mod_dir(mod) / "build.gradle.kts"
    if not build.exists():
        errors.append(f"{mod}: missing build.gradle.kts")
        continue
    if "*" not in allowed[mod]:
        for dep in re.findall(r'project\("(:[\w-]+)"\)', build.read_text()):
            if dep not in allowed[mod]:
                errors.append(f"{mod}: depends on {dep}, allowed {allowed[mod] or 'nothing'}")
    for src in sorted(mod_dir(mod).glob("src/**/*.kt")):
        text = src.read_text(encoding="utf-8")
        for pkg, owners in imports.items():
            if mod not in owners and re.search(rf"^import {re.escape(pkg)}\.", text, re.M):
                errors.append(f"{src.relative_to(root)}: imports {pkg}, only allowed in {', '.join(owners)}")

for e in errors:
    print(e)
print(f"module deps: {'FAIL' if errors else 'OK'} ({len(errors)} errors, {len(included)} modules)")
sys.exit(1 if errors else 0)
