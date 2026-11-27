#!/usr/bin/env python3
"""Ore Compass generator (2026-11-27): data/compass.csv → theoria/compass.json (the table Java reads), the item model (vanilla's compass needle + a gem), the recipe
and the lang lines. Never edited by hand; checked in.

    python3 -I generator/compass.py            # write
    python3 -I generator/compass.py --check    # exit 1 when the checked-in files differ
"""
import csv, json, pathlib, sys

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import pngio    # noqa: E402
import vanilla  # noqa: E402

ROOT = HERE.parent
GEN = ROOT / "mods-src/theoria/src/generated/compass"
LANG = ROOT / "mods-src/theoria/src/main/resources/assets/theoria/lang"
BLOCKSTATES = ROOT / "mods-src/theoria/src/generated/resources/assets/theoria/blockstates"
OWNED = ("compass.theoria.", "item.theoria.ore_compass")
UPDATE_TICKS = 20

# The recipe is meant to cost something: amethyst (a geode), bronze (tin + copper), two redstone blocks, a compass.
RECIPE = {"type": "minecraft:crafting_shaped", "category": "equipment", "pattern": ["ABA", "RCR", "ABA"],
          "key": {"A": "minecraft:amethyst_shard", "B": "theoria:bronze_ingot", "R": "minecraft:redstone_block", "C": "minecraft:compass"},
          "result": {"id": "theoria:ore_compass"}}

TEXT = {
    "item.theoria.ore_compass": ("Prospector's Compass", "Maden Pusulası"),
    "compass.theoria.title": ("Prospector's Compass", "Maden Pusulası"),
    "compass.theoria.identify": ("Identify and select", "Tanımla ve seç"),
    "compass.theoria.select": ("Select", "Seç"),
    "compass.theoria.selected": ("Selected", "Seçili"),
    "compass.theoria.known": ("Identified", "Tanımlandı"),
    "compass.theoria.unknown": ("Not identified yet", "Henüz tanımlanmadı"),
    "compass.theoria.cost": ("Needs %s × %s (you have %s)", "Gerekli: %s × %s (sende %s)"),
    "compass.theoria.range": ("Searches %s blocks around you", "Çevrendeki %s bloğu tarar"),
    "compass.theoria.pick": ("Click an ore", "Bir maden seç"),
    "compass.theoria.found": ("%s: %s blocks %s %s", "%s: %s blok %s %s"),
    "compass.theoria.level": ("(same level)", "(aynı seviye)"),
    "compass.theoria.none": ("%s: none within %s blocks", "%s: %s blok içinde yok"),
    "compass.theoria.missing": ("Not enough samples: %s × %s", "Yeterli örnek yok: %s × %s"),
    "compass.theoria.learned": ("The compass now knows %s", "Pusula artık %s madenini tanıyor"),
    "compass.theoria.tooltip.use": ("Right-click: ore menu. Hold it to be guided.", "Sağ tık: maden menüsü. Elde tutunca yol gösterir."),
    "compass.theoria.tooltip.known": ("Identified ores: %s / %s", "Tanımlı maden: %s / %s"),
    "compass.theoria.tooltip.selected": ("Looking for: %s", "Aranan: %s"),
}


def dumps(obj):
    return json.dumps(obj, indent=2, ensure_ascii=False) + "\n"


def read_csv(path):
    with open(path, encoding="utf-8", newline="") as f:
        return list(csv.DictReader(line for line in f if not line.startswith("#")))


def entries():
    ores = {r["id"]: r for r in read_csv(ROOT / "data/ores.csv")}
    out = []
    for row in read_csv(ROOT / "data/compass.csv"):
        oid = row["id"]
        blocks = [b for b in (row["blocks"] or "").split("|") if b]
        if not blocks:
            blocks = [f"theoria:{p}{oid}_ore" for p in ("", "deepslate_", "nether_", "end_") if (BLOCKSTATES / f"{p}{oid}_ore.json").is_file()]
            assert blocks, f"compass.csv {oid}: no ore block"
        en, tr = row["en"] or ores[oid]["en"], row["tr"] or ores[oid]["tr"]
        out.append({"id": oid, "sample": row["sample"], "count": int(row["count"]), "range": int(row["range"]), "blocks": blocks, "en": en, "tr": tr})
    missing = set(ores) - {e["id"] for e in out}
    assert not missing, f"compass.csv: ores without a row {sorted(missing)}"
    return out


def gem_pixels():
    clear, dark, mid, light = (0, 0, 0, 0), (28, 80, 92, 255), (70, 200, 214, 255), (210, 252, 255, 255)
    rows = [[clear] * 16 for _ in range(16)]
    for x, y, c in ((13, 12, dark), (12, 13, dark), (13, 13, light), (14, 13, dark), (11, 14, dark), (12, 14, mid), (13, 14, mid), (14, 14, mid), (15, 14, dark),
                    (12, 15, dark), (13, 15, mid), (14, 15, dark)):
        rows[y][x] = c
    return rows


def item_model():
    compass = json.loads(vanilla.read("assets/minecraft/items/compass.json"))["model"]
    spinning = dict(compass["on_false"], target="none")
    needle = {"type": "minecraft:condition", "property": "minecraft:has_component", "component": "minecraft:lodestone_tracker", "on_true": compass["on_true"], "on_false": spinning}
    return {"model": {"type": "minecraft:composite", "models": [needle, {"type": "minecraft:model", "model": "theoria:item/ore_compass_gem"}]}}


def outputs():
    table = entries()
    files = {
        GEN / "theoria/compass.json": dumps({"update_ticks": UPDATE_TICKS, "ores": [{k: e[k] for k in ("id", "sample", "count", "range", "blocks")} for e in table]}),
        GEN / "assets/theoria/items/ore_compass.json": dumps(item_model()),
        GEN / "assets/theoria/models/item/ore_compass_gem.json": dumps({"parent": "minecraft:item/generated", "textures": {"layer0": "theoria:item/ore_compass_gem"}}),
        GEN / "assets/theoria/textures/item/ore_compass_gem.png": pngio.encode(gem_pixels()),
        GEN / "data/theoria/recipe/ore_compass.json": dumps(RECIPE),
    }
    for index, name in enumerate(("en_us", "tr_tr")):
        path = LANG / f"{name}.json"
        merged = {k: v for k, v in json.loads(path.read_text(encoding="utf-8")).items() if not k.startswith(OWNED)}
        merged.update({k: v[index] for k, v in TEXT.items()})
        merged.update({f"compass.theoria.ore.{e['id']}": e[("en", "tr")[index]] for e in table})
        files[path] = dumps(dict(sorted(merged.items())))
    return files


def differs(path, content):
    if not path.exists():
        return True
    return path.read_bytes() != content if isinstance(content, bytes) else path.read_text(encoding="utf-8") != content


def main(argv):
    if not vanilla.available() and "--check" in argv:
        print("compass: vanilla jar not found, check skipped")
        return 0
    files = outputs()
    changed = [p for p, c in files.items() if differs(p, c)]
    if "--check" in argv:
        for p in changed:
            print(f"STALE: {p.relative_to(ROOT)} → python3 -I generator/compass.py")
        print("OK" if not changed else f"HATA ({len(changed)})")
        return 1 if changed else 0
    for p in changed:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(files[p]) if isinstance(files[p], bytes) else p.write_text(files[p], encoding="utf-8")
    print(f"compass: {len(files)} files, {len(changed)} written, {len(entries())} ores")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
