#!/usr/bin/env python3
"""Genera update.json (schema 1) para una versión de Arcadia. Lo usa .github/workflows/release.yml.

Nunca se quitan ni renombran campos del schema 1: las versiones viejas de la app deben seguir entendiéndolo.
"""
import argparse, hashlib, json, os, re, sys, datetime

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", required=True)
    ap.add_argument("--version-code", type=int, required=True)
    ap.add_argument("--version-name", required=True)
    ap.add_argument("--repo", required=True)
    ap.add_argument("--tag", required=True)
    ap.add_argument("--notes-file", default="")
    ap.add_argument("--min-version-code", type=int, default=0)
    ap.add_argument("--mandatory-after", default="")
    ap.add_argument("--out", default="update.json")
    a = ap.parse_args()

    size = os.path.getsize(a.apk)
    h = hashlib.sha256()
    with open(a.apk, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    sha = h.hexdigest()
    notes = ""
    if a.notes_file and os.path.exists(a.notes_file):
        notes = open(a.notes_file, encoding="utf-8").read().strip()
    name = os.path.basename(a.apk)
    m = {
        "schema": 1,
        "versionCode": a.version_code,
        "versionName": a.version_name,
        "packageName": "com.bibliotecayt",
        "apkUrl": f"https://github.com/{a.repo}/releases/download/{a.tag}/{name}",
        "sha256": sha,
        "sizeBytes": size,
        "notes": notes[:4000],
        "publishedAt": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "minVersionCode": a.min_version_code,
        "halted": False,
        "blockedVersionCodes": [],
    }
    if a.mandatory_after:
        m["mandatoryAfter"] = a.mandatory_after
    # mismas reglas que la app (UpdateLogic.parseManifest): si no pasan acá, no se publica
    assert re.fullmatch(r"[0-9a-f]{64}", m["sha256"])
    assert m["apkUrl"].startswith("https://github.com/")
    assert m["versionCode"] >= 1 and 0 < len(m["versionName"]) <= 32 and 0 < size <= 2_000_000_000
    with open(a.out, "w", encoding="utf-8") as f:
        json.dump(m, f, ensure_ascii=False, indent=2)
        f.write("\n")
    with open(name + ".sha256", "w") as f:
        f.write(f"{sha}  {name}\n")
    print(f"{a.out}: versión {a.version_name} ({a.version_code}), {size} bytes, sha256 {sha}")

if __name__ == "__main__":
    sys.exit(main())
