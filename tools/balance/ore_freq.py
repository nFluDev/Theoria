#!/usr/bin/env python3
"""Cevher bulunurluğu (2026-11-26, kullanıcı: "elması bulabiliyorsam ama kazamıyorsam ne anlamı kalır? Elmastan değersiz olanlar elmastan kolay bulunabilmeli").

    python3 -I tools/balance/ore_freq.py            # tablo: chunk başına beklenen cevher bloğu (vanilla + Theoria), kural sonucu
    python3 -I tools/balance/ore_freq.py --write    # data/ores.csv `wild_*` sütunlarını ve data/worldgen.json `gold.sparse`'ı buradan yeniden yazar
    python3 -I tools/balance/ore_freq.py --check    # yazılı değerler türetilenle aynı mı + kural yeşil mi (check_data çağırır); çıkış 0 + 'OK'
    python3 -I tools/balance/ore_freq.py --break    # negatif test: bozuk veride kural kırmızı vermeli

TEK KAYNAK: her cevherin **yabani damarı** (her Overworld biyomunda, ev biyomundan bağımsız) bu dosyanın formülünden gelir; `data/ores.csv`'nin `wild_count / wild_size /
wild_rarity` sütunları ve `worldgen.json gold.sparse` bu aracın malıdır (elle düzenlenmez). Yükseklik aralığı (`wild_min_y/max_y`) ve ev damarı elle (yerleşim kimliği).

MODEL (göreli; mutlak sayı iddiası yok): chunk başına beklenen blok = yerleşim sayısı × damar boyu × (1 − hava atma × 0,15) × yükseklik dağılımının dünya içi ve
"kaya" payı. Kaya payı kaba bir arazi varsayımıdır (y ≤ 56 tam kaya, 56-120 arası doğrusal azalır). Vanilla değerleri 26.3 jar'ındaki placed_feature JSON'larından ve
decompile `OreFeatures` damar boylarından okunur; aynı model iki tarafa uygulandığı için karşılaştırma adildir. Gerçek dünyadaki sayım: tools/scan_world.py --blocks.

KURAL: kazı kapısı sırasına (balance/ores.csv tool_idx) göre dizilen cevherlerde yabani bulunurluk azalmaz; elmasın kapısından (kobalt kazma) önce gelen HER cevher
yalnız yabani damarıyla bile vanilla elmasın ≥ MIN_OVER_DIAMOND katıdır; elmastan sonrakiler vanilla elmastan seyrektir.
"""
import argparse
import csv
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "generator"))
import vanilla  # noqa: E402

ORES_CSV = ROOT / "data/ores.csv"
GATES_CSV = ROOT / "data/balance/ores.csv"
WORLDGEN = ROOT / "data/worldgen.json"
SOURCES = ROOT / "mods-src/theoria/build/moddev/artifacts"

# ─── Ayar (tek kaynak) ────────────────────────────────────────────────────────────────────────────────
MIN_OVER_DIAMOND = 1.5     # elmastan hemen önceki cevher (vanadyum) ≥ vanilla elmas × bu (yalnız yabani damar)
CAP_OVER_IRON = 0.6        # ilk cevher (kalay) = vanilla demir × bu; arası geometrik iner (gelişim: her kapı biraz daha seyrek)
ABOVE_DIAMOND = 0.80       # elmastan sonra her alet adımı × bu (vanilla elmastan seyrek)
FLOOR_OVER_DIAMOND = 0.10  # en nadir cevher (platin) bile ≥ vanilla elmas × bu
AIR_EXPOSED = 0.15         # damar bloklarının hava ile temas payı (discard_chance_on_air_exposure bunu atar)
# 2026-11-27 (kullanıcı: elmasa kadar Overworld · Mitril'e kadar Nether · sonrası End). Nether/End cevherinin hedefi doğrudan TAM CHUNK BAŞINA BLOK (End: karası olan
# chunk) — referans: üretilmiş Overworld'de elmas ≈ 17, Nether'de antik enkaz ≈ 1,6. DIM_YIELD = tek damarın bıraktığı ortalama blok, DIM_SIZE boyundaki damarla
# GERÇEK üretimde ölçüldü (runDevClient -PdevClient=oremeasure); yerleşim sayısı = hedef / verim. Kapı sırasında hedef artmaz.
DIM_TARGET = {"nether": {"titanium": 17.0, "adamantite": 13.0, "lonsdaleit": 13.0, "iridium": 8.5, "mithril": 4.5},
              "end": {"osmium": 9.0, "orichalcum": 6.0, "platinum": 3.1}}
DIM_SIZE = {"nether": 8, "end": 8}
DIM_YIELD = {"nether": 4.2, "end": 3.1}


