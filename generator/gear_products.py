"""Gear üreteci, ürünler (Faz 13, 2026-11-21 — kullanıcı: "yeni madenler yalnız zırh/silah için olmasın: blok, yarım blok, kapı…").

Depolama bloğu olan her malzeme (kalay … platin) için beş yapı ürünü: yarım blok (slab), merdiven (stairs), kapı (door), tuzak kapısı (trapdoor) ve örs (anvil).
Hepsi veri-güdümlü: yeni malzeme = materials.csv satırı → ürünleri kendiliğinden gelir. Modeller/blockstate'ler vanilla demir kapı/tuzak kapısı/taş merdiven dosyalarından
(26.3 jar'ı) KOPYALANIP malzemenin adı ve rengiyle yeniden yazılır — elle model yazılmaz.

Kapılar ve tuzak kapıları elle açılır (BlockSetType.COPPER) ve metal sesleri çıkarır; sertlik/kazı kapısı depolama bloğuyla aynıdır (külçenin kademesine göre needs_* etiketi).
"""
import json
import re

import gear_art
import gear_model as G
import vanilla

import tiers

KINDS = ("slab", "stairs", "door", "trapdoor", "anvil")
KIND_EN = {"slab": "Slab", "stairs": "Stairs", "door": "Door", "trapdoor": "Trapdoor", "anvil": "Anvil"}
KIND_TR = {"slab": "Yarım Blok", "stairs": "Merdiven", "door": "Kapı", "trapdoor": "Tuzak Kapısı", "anvil": "Örs"}
ANVIL_RESISTANCE = 1200.0   # vanilla örsle aynı patlama direnci (Blocks.ANVIL strength(5.0, 1200.0))


def material_step(m):
    """Malzemenin gear adımı (zırhlı: gear_steps.csv; yalnız aletli: tools.csv; yalnız hammadde — çinko: taş seviyesi, adım 4). gear_data bunu paylaşır."""
    return int(m["tier"]["step"]) if m["armor"] else int(m["tool"]["idx"]) if m["tools"] else 4


def dumps(obj):
    return json.dumps(obj, indent=2, ensure_ascii=False) + "\n"


def product_list(model):
    """[(malzeme, tür, ürün adı, taban blok adı)]"""
    return [(m, kind, f"{m['id']}_{kind}", block) for m, block in G.storage_blocks(model) for kind in KINDS]


def names(model):
    return [name for _, _, name, _ in product_list(model)]


def block_entries(model):
    out = []
    for m, kind, name, block in product_list(model):
        e = dict(id=name, kind=kind, base=block, hardness=5.0, resistance=6.0, material=m["id"])
        if kind == "anvil":
            e.update(resistance=ANVIL_RESISTANCE, break_chance=tiers.anvil_break_chance(material_step(m)))
        out.append(e)
    return out


# ------------------------------------------------------------------------------------------------ assets
def _vanilla_json(path):
    return json.loads(vanilla.read(path).decode("utf-8"))


def _clone(template, replace):
    """Bir vanilla JSON'unu metin düzeyinde (model/doku adlarını değiştirerek) yeniden yazar."""
    text = json.dumps(template)
    for old, new in replace:
        text = text.replace(old, new)
    return json.loads(text)


