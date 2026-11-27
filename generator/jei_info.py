#!/usr/bin/env python3
"""JEI bilgi sayfaları (Faz 13, 2026-11-21 — kullanıcı: "çoğu özel itemin JEI bilgileri çıkmıyor").

Her Theoria cevheri / ham maddesi / külçesi / bloğu / zırh-silahı (ve Theoria'nın yeniden ayarladığı vanilla altın cevheri) için JEI'ın "Bilgi" sekmesinde görünecek metin üretilir:
nerede bulunur, hangi aletle kazılır, neyden üretilir, hangi yaratıklar düşürür, hangi sandıklarda çıkar, kademesi nedir. Metinler veriden (ores/materials/alloys/mob_drops/structures + balance CSV'leri) türetilir:
yeni malzeme = CSV satırı → bilgi sayfası kendiliğinden gelir. Java yalnız eşyaları kayıt defterinden bulup `IRecipeRegistration#addItemStackInfo` çağırır (dev.theoria.jei.TheoriaJeiPlugin).

  python3 -I generator/jei_info.py            # yaz
  python3 -I generator/jei_info.py --check    # güncel mi

Çıktılar: mods-src/theoria/src/generated/jei/theoria/jei_info.json (jar'a gömülü: [{items:[kimlik…], key}]) ve lang anahtarları `jei.theoria.info.*`
(src/main/resources/assets/theoria/lang/{en_us,tr_tr}.json içinde birleştirilir; bu önek bu üretecin malıdır).
"""
import csv
import json
import pathlib
import sys

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(HERE.parent / "tools/balance"))
import structures as S  # noqa: E402  (LOOT tablosu: hangi sandıkta hangi eşya)
import gear_model as G  # noqa: E402
import tiers  # noqa: E402

ROOT = HERE.parent
DATA = ROOT / "data"
OUT = ROOT / "mods-src/theoria/src/generated/jei/theoria/jei_info.json"
LANG = ROOT / "mods-src/theoria/src/main/resources/assets/theoria/lang"
GEAR_JSON = ROOT / "mods-src/theoria/src/generated/resources/theoria/gear.json"
PREFIX = "jei.theoria."

PIECES = ("helmet", "chestplate", "leggings", "boots", "sword", "axe", "pickaxe", "shovel", "hoe", "spear")
BIOME_TAGS = {  # etiket → (EN, TR)
    "#c:is_swamp": ("swamps", "bataklıklar"), "#minecraft:is_hill": ("hills", "tepeler"), "#c:is_plains": ("plains", "ovalar"), "#c:is_river": ("rivers", "nehirler"),
    "#minecraft:is_taiga": ("taigas", "taygalar"), "#minecraft:is_forest": ("forests", "ormanlar"), "#c:is_snowy": ("snowy biomes", "karlı biyomlar"),
    "#c:is_desert": ("deserts", "çöller"), "#c:is_badlands": ("badlands", "badlands"), "#minecraft:is_mountain": ("mountains", "dağlar"), "#minecraft:is_overworld": ("every Overworld biome", "her Overworld biyomu"),
}
VANILLA_MOBS = {"zombie": ("Zombie", "Zombi"), "skeleton": ("Skeleton", "İskelet"), "stray": ("Stray", "Don İskeleti"), "bogged": ("Bogged", "Bataklık İskeleti"),
                "wither_skeleton": ("Wither Skeleton", "Wither İskeleti"), "wolf": ("Wolf", "Kurt")}


def read_csv(path):
    with open(path, encoding="utf-8", newline="") as f:
        return [{k: v for k, v in row.items() if k is not None} for row in csv.DictReader(f)]


def join(items, lang):
    items = list(items)
    if len(items) <= 1:
        return "".join(items)
    return ", ".join(items[:-1]) + (" and " if lang == "en" else " ve ") + items[-1]


