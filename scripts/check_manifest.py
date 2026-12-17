#!/usr/bin/env python3
"""Check the merged app manifest against governance/manifest-allowlist.json (docs/ARCHITECTURE.md §8).

- every <uses-permission> must be allowlisted;
- every component with android:exported="true" must be allowlisted, with the same android:permission
  (null = open to every app, which only the launcher and the share target may be);
- allowlist entries that no longer appear in the manifest are errors too, so the list stays exact.
Usage: check_manifest.py <repo_root> <merged AndroidManifest.xml>
Run after a release build: the debug manifest also carries tooling components that never ship.
"""
import json, pathlib, sys
import xml.etree.ElementTree as ET

A = "{http://schemas.android.com/apk/res/android}"
root, manifest = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
allow = json.loads((root / "governance/manifest-allowlist.json").read_text(encoding="utf-8"))
tree = ET.parse(manifest).getroot()
package = tree.get("package", "")

def full(name):
    return package + name if name.startswith(".") else name

perms = {e.get(A + "name") for tag in ("uses-permission", "uses-permission-sdk-23") for e in tree.iter(tag)}
exported = {}
app = tree.find("application")
for kind in ("activity", "activity-alias", "service", "receiver", "provider"):
    for e in (app.findall(kind) if app is not None else []):
        if e.get(A + "exported") == "true":
            exported[full(e.get(A + "name"))] = e.get(A + "permission")

errors = []
for p in sorted(perms - allow["permissions"].keys()):
    errors.append(f"permission {p}: not in governance/manifest-allowlist.json")
for p in sorted(allow["permissions"].keys() - perms):
    errors.append(f"permission {p}: allowlisted but no longer in the manifest; remove it")
for name, perm in sorted(exported.items()):
    if name not in allow["exported"]:
        errors.append(f"exported {name} (permission={perm}): not in governance/manifest-allowlist.json")
    elif allow["exported"][name]["permission"] != perm:
        errors.append(f"exported {name}: permission is {perm}, allowlist says {allow['exported'][name]['permission']}")
for name in sorted(allow["exported"].keys() - exported.keys()):
    errors.append(f"exported {name}: allowlisted but no longer exported; remove it")

for e in errors:
    print(e)
print(f"manifest: {'FAIL' if errors else 'OK'} ({len(errors)} errors, {len(perms)} permissions, {len(exported)} exported)")
sys.exit(1 if errors else 0)
