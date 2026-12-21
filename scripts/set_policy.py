#!/usr/bin/env python3
"""Cambia la política de una versión ya publicada (obligatoria, plazo, retirada) editando su update.json.
Lo usa .github/workflows/policy.yml. No toca el APK."""
import argparse, json, re, sys

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--file", default="update.json")
    ap.add_argument("--min-version-code", type=int, default=None)
    ap.add_argument("--mandatory-after", default=None, help="fecha ISO UTC; vacío = sin plazo (obligatoria desde ya si hay mínimo)")
    ap.add_argument("--halted", choices=["true", "false", ""], default="")
    ap.add_argument("--blocked", default=None, help="códigos separados por coma")
    a = ap.parse_args()
    m = json.load(open(a.file, encoding="utf-8"))
    if a.min_version_code is not None:
        m["minVersionCode"] = max(0, a.min_version_code)
    if a.mandatory_after is not None:
        if a.mandatory_after.strip():
            if not re.fullmatch(r"\d{4}-\d{2}-\d{2}(T\d{2}:\d{2}(:\d{2})?Z?)?", a.mandatory_after.strip()):
                sys.exit("mandatory-after debe ser AAAA-MM-DD o AAAA-MM-DDTHH:MM:SSZ")
            m["mandatoryAfter"] = a.mandatory_after.strip()
        else:
            m.pop("mandatoryAfter", None)
    if a.halted:
        m["halted"] = a.halted == "true"
    if a.blocked is not None:
        m["blockedVersionCodes"] = [int(x) for x in a.blocked.replace(" ", "").split(",") if x]
    json.dump(m, open(a.file, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
    print(json.dumps({k: m.get(k) for k in ("versionCode", "minVersionCode", "mandatoryAfter", "halted", "blockedVersionCodes")}))

if __name__ == "__main__":
    main()