class Model:
    def __init__(self):
        self.materials = {r["id"]: r for r in read_csv(DATA / "materials.csv")}
        self.ores = {r["id"]: r for r in read_csv(DATA / "ores.csv")}
        self.biomes = {r["id"]: r for r in read_csv(DATA / "biomes.csv")}
        self.mobs = {r["id"]: r for r in read_csv(DATA / "mobs.csv")}
        self.alloys = read_csv(DATA / "alloys.csv")
        self.drops = read_csv(DATA / "mob_drops.csv") + read_csv(DATA / "drops.csv")
        self.structures = read_csv(DATA / "structures.csv")
        self.gates = {r["ore"]: r for r in read_csv(DATA / "balance/ores.csv")}
        self.gear = {r["id"]: r for r in read_csv(DATA / "balance/gear_steps.csv")}
        self.tool_by_step = {int(step): tid for step, tid in tiers.TOOLS}
        self.gear_json = json.loads(GEAR_JSON.read_text(encoding="utf-8"))

    def mat_name(self, mid, lang):
        m = self.materials[mid]
        return m["en"] if lang == "en" else m["tr"]

    def item_name(self, item, lang):
        """Tarif girdisinin okunur adı (külçe/toz/mücevher)."""
        ns, _, name = item.partition(":")
        if name == "carbon_dust":
            return "Carbon Dust" if lang == "en" else "Karbon Tozu"
        base = name.removesuffix("_ingot")
        m = self.materials.get(base)
        if m:
            gem = not name.endswith("_ingot")
            return m["en"] if gem and lang == "en" else m["tr"] if gem else (m["en"] + " Ingot" if lang == "en" else m["tr"] + " Külçesi")
        return name.replace("_", " ")

    def biome_names(self, spec, lang):
        out = []
        for part in spec.split("|"):
            if part in BIOME_TAGS:
                out.append(BIOME_TAGS[part][0 if lang == "en" else 1])
            elif part in self.biomes:
                b = self.biomes[part]
                out.append(b["en"] if lang == "en" else b["tr"])
        return out

    def tool_for_gate(self, ore_id, lang):
        g = self.gates.get(ore_id)
        if not g or not g["tool"]:
            return None
        return self.mat_name(g["tool"], lang)

    def mob_name(self, entity, lang):
        if entity.startswith("theoria:") or entity in self.mobs:
            m = self.mobs.get(entity.split(":")[-1])
            if m:
                return m["en"] if lang == "en" else m["tr"]
        e = entity.split(":")[-1]
        if e in VANILLA_MOBS:
            return VANILLA_MOBS[e][0 if lang == "en" else 1]
        return e

    def drop_sources(self, item):
        mobs = [(r["entity"], float(r["chance"])) for r in self.drops if r["item"] == item]
        return sorted(mobs, key=lambda x: -x[1])

    def chests_with(self, item):
        names = {}
        for table, pools in S.LOOT.items():
            if any(e.get("name") == item for p in pools for e in p["entries"]):
                for row in self.structures:
                    if row["loot"] == f"chests/{table}":
                        names.setdefault(row["id"], row)
        return list(names.values())

    def struct_name(self, row, lang):
        return row["en"] if lang == "en" else row["tr"]