def vein_size(tool_idx):
    """Erken cevherde büyük damar (bulunca dolu dolu), geç cevherde küçük: 8 → 3."""
    return max(3, min(8, round(8 - tool_idx * 0.2)))


# ─── Yükseklik dağılımı ve kaya payı ──────────────────────────────────────────────────────────────────
WORLD_MIN, WORLD_MAX = -64, 319


def rock(y):
    if y <= 56:
        return 1.0
    if y <= 120:
        return 1.0 - 0.92 * (y - 56) / 64
    if y <= 256:
        return 0.08 - 0.07 * (y - 120) / 136
    return 0.0


def anchor(a):
    if "absolute" in a:
        return a["absolute"]
    if "above_bottom" in a:
        return WORLD_MIN + a["above_bottom"]
    if "below_top" in a:
        return WORLD_MAX - a["below_top"]
    raise ValueError(a)


def height_factor(kind, lo, hi):
    """Dağılımın kaya içine düşen beklenen payı (dünya dışına düşen yerleşim boşa gider)."""
    ys = range(lo, hi + 1)
    if kind == "uniform":
        w = [1.0 for _ in ys]
    else:   # trapezoid, plato 0 → üçgen
        mid = (lo + hi) / 2
        w = [max(0.0, 1 - abs(y - mid) / ((hi - lo) / 2 + 1)) for y in ys]
    total = sum(w)
    return sum(wi * (rock(y) if WORLD_MIN <= y <= WORLD_MAX else 0.0) for wi, y in zip(w, ys)) / total


def expected(placements, size, discard, kind, lo, hi):
    return placements * size * (1 - discard * AIR_EXPOSED) * height_factor(kind, lo, hi)


# ─── Vanilla ──────────────────────────────────────────────────────────────────────────────────────────
VANILLA_SIZES_FALLBACK = {"ore_coal": (17, 0), "ore_coal_buried": (17, 0.5), "ore_iron": (9, 0), "ore_iron_small": (4, 0), "ore_gold": (9, 0), "ore_gold_buried": (9, 0.5),
                          "ore_redstone": (8, 0), "ore_diamond_small": (4, 0.5), "ore_diamond_large": (12, 0.7), "ore_diamond_buried": (8, 1.0), "ore_diamond_medium": (8, 0.5),
                          "ore_lapis": (7, 0), "ore_lapis_buried": (7, 1.0), "ore_copper_small": (10, 0), "ore_copper_large": (20, 0)}
VANILLA_GROUPS = {"coal": ("ore_coal_upper", "ore_coal_lower"), "copper": ("ore_copper",), "iron": ("ore_iron_upper", "ore_iron_middle", "ore_iron_small"),
                  "redstone": ("ore_redstone", "ore_redstone_lower"), "lapis": ("ore_lapis", "ore_lapis_buried"),
                  "diamond": ("ore_diamond", "ore_diamond_medium", "ore_diamond_large", "ore_diamond_buried"),
                  "gold (vanilla, kaldırıldı)": ("ore_gold", "ore_gold_lower")}


def vanilla_sizes():
    """Damar boyu + hava atma: decompile OreFeatures.java (varsa), yoksa 26.3'ten okunmuş sabitler."""
    jars = sorted(SOURCES.glob("minecraft-patched-*-sources.jar"))
    if jars:
        import zipfile
        src = zipfile.ZipFile(jars[0]).read("net/minecraft/data/worldgen/features/OreFeatures.java").decode("utf-8")
        found = {m.group(1).lower(): (int(m.group(2)), float(m.group(3) or 0)) for m in
                 re.finditer(r"register\(\s*(ORE_\w+),\s*new OreFeature\([^,]+,\s*(\d+)(?:,\s*([\d.]+)F)?\)", src)}
        if found:
            return {**VANILLA_SIZES_FALLBACK, **found}
    return VANILLA_SIZES_FALLBACK


def vanilla_freq():
    sizes = vanilla_sizes()
    out = {}
    for name, feats in VANILLA_GROUPS.items():
        total = 0.0
        for f in feats:
            raw = vanilla.read(f"data/minecraft/worldgen/placed_feature/{f}.json")
            if raw is None:
                continue
            d = json.loads(raw)
            size, discard = sizes[d["feature"].split(":")[1]]
            placements, kind, lo, hi = 1.0, "uniform", 0, 0
            for p in d["placement"]:
                if p["type"] == "minecraft:count":
                    placements *= p["count"] if isinstance(p["count"], int) else 1
                elif p["type"] == "minecraft:rarity_filter":
                    placements /= p["chance"]
                elif p["type"] == "minecraft:height_range":
                    h = p["height"]
                    kind = h["type"].split(":")[1]
                    lo, hi = anchor(h["min_inclusive"]), anchor(h["max_inclusive"])
            total += expected(placements, size, discard, kind, lo, hi)
        out[name] = total
    return out