def asset_files(model, root, item_definition, flat_model):
    out = {}
    for m, kind, name, block in product_list(model):
        c = gear_art.hex_rgb(m["color"])
        side = f"theoria:block/{block}"
        tex = {"bottom": side, "top": side, "side": side}
        if kind == "slab":
            out[f"{root}blockstates/{name}.json"] = dumps({"variants": {"type=bottom": {"model": f"theoria:block/{name}"}, "type=top": {"model": f"theoria:block/{name}_top"},
                                                                       "type=double": {"model": side}}})
            out[f"{root}models/block/{name}.json"] = dumps({"parent": "minecraft:block/slab", "textures": tex})
            out[f"{root}models/block/{name}_top.json"] = dumps({"parent": "minecraft:block/slab_top", "textures": tex})
            out[f"{root}items/{name}.json"] = item_definition(f"theoria:block/{name}")
        elif kind == "stairs":
            state = _clone(_vanilla_json("assets/minecraft/blockstates/stone_stairs.json"),
                           [("minecraft:block/stone_stairs_inner", f"theoria:block/{name}_inner"), ("minecraft:block/stone_stairs_outer", f"theoria:block/{name}_outer"),
                            ("minecraft:block/stone_stairs", f"theoria:block/{name}")])
            out[f"{root}blockstates/{name}.json"] = dumps(state)
            for suffix, parent in (("", "stairs"), ("_inner", "inner_stairs"), ("_outer", "outer_stairs")):
                out[f"{root}models/block/{name}{suffix}.json"] = dumps({"parent": f"minecraft:block/{parent}", "textures": tex})
            out[f"{root}items/{name}.json"] = item_definition(f"theoria:block/{name}")
        elif kind == "door":
            state = _clone(_vanilla_json("assets/minecraft/blockstates/iron_door.json"), [("minecraft:block/iron_door_", f"theoria:block/{name}_")])
            out[f"{root}blockstates/{name}.json"] = dumps(state)
            for part in ("bottom_left", "bottom_left_open", "bottom_right", "bottom_right_open", "top_left", "top_left_open", "top_right", "top_right_open"):
                tpl = _vanilla_json(f"assets/minecraft/models/block/iron_door_{part}.json")
                out[f"{root}models/block/{name}_{part}.json"] = dumps(_clone(tpl, [("minecraft:block/iron_door_top", f"theoria:block/{name}_top"), ("minecraft:block/iron_door_bottom", f"theoria:block/{name}_bottom")]))
            out[f"{root}textures/block/{name}_top.png"] = gear_art.metal_icon("block/iron_door_top", c)
            out[f"{root}textures/block/{name}_bottom.png"] = gear_art.metal_icon("block/iron_door_bottom", c)
            out[f"{root}textures/item/{name}.png"] = gear_art.metal_icon("item/iron_door", c)
            out[f"{root}items/{name}.json"] = item_definition(f"theoria:item/{name}")
            out[f"{root}models/item/{name}.json"] = flat_model("minecraft:item/generated", f"theoria:item/{name}")
        elif kind == "anvil":
            state = _clone(_vanilla_json("assets/minecraft/blockstates/anvil.json"), [("minecraft:block/anvil", f"theoria:block/{name}")])
            out[f"{root}blockstates/{name}.json"] = dumps(state)
            out[f"{root}models/block/{name}.json"] = dumps({"parent": "minecraft:block/template_anvil", "textures": {"particle": f"theoria:block/{name}_body", "body": f"theoria:block/{name}_body", "top": f"theoria:block/{name}_top"}})
            out[f"{root}textures/block/{name}_body.png"] = gear_art.metal_icon("block/anvil", c)
            out[f"{root}textures/block/{name}_top.png"] = gear_art.metal_icon("block/anvil_top", c)
            out[f"{root}items/{name}.json"] = item_definition(f"theoria:block/{name}")
        else:  # trapdoor
            state = _clone(_vanilla_json("assets/minecraft/blockstates/iron_trapdoor.json"), [("minecraft:block/iron_trapdoor_", f"theoria:block/{name}_")])
            out[f"{root}blockstates/{name}.json"] = dumps(state)
            for part in ("bottom", "top", "open"):
                tpl = _vanilla_json(f"assets/minecraft/models/block/iron_trapdoor_{part}.json")
                out[f"{root}models/block/{name}_{part}.json"] = dumps(_clone(tpl, [("minecraft:block/iron_trapdoor", f"theoria:block/{name}")]))
            out[f"{root}textures/block/{name}.png"] = gear_art.metal_icon("block/iron_trapdoor", c)
            out[f"{root}items/{name}.json"] = item_definition(f"theoria:block/{name}_bottom")
    return out


