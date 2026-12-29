"""Builds carcore/src/main/resources/obd/dtc.tsv.gz from the OBDex data (CC0-1.0).

Usage: python3 build_dtc.py <folder with P0.yaml P2.yaml P3.yaml B0.yaml C0.yaml U0.yaml U3.yaml> <output.tsv.gz>
The YAML files are data/generic/<family>xxx_enriched.yaml from https://github.com/foerbsnavi/OBDex.
Columns: code, title, description (shortened), up to 3 common causes, MIL flag, emissions flag, cost from, cost to.
"""
import gzip
import re
import sys

import yaml


def clean(text, limit):
    text = re.sub(r"\s+", " ", (text or "")).strip()
    if len(text) <= limit:
        return text
    cut = text[:limit]
    end = max(cut.rfind(". "), cut.rfind("; "))
    return (cut[: end + 1] if end > limit // 2 else cut.rstrip() + " …").strip()


def main(folder, out):
    rows = []
    for family in ["P0", "P2", "P3", "B0", "C0", "U0", "U3"]:
        with open(f"{folder}/{family}.yaml", encoding="utf-8") as f:
            for e in yaml.safe_load(f) or []:
                code = str(e.get("code", "")).strip().upper()
                if not re.fullmatch(r"[PBCU][0-9A-F]{4}", code):
                    continue
                title = clean((e.get("title") or {}).get("en"), 160)
                desc = clean((e.get("description") or {}).get("en"), 320)
                causes = [clean((c.get("label") or {}).get("en"), 90) for c in (e.get("common_causes") or [])][:3]
                flags = e.get("flags") or {}
                cost = (e.get("repair") or {}).get("estimated_cost_eur") or ["", ""]
                cells = [code, title, desc, " | ".join(c for c in causes if c),
                         "1" if flags.get("mil") else "0", "1" if flags.get("emissions_relevant") else "0",
                         str(cost[0] if len(cost) > 0 else ""), str(cost[1] if len(cost) > 1 else "")]
                rows.append("\t".join(c.replace("\t", " ").replace("\n", " ") for c in cells))
    rows.sort()
    with gzip.open(out, "wt", encoding="utf-8", compresslevel=9) as f:
        f.write("# OBDex generic DTCs, CC0-1.0, https://github.com/foerbsnavi/OBDex\n")
        f.write("\n".join(rows) + "\n")
    print(len(rows), "codes")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