# ─── Theoria ──────────────────────────────────────────────────────────────────────────────────────────
def read_csv(path):
    with open(path, newline="", encoding="utf-8") as f:
        return list(csv.DictReader(f))


def gates():
    return {r["ore"]: int(r["tool_idx"]) for r in read_csv(GATES_CSV)}


def placement_of(o):
    rarity, count = int(o["wild_rarity"]), int(o["wild_count"])
    return 1.0 / rarity if rarity > 0 else float(count)


def unit_of(o, size):
    """Chunk başına tek yerleşimin beklenen bloğu: Overworld'de yükseklik/kaya modeli, Nether/End'de boyutun kaya payı."""
    if o["dimension"] != "overworld":
        return DIM_YIELD[o["dimension"]] * size / DIM_SIZE[o["dimension"]]
    return expected(1.0, size, 0.0, "uniform", int(o["wild_min_y"]), int(o["wild_max_y"]))


def theoria_wild(ores, gold):
    out = {}
    for o in ores:
        out[o["id"]] = placement_of(o) * unit_of(o, int(o["wild_size"]))
    g = gold["sparse"]
    p = 1.0 / g["rarity"] if "rarity" in g else float(g["count"])
    out["gold"] = expected(p, g["size"], 0.0, "uniform", g["min_y"], g["max_y"])
    return out


def target(tool_idx, diamond_idx, e_diamond, e_iron, first_idx=1):
    if tool_idx < diamond_idx:
        lo, hi = e_diamond * MIN_OVER_DIAMOND, e_iron * CAP_OVER_IRON     # kapı (elmas − 1) → lo, kapı first_idx → hi
        x = (diamond_idx - 1 - tool_idx) / (diamond_idx - 1 - first_idx)
        return lo * (hi / lo) ** max(0.0, min(1.0, x))
    return max(e_diamond * FLOOR_OVER_DIAMOND, e_diamond * ABOVE_DIAMOND ** (tool_idx - diamond_idx + 1))


def derive(ores, gold, v):
    """Hedef bulunurluğa göre (yerleşim, boy) — yerleşim ≥ 1 → count, < 1 → rarity_filter 1/N. Kapı sırasıyla gezilir: tam sayıya yuvarlama bir önceki
    (daha ucuz) cevheri geçerse yerleşim bir azaltılır (kural: kapı sırasında bulunurluk artmaz)."""
    g = gates()
    e_d, e_i = v["diamond"], v["iron"]
    items = ores + [dict(id="gold", dimension="overworld", wild_min_y=gold["sparse"]["min_y"], wild_max_y=gold["sparse"]["max_y"])]
    rows, prevs = [], {}
    for o in sorted(items, key=lambda o: g[o["id"]]):
        t = g[o["id"]]
        dim = o["dimension"]
        prev = prevs.get(dim)
        size = vein_size(t) if dim == "overworld" else DIM_SIZE[dim]
        want = target(t, g["diamond"], e_d, e_i) if dim == "overworld" else DIM_TARGET[dim][o["id"]]
        unit = unit_of(o, size)
        p = want / unit
        count, rarity = (round(p), 0) if p >= 1 else (0, max(2, round(1 / p)))
        actual = lambda: unit * (count if count else 1.0 / rarity)
        while prev is not None and t > prev[0] and actual() > prev[1] + 1e-9:
            if count > 1:
                count -= 1
            else:
                count, rarity = 0, max(2, rarity + 1)
        rows.append(dict(id=o["id"], tool_idx=t, size=size, count=count, rarity=rarity, target=want))
        prevs[dim] = (t, actual()) if prev is None or t > prev[0] else (t, min(prev[1], actual()))
    return rows


def rule(freq, v, g, errs, dims):
    """Overworld: elmas kapısından önceki her cevher ≥ elmas × MIN_OVER_DIAMOND, sonrakiler elmastan seyrek. Her boyutta: kapı sırasında bulunurluk artmaz."""
    e_d = v["diamond"]
    for dim in ("overworld", "nether", "end"):
        order = sorted((t, oid) for oid, t in g.items() if oid in freq and dims.get(oid, "overworld") == dim)
        prev = None
        for t, oid in order:
            e = freq[oid]
            if dim == "overworld" and t < g["diamond"] and e < e_d * MIN_OVER_DIAMOND - 1e-9:
                errs.append(f"{oid}: yabani bulunurluk {e:.1f} < elmas {e_d:.1f} × {MIN_OVER_DIAMOND} (elmastan değersiz, elmastan kolay bulunmalı)")
            if dim == "overworld" and t > g["diamond"] and e >= e_d:
                errs.append(f"{oid}: elmastan değerli ama elmas kadar bol ({e:.1f} ≥ {e_d:.1f})")
            if dim != "overworld" and e < min(DIM_TARGET[dim].values()) * 0.75:
                errs.append(f"{oid} ({dim}): bulunurluk {e:.1f} hedef tabanının altında")
            if prev and t > prev[0] and e > prev[2] * 1.0001:
                errs.append(f"{oid} (kazma {t}) {e:.1f} > {prev[1]} (kazma {prev[0]}) {prev[2]:.1f}: {dim}: kapı sırasında bulunurluk artmamalı")
            prev = (t, oid, e)