def sentences(model):
    """[(items, key, en, tr)]"""
    out = []
    M = model

    def add(items, key, en, tr):
        out.append((items, PREFIX + "info." + key, en, tr))

    # --- cevherler (Theoria + vanilla altın)
    for oid, o in M.ores.items():
        tool = {lang: M.tool_for_gate(oid, lang) for lang in ("en", "tr")}
        if o["dimension"] == "overworld":
            homes = {lang: join(M.biome_names(o["biomes"], lang), lang) for lang in ("en", "tr")}
            wild_en = f" Wild veins also appear in every Overworld biome (Y {o['wild_min_y']} to {o['wild_max_y']})." if o["wild_min_y"] else ""
            wild_tr = f" Yabani damarlar her Overworld biyomunda da çıkar (Y {o['wild_min_y']} ile {o['wild_max_y']})." if o["wild_min_y"] else ""
            where_en = f"Found between Y {o['min_y']} and {o['max_y']}, most often in: {homes['en']}.{wild_en}"
            where_tr = f"Y {o['min_y']} ile {o['max_y']} arasında bulunur, en çok: {homes['tr']}.{wild_tr}"
        else:
            place = {"nether": ("in the Nether, in netherrack, basalt and blackstone", "Nether'de; netherrack, bazalt ve karataş içinde"),
                     "end": ("in the End, inside End stone (outer islands included)", "End'de; End taşının içinde (dış adalar dahil)")}[o["dimension"]]
            if o["dimension"] == "nether":
                depth_en, depth_tr = f"Y {o['wild_min_y']} to {o['wild_max_y']}", f"Y {o['wild_min_y']} ile {o['wild_max_y']}"
            else:
                d = json.loads((DATA / "worldgen.json").read_text(encoding="utf-8"))["end_ore_depth"]
                depth_en, depth_tr = f"{d['min']}-{d['max']} blocks under the surface", f"yüzeyin {d['min']}-{d['max']} blok altında"
            where_en = f"Found only {place[0]} ({depth_en}), in every biome there."
            where_tr = f"Yalnız {place[1]} bulunur ({depth_tr}), oradaki her biyomda."
        en = f"{o['en']} ore. {where_en} Needs a {tool['en']} pickaxe or better to mine; smelt it (furnace or blast furnace) for {o['en']}."
        tr = f"{o['tr']} cevheri. {where_tr} Kazmak için en az {tool['tr']} kazma gerekir; ocakta ya da yüksek fırında eritince {o['tr']} verir."
        variants = o["variants"].split("+")
        # the block(s) that generate today first; the old overworld blocks of Nether/End ores stay listed (existing worlds)
        order = [o["dimension"]] if o["dimension"] != "overworld" else []
        blocks = [f"theoria:{G.VARIANTS[v]}{oid}_ore" for v in order + [v for v in G.VARIANTS if v not in order] if v in variants]
        add(blocks, f"ore.{oid}", en, tr)
        raw = o["drop"]
        sources = M.drop_sources("theoria:" + raw)
        mobs_en = join([M.mob_name(e, "en") for e, _ in sources[:5]], "en")
        mobs_tr = join([M.mob_name(e, "tr") for e, _ in sources[:5]], "tr")
        chests = M.chests_with("theoria:" + raw)
        ch_en = join([M.struct_name(c, "en") for c in chests], "en")
        ch_tr = join([M.struct_name(c, "tr") for c in chests], "tr")
        final = M.materials[oid]["ingredient"] == "theoria:" + raw   # Lonsdaleit gibi: cevher doğrudan son ürünü düşürür, eritilecek ham madde yok
        en = f"{o['en'] if final else 'Raw ' + o['en']}: drops from {o['en']} ore (Fortune adds more)."
        tr = f"{o['tr'] if final else 'Ham ' + o['tr']}: {o['tr']} cevherinden düşer (Servet artırır)."
        if mobs_en:
            en += f" Also dropped by: {mobs_en}."
            tr += f" Şu yaratıklar da düşürür: {mobs_tr}."
        if ch_en:
            en += f" Can be found in chests of: {ch_en}."
            tr += f" Şu yapıların sandıklarında bulunabilir: {ch_tr}."
        if not final:
            en += f" Smelt it for {o['en']}."
            tr += f" Eritince {o['tr']} olur."
        add([f"theoria:{raw}"], f"raw.{oid}", en, tr)
    # vanilla altın
    gold = json.loads((DATA / "worldgen.json").read_text(encoding="utf-8"))["gold"]
    home_en = join(M.biome_names("|".join(gold["home"]["biomes"]), "en"), "en")
    home_tr = join(M.biome_names("|".join(gold["home"]["biomes"]), "tr"), "tr")
    add(["minecraft:gold_ore", "minecraft:deepslate_gold_ore"], "ore.gold",
        f"Gold ore: veins deep underground in every Overworld biome (Y {gold['sparse']['min_y']} to {gold['sparse']['max_y']}) and richer veins in {home_en}. Needs an Iron pickaxe or better. "
        "Nether gold ore still drops nuggets.",
        f"Altın cevheri: her Overworld biyomunda yer altı damarları (Y {gold['sparse']['min_y']} ile {gold['sparse']['max_y']}) ve {home_tr} biyomlarında daha zengin damarlar. Kazmak için en az Demir kazma gerekir. "
        "Nether altın cevheri hâlâ külçe parçası (nugget) düşürür.")
    # --- külçeler / mücevher / karbon tozu
    for mid, m in M.materials.items():
        if m["vanilla"] == "1" or not m["ingredient"].startswith("theoria:"):
            continue
        item = m["ingredient"]
        ingot = item.endswith("_ingot")
        alloy = next((a for a in M.alloys if a["result"] == item), None)
        name_en, name_tr = m["en"], m["tr"]
        uses_en, uses_tr = [], []
        if m["armor"] == "1":
            uses_en.append("armor")
            uses_tr.append("zırh")
        if m["tools"] == "1":
            uses_en.append("tools and weapons")
            uses_tr.append("alet ve silah")
        uses_en.append("storage block")
        uses_tr.append("depolama bloğu")
        if alloy:
            ing_en = join([f"{n}× {M.item_name(i, 'en')}" for i, n in _ingredient_counts(alloy)], "en")
            ing_tr = join([f"{n}× {M.item_name(i, 'tr')}" for i, n in _ingredient_counts(alloy)], "tr")
            en = f"{name_en} {'Ingot' if ingot else ''}".strip() + f": an alloy. Craft (shapeless) {ing_en} for {alloy['count']}."
            tr = f"{name_tr} {'Külçesi' if ingot else ''}".strip() + f": bir alaşım. Şekilsiz üretim: {ing_tr} → {alloy['count']} adet."
        else:
            en = f"{name_en} {'Ingot' if ingot else ''}".strip() + f": smelt raw {name_en.lower()} (from {name_en.lower()} ore)."
            tr = f"{name_tr} {'Külçesi' if ingot else ''}".strip() + f": ham {name_tr.lower()}'in ocakta eritilmesiyle elde edilir."
        step = M.gear.get(mid, {}).get("step")
        if step is not None:
            en += f" Gear step {step} of 27 (combat tier {int(step) // 2})."
            tr += f" Gear adımı {step} / 27 (savaş kademesi {int(step) // 2})."
        en += " Used for: " + join(uses_en, "en") + "."
        tr += " Kullanım: " + join(uses_tr, "tr") + "."
        chests = M.chests_with(item)
        if chests:
            en += " Also found in chests of: " + join([M.struct_name(c, "en") for c in chests], "en") + "."
            tr += " Şu yapıların sandıklarında da bulunabilir: " + join([M.struct_name(c, "tr") for c in chests], "tr") + "."
        add([item], f"ingot.{mid}", en, tr)
        add([f"theoria:{mid}_block"], f"block.{mid}", f"Block of {name_en}: nine ingots in a 3×3 grid; shapeless back into nine ingots. A decorative, very hard building block.",
            f"{name_tr} Bloğu: 3×3 dizilimde dokuz külçeden üretilir; tek başına koyunca dokuz külçeye geri döner. Dekoratif, çok sert bir yapı bloğu.")
        g = M.gear.get(mid)
        chance = tiers.anvil_break_chance(int(g["step"]) if g else 4)   # gear adımı yoksa (çinko) taş seviyesi, gear_products.material_step ile aynı
        pct_en, pct_tr = f"{chance * 100:.2f}".rstrip("0").rstrip("."), f"{chance * 100:.2f}".rstrip("0").rstrip(".").replace(".", ",")
        add([f"theoria:{mid}_{k}" for k in ("slab", "stairs", "door", "trapdoor")], f"products.{mid}",
            f"{name_en} building set: slabs (3 blocks → 6) and stairs (6 blocks → 4) are made from {name_en} Blocks; the door (6 ingots → 3) and trapdoor (4 ingots → 1) from ingots. "
            "Doors and trapdoors open by hand. All of them are as hard to break as the block and need the same pickaxe tier.",
            f"{name_tr} yapı seti: yarım blok (3 blok → 6) ve merdiven (6 blok → 4) {name_tr} Bloğundan; kapı (6 külçe → 3) ve tuzak kapısı (4 külçe → 1) külçeden yapılır. "
            "Kapılar ve tuzak kapıları elle açılır. Hepsi bloğun kendisi kadar zor kırılır ve aynı kazma kademesini ister.")
        add([f"theoria:{mid}_anvil"], f"anvil.{mid}",
            f"{name_en} Anvil: 3 {name_en} Blocks and 4 ingots. Works like a vanilla anvil (rename, repair, combine) but never chips; each use only has a {pct_en}% chance to destroy it. "
            "The higher the metal is on the gear ladder, the longer the anvil lasts. Blast resistance equals a vanilla anvil.",
            f"{name_tr} Örs: 3 {name_tr} Bloğu ve 4 külçe. Vanilla örs gibi çalışır (adlandırma, onarım, birleştirme) ama çatlamaz; her kullanımda yalnızca %{pct_tr} ihtimalle yok olur. "
            "Metal gear merdiveninde ne kadar yüksekse örs o kadar uzun dayanır. Patlama direnci vanilla örsle aynıdır.")
    carbon = M.drop_sources("theoria:carbon_dust")
    add(["theoria:carbon_dust"], "carbon_dust",
        "Carbon Dust: dropped by " + join([M.mob_name(e, "en") for e, _ in carbon[:6]], "en") + ". Steel is made from iron and carbon dust; Lonsdaleit from a diamond and 2 carbon dust.",
        "Karbon Tozu: şu yaratıklardan düşer: " + join([M.mob_name(e, "tr") for e, _ in carbon[:6]], "tr") + ". Çelik demir ve karbon tozundan, Lonsdaleit bir elmas ve 2 karbon tozundan yapılır.")
    # --- zırh / alet (Theoria + yeniden ayarlanan vanilla)
    for gid, g in M.gear.items():
        m = M.materials.get(gid)
        if not m:
            continue
        step, tier = int(g["step"]), int(g["tier"])
        prefix = m["item_prefix"]
        ns = "minecraft" if m["vanilla"] == "1" else "theoria"
        items = []
        for piece in PIECES:
            if piece in ("helmet", "chestplate", "leggings", "boots") and m["armor"] != "1":
                continue
            if piece not in ("helmet", "chestplate", "leggings", "boots") and m["tools"] != "1":
                continue
            items.append(f"{ns}:{prefix}_{piece}")
        prev = M.tool_by_step.get(step - 2)
        en = (f"{m['en']} gear: step {step} of 27 on the gear ladder (combat tier {tier}). Chestplate armor {g['chest']}, set toughness {g['tough']}. "
              f"Ingredient: {m['en'].lower()}. Better gear is made from the next materials on the ladder; Theoria's own gear tab lists every step.")
        tr = (f"{m['tr']} teçhizatı: gear merdiveninin {step}. adımı / 27 (savaş kademesi {tier}). Göğüslük zırhı {g['chest']}, takım sertliği {g['tough']}. "
              f"Malzeme: {m['tr'].lower()}. Daha güçlü teçhizat, merdivendeki sonraki malzemelerden yapılır; Theoria teçhizat sekmesi her adımı listeler.")
        add(items, f"gear.{gid}", en, tr)
    # --- Kataliz sistemi ve boss ödülleri
    cdrops = read_csv(DATA / "catalyst_drops.csv")
    cat = [c for c in read_csv(DATA / "balance/catalysts.csv") if c["kind"] != "netherite"]
    add([f"theoria:catalyst/{c['id']}" for c in cat], "catalyst",
        "Catalyst: put the item you want to upgrade in the left slot of a Catalyst Forge (right-click it) and catalysts in the input slots, then Apply. Each item carries 1-4 catalysts (more on higher tiers); the effect and its value are written on the item's tooltip and grow with the item's tier and the catalyst's level (I-V).",
        "Katalizör: yükseltmek istediğin eşyayı Kataliz Ocağı'nın (sağ tık) sol yuvasına, katalizörleri girdi yuvalarına koy ve Uygula'ya bas. Her eşya 1-4 katalizör taşır (yüksek kademede daha çok); etki ve değeri eşyanın ipucunda yazar, eşyanın kademesiyle ve katalizörün seviyesiyle (I-V) büyür.")
    for item, label_en, label_tr, extra_en, extra_tr in (
            ("theoria:catalyst_dust", "Catalyst Dust", "Katalizör Tozu", "dropped by many monsters and found in chests", "birçok canavardan düşer ve sandıklarda bulunur"),
            ("theoria:catalyst_essence", "Catalyst Essence", "Katalizör Özü", "dropped by 20 hostile creatures (zombies, skeletons, blazes, witches, endermen…) and found in dungeon, keep and Haven chests", "20 düşman yaratıktan (zombi, iskelet, blaze, cadı, enderman…) düşer; zindan, kale ve Haven sandıklarında bulunur"),
            ("theoria:catalyst_core", "Catalyst Core", "Katalizör Çekirdeği", "dropped by bosses (Wither, Ender Dragon, Elder Guardian, Warden) and found in keeps", "boss'lardan (Wither, Ender Ejderi, Kadim Gardiyan, Warden) düşer ve kalelerde bulunur")):
        mobs = [r["entity"] for r in cdrops if r["item"] == item]
        en = f"{label_en}: raw material of the Catalyst Forge — {extra_en}. Higher catalyst levels cost more dust, essence and finally cores."
        tr = f"{label_tr}: Kataliz Ocağı'nın ham maddesi — {extra_tr}. Yüksek seviyeli katalizörler daha çok toz, öz ve sonunda çekirdek ister."
        add([item], "material." + item.split(":")[1], en, tr)
    add(["theoria:catalyst_forge"], "catalyst_forge",
        "Catalyst Forge: right-click to open. Left slot: the item to upgrade (weapon, tool, armor, bow). Input slots: catalysts to apply, or — with an empty left slot — dust, essence and cores to forge a catalyst. A Netherite ingot raises the enchantment cap of what is applied.",
        "Kataliz Ocağı: sağ tıkla aç. Sol yuva: yükseltilecek eşya (silah, alet, zırh, yay). Girdi yuvaları: uygulanacak katalizörler ya da — sol yuva boşken — katalizör üretmek için toz, öz ve çekirdek. Netherite külçesi uygulananın büyü tavanını yükseltir.")
    boss = lambda item, lang: join([M.mob_name(e, lang) for e, _ in M.drop_sources(item)], lang)
    add(["theoria:heart_crystal"], "heart_crystal", f"Heart Crystal: dropped by bosses ({boss('theoria:heart_crystal', 'en')}). Use it for a permanent maximum-health increase.",
        f"Kalp Kristali: boss'lardan düşer ({boss('theoria:heart_crystal', 'tr')}). Kullanınca kalıcı azami can artar.")
    add(["theoria:oblivion_orb"], "oblivion_orb", "Orb of Oblivion: rarely dropped by bosses, or craft it (4 Eyes of Ender, 4 diamonds, an End Crystal). Use it to take back every allocated skill point; your level stays.",
        "Unutuş Küresi: boss'lardan nadiren düşer ya da üretilir (4 Ender Gözü, 4 elmas, End Kristali). Kullanınca dağıtılmış tüm beceri puanları geri gelir; seviyen kalır.")
    with open(DATA / "compass.csv", encoding="utf-8", newline="") as f:
        ores = list(csv.DictReader(line for line in f if not line.startswith("#")))
    names = {r["id"]: r for r in read_csv(DATA / "ores.csv")}
    cost = {lang: ", ".join(f"{(r[lang] or names[r['id']][lang])} {r['count']}" for r in ores) for lang in ("en", "tr")}
    add(["theoria:ore_compass"], "ore_compass",
        "Prospector's Compass: right-click for the ore menu. Identify an ore by giving it samples of that ore from your inventory, then select it; while held it points at the nearest one "
        f"in the loaded area around you. Samples needed: {cost['en']}.",
        "Maden Pusulası: sağ tıkla maden menüsü açılır. Bir madeni envanterindeki örneklerini vererek tanımla, sonra seç; elde tutarken çevrendeki yüklü alanda en yakınını gösterir. "
        f"Gereken örnek sayıları: {cost['tr']}.")
    return out


