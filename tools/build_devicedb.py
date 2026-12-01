#!/usr/bin/env python3
"""Builds the bundled device database in app/src/main/assets/devicedb/.

Sources (not committed; fetch them yourself, see docs/DEVICE_DATABASE.md):
  --oui   index.json from the npm package "oui-data" (BSD-2-Clause, IEEE MA-L/MA-M/MA-S registry as JSON)
  --bn    the "bluetooth_numbers" directory from the PyPI wheel "bluetooth-numbers" (MIT, Bluetooth SIG numbers)

Outputs: oui.bin (vendor lookup by address), companies.tsv, services.tsv, meta.txt.
fingerprints.tsv is written by hand and is not touched here.
"""
import argparse, datetime, importlib.util, json, os, re, struct, sys

TOKEN_FIXES = {
    "INC": "Inc.", "INC.": "Inc.", "LTD": "Ltd.", "LTD.": "Ltd.", "CO": "Co.", "CO.": "Co.", "CORP": "Corp.", "CORP.": "Corp.",
    "CORPORATION": "Corporation", "LLC": "LLC", "GMBH": "GmbH", "AG": "AG", "SA": "SA", "BV": "BV", "NV": "NV", "AB": "AB",
    "AS": "AS", "OY": "Oy", "PTE": "Pte", "PTY": "Pty", "LIMITED": "Limited", "COMPANY": "Company", "TECHNOLOGY": "Technology",
    "TECHNOLOGIES": "Technologies", "ELECTRONICS": "Electronics", "ELECTRONIC": "Electronic", "SYSTEMS": "Systems",
    "COMMUNICATIONS": "Communications", "INTERNATIONAL": "International", "INDUSTRIES": "Industries", "SEMICONDUCTOR": "Semiconductor",
    "AND": "and", "OF": "of", "THE": "the", "FOR": "for", "&": "&", "KG": "KG", "SRL": "S.r.l.", "SPA": "S.p.A.", "SAS": "SAS",
}

def smart_title(name: str) -> str:
    letters = [c for c in name if c.isalpha()]
    if not letters or not all(c.isupper() for c in letters):
        return name
    words = []
    for i, w in enumerate(name.split(" ")):
        up = w.upper()
        if up in TOKEN_FIXES and (i > 0 or up not in ("AND", "OF", "THE", "FOR")):
            words.append(TOKEN_FIXES[up])
        elif len(re.sub(r"[^A-Za-z]", "", w)) <= 3 and re.sub(r"[^A-Za-z]", "", w):
            words.append(w)  # IBM, HP, ZTE, LG ...
        else:
            words.append("-".join(p[:1] + p[1:].lower() for p in w.split("-")))
    return " ".join(words)

def load_bn(path):
    spec = {}
    for mod in ("_companies", "_services"):
        src = open(os.path.join(path, mod + ".py"), encoding="utf-8").read()
        spec[mod] = src
    return spec

def parse_dict_lines(src, pattern):
    out = []
    for m in re.finditer(pattern, src):
        out.append(m.groups())
    return out

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--oui", required=True)
    ap.add_argument("--bn", required=True)
    ap.add_argument("--out", default=os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "devicedb"))
    ap.add_argument("--source-note", default="")
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)

    data = json.load(open(a.oui, encoding="utf-8"))
    tables = {24: {}, 28: {}, 36: {}}
    for key, text in data.items():
        first = text.split("\n")[0].strip()
        if not first or first.lower() == "private":
            continue
        bits = {6: 24, 7: 28, 9: 36}.get(len(key))
        if bits is None:
            continue
        tables[bits][int(key, 16)] = smart_title(first)

    names = sorted({n for t in tables.values() for n in t.values()})
    index = {n: i for i, n in enumerate(names)}
    blob = bytearray()
    offsets = []
    for n in names:
        offsets.append(len(blob))
        blob += n.encode("utf-8")
    offsets.append(len(blob))

    out = bytearray(b"DOUI")
    out += struct.pack(">II", 1, len(names))
    out += struct.pack(f">{len(offsets)}I", *offsets)
    out += blob
    for bits in (24, 28, 36):
        keys = sorted(tables[bits])
        out += struct.pack(">I", len(keys))
        out += struct.pack(f">{len(keys)}Q", *keys)
        out += struct.pack(f">{len(keys)}I", *[index[tables[bits][k]] for k in keys])
    open(os.path.join(a.out, "oui.bin"), "wb").write(out)

    bn = load_bn(a.bn)
    companies = parse_dict_lines(bn["_companies"], r'0x([0-9A-Fa-f]{4}):\s*"((?:[^"\\]|\\.)*)"')
    with open(os.path.join(a.out, "companies.tsv"), "w", encoding="utf-8") as f:
        for cid, name in companies:
            f.write(f"{cid.lower()}\t{name}\n")
    services = parse_dict_lines(bn["_services"], r'(0x[0-9A-Fa-f]{4}|UUID\("[0-9A-Fa-f-]{36}"\)):\s*"((?:[^"\\]|\\.)*)"')
    with open(os.path.join(a.out, "services.tsv"), "w", encoding="utf-8") as f:
        for key, name in services:
            k = key[2:].lower() if key.startswith("0x") else key[6:-2].lower()
            f.write(f"{k}\t{name}\n")

    counts = {b: len(t) for b, t in tables.items()}
    with open(os.path.join(a.out, "meta.txt"), "w", encoding="utf-8") as f:
        f.write(f"built={datetime.date.today().isoformat()}\n")
        f.write(f"oui_ma_l={counts[24]}\noui_ma_m={counts[28]}\noui_ma_s={counts[36]}\n")
        f.write(f"companies={len(companies)}\nservices={len(services)}\n")
        f.write("sources=IEEE Registration Authority OUI registry (via oui-data, BSD-2-Clause); Bluetooth SIG assigned numbers (via bluetooth-numbers / Nordic Semiconductor Bluetooth Numbers Database, MIT)\n")
        if a.source_note:
            f.write(f"note={a.source_note}\n")
    print("names", len(names), "tables", counts, "companies", len(companies), "services", len(services), "oui.bin", len(out), "bytes")

if __name__ == "__main__":
    main()