def main(argv):
    ap = argparse.ArgumentParser()
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--break", dest="broken", action="store_true")
    a = ap.parse_args(argv)
    if not vanilla.available():
        print("ore_freq: vanilla jar yok — atlandı (THEORIA_VANILLA_JAR)", file=sys.stderr)
        print("OK")
        return 0
    v = vanilla_freq()
    ores = read_csv(ORES_CSV)
    wg = json.loads(WORLDGEN.read_text(encoding="utf-8"))
    rows = derive(ores, wg["gold"], v)
    by = {r["id"]: r for r in rows}
    if a.write:
        for o in ores:
            r = by[o["id"]]
            o.update(wild_count=str(r["count"]), wild_size=str(r["size"]), wild_rarity=str(r["rarity"]))
        with open(ORES_CSV, "w", newline="", encoding="utf-8") as f:
            w = csv.DictWriter(f, fieldnames=list(ores[0].keys()), lineterminator="\n")
            w.writeheader()
            w.writerows(ores)
        r = by["gold"]
        sparse = {k: v_ for k, v_ in wg["gold"]["sparse"].items() if k not in ("count", "rarity", "size")}
        wg["gold"]["sparse"] = {**({"count": r["count"]} if r["count"] else {"rarity": r["rarity"]}), "size": r["size"], **sparse}
        WORLDGEN.write_text(json.dumps(wg, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        ores = read_csv(ORES_CSV)
        wg = json.loads(WORLDGEN.read_text(encoding="utf-8"))
    errs = []
    if a.broken:   # elmastan değersiz gümüşü elmas kadar nadir yap → kırmızı beklenir
        for o in ores:
            if o["id"] == "silver":
                o.update(wild_count="0", wild_rarity="40", wild_size="3")
    freq = theoria_wild(ores, wg["gold"])
    g = gates()
    rule(freq, v, g, errs, {o["id"]: o["dimension"] for o in ores})
    if a.check and not a.broken:
        for o in ores:
            r = by[o["id"]]
            if (int(o["wild_count"]), int(o["wild_size"]), int(o["wild_rarity"])) != (r["count"], r["size"], r["rarity"]):
                errs.append(f"data/ores.csv {o['id']}: wild_* elle değişmiş/bayat (python3 -I tools/balance/ore_freq.py --write)")
        sp, r = wg["gold"]["sparse"], by["gold"]
        if (sp.get("count", 0), sp["size"], sp.get("rarity", 0)) != (r["count"], r["size"], r["rarity"]):
            errs.append("worldgen.json gold.sparse bayat (python3 -I tools/balance/ore_freq.py --write)")
    if not a.check or a.broken:
        print("Vanilla (chunk başına beklenen blok, model): " + " · ".join(f"{k} {e:.1f}" for k, e in v.items()))
        print(f"{'cevher':<11}{'kazma':>6}{'yabani':>9}{'× elmas':>9}{'boy':>5}{'yerleşim':>10}")
        for t, oid in sorted((t, oid) for oid, t in g.items() if oid in freq):
            o = next((x for x in ores if x["id"] == oid), None)
            place = (f"{o['wild_count']}/chunk" if int(o["wild_count"]) else f"1/{o['wild_rarity']}") if o else \
                (f"{wg['gold']['sparse'].get('count')}/chunk" if "count" in wg["gold"]["sparse"] else f"1/{wg['gold']['sparse']['rarity']}")
            size = o["wild_size"] if o else wg["gold"]["sparse"]["size"]
            print(f"{oid:<11}{t:>6}{freq[oid]:>9.1f}{freq[oid] / v['diamond']:>9.2f}{size:>5}{place:>10}")
    if a.broken:
        ok = bool(errs)
        print("negatif test: " + ("kırmızı verdi (doğru)" if ok else "YEŞİL KALDI (denetleyici kör)"))
        return 0 if ok else 1
    for e in errs:
        print(" ✗ " + e)
    print("OK" if not errs else f"HATA ({len(errs)})")
    return 0 if not errs else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