# ------------------------------------------------------------------------------------------------ data
def _shaped(pattern, key, result, count, category):
    return dumps({"type": "minecraft:crafting_shaped", "category": category, "key": key, "pattern": pattern,
                  "result": {"id": result, **({"count": count} if count > 1 else {})}})


def recipes(model, base):
    out = {}
    shaped = _shaped
    for m, kind, name, block in product_list(model):
        ing, blk = m["ingredient"], f"theoria:{block}"
        if kind == "slab":
            out[f"{base}{name}.json"] = shaped(["###"], {"#": blk}, f"theoria:{name}", 6, "building")
        elif kind == "stairs":
            out[f"{base}{name}.json"] = shaped(["#  ", "## ", "###"], {"#": blk}, f"theoria:{name}", 4, "building")
        elif kind == "door":
            out[f"{base}{name}.json"] = shaped(["##", "##", "##"], {"#": ing}, f"theoria:{name}", 3, "redstone")
        elif kind == "trapdoor":
            out[f"{base}{name}.json"] = shaped(["##", "##"], {"#": ing}, f"theoria:{name}", 1, "redstone")
        else:   # anvil: vanilla ile aynı oran (3 blok + 4 külçe)
            out[f"{base}{name}.json"] = shaped(["BBB", " I ", "III"], {"B": blk, "I": ing}, f"theoria:{name}", 1, "misc")
    return out


def loot_tables(model, base):
    """Vanilla 26.3 yağma tablolarıyla aynı biçim (jar'dan okundu): yarım blok çift hâlde 2, kapı yalnız alt yarıdan 1, kalanı 1."""
    out = {}
    for m, kind, name, block in product_list(model):
        entry = {"type": "minecraft:item", "name": f"theoria:{name}"}
        pool = {"rolls": 1, "entries": [entry]}
        if kind == "slab":
            entry["modifier"] = [{"type": "minecraft:set_count", "condition": {"type": "minecraft:match_block", "blocks": f"theoria:{name}", "state": {"type": "double"}}, "count": 2},
                                 {"type": "minecraft:explosion_decay"}]
        else:
            pool["condition"] = {"type": "minecraft:survives_explosion"}
            if kind == "door":
                entry["condition"] = {"type": "minecraft:match_block", "blocks": f"theoria:{name}", "state": {"half": "lower"}}
        out[f"{base}blocks/{name}.json"] = dumps({"type": "minecraft:block", "random_sequence": f"theoria:blocks/{name}", "pools": [pool]})
    return out


def lang(model):
    en, tr = {}, {}
    for m, kind, name, _ in product_list(model):
        en[f"block.theoria.{name}"], tr[f"block.theoria.{name}"] = f"{m['en']} {KIND_EN[kind]}", f"{m['tr']} {KIND_TR[kind]}"
    return en, tr


# ------------------------------------------------------------------------------------------------ tags
def tag(values):
    return dumps({"values": values})


def block_tags(model):
    """Vanilla tür etiketleri (slabs/stairs/doors/trapdoors): oyun mekaniği (kırmızıtaş, tuzak kapısı geçişi, diğer modlar) bunlara bakar."""
    out = {}
    for kind, group in (("slab", "slabs"), ("stairs", "stairs"), ("door", "doors"), ("trapdoor", "trapdoors")):
        out[f"data/minecraft/tags/block/{group}.json"] = tag([f"theoria:{name}" for _, k, name, _ in product_list(model) if k == kind])
        out[f"data/minecraft/tags/item/{group}.json"] = tag([f"theoria:{name}" for _, k, name, _ in product_list(model) if k == kind])
    # Easy Anvils (pakette) her AnvilBlock alt sınıfını kendi kopyasıyla değiştirir → bizim menü ve yok olma şansı hiç çalışmazdı. Bu etiket örslerimizi muaf tutar
    # (yalnız veri: mod yokken etkisiz).
    out["data/easyanvils/tags/block/unaltered_anvils.json"] = dumps({"replace": False, "values": [f"theoria:{name}" for _, k, name, _ in product_list(model) if k == "anvil"]})
    return out