def _ingredient_counts(alloy):
    counts = {}
    for i in alloy["ingredients"].split():
        name, _, n = i.partition("*")
        counts[name] = counts.get(name, 0) + int(n or 1)
    return list(counts.items())


def build():
    M = Model()
    entries = sentences(M)
    items = [dict(items=it, key=key) for it, key, _, _ in entries]
    en = {key: e for _, key, e, _ in entries}
    tr = {key: t for _, key, _, t in entries}
    return items, en, tr


def lang_text(path, generated):
    current = json.loads(path.read_text(encoding="utf-8"))
    merged = {k: v for k, v in current.items() if not k.startswith(PREFIX + "info.")}
    merged.update(generated)
    return json.dumps(dict(sorted(merged.items())), indent=2, ensure_ascii=False) + "\n"


def main(argv):
    items, en, tr = build()
    files = {OUT: json.dumps({"version": 1, "info": items}, indent=2, ensure_ascii=False) + "\n",
             LANG / "en_us.json": lang_text(LANG / "en_us.json", en), LANG / "tr_tr.json": lang_text(LANG / "tr_tr.json", tr)}
    stale = [p for p, c in files.items() if not p.exists() or p.read_text(encoding="utf-8") != c]
    if "--check" in argv:
        for p in stale:
            print(f"BAYAT: {p.relative_to(ROOT)} → python3 -I generator/jei_info.py")
        if not stale:
            print(f"jei_info: {len(items)} bilgi sayfası güncel")
        return 1 if stale else 0
    for p in stale:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(files[p], encoding="utf-8")
    print(f"jei_info: {len(items)} bilgi sayfası ({len(stale)} dosya yazıldı)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
