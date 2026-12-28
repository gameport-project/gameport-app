#!/usr/bin/env python3
"""Writes the index of the catalog (core/catalog/src/main/assets/catalog/index.json): each port, its revision and the SHA-256 of its manifest.

Run it after any change to a manifest. The tests check that the index matches the files."""
import hashlib, json, pathlib, sys

root = pathlib.Path(__file__).resolve().parent.parent / "core/catalog/src/main/assets/catalog"
entries = []
for manifest in sorted(root.glob("ports/*/port.json")):
    data = manifest.read_bytes()
    parsed = json.loads(data)
    entries.append({
        "id": parsed["id"],
        "path": manifest.relative_to(root).as_posix(),
        "revision": parsed.get("revision", 1),
        "sha256": hashlib.sha256(data).hexdigest(),
    })
(root / "index.json").write_text(json.dumps({"schemaVersion": 1, "ports": entries}, indent=2, ensure_ascii=False) + "\n")
print(f"{len(entries)} ports in the index", file=sys.stderr)
