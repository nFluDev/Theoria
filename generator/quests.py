#!/usr/bin/env python3
"""Görev kitabı üreteci (2026-11-26, kullanıcı: "envanterin sol üstünde kitap, tıklayınca görevler: sıralama, Kataliz Ocağı nasıl yapılır/kullanılır, katalizörler nerede…").

    python3 -I generator/quests.py           # yaz
    python3 -I generator/quests.py --check   # depodakiler üretilecekle aynı mı + kurallar (çıkış 0 = temiz)
    python3 -I generator/quests.py --break   # negatif test: bozuk görev ağacında kurallar kırmızı vermeli

ÇIKTI: mods-src/theoria/src/generated/quests/theoria/quests.json (jar'a gömülü; dev.theoria.quests okur) + lang `quest.theoria.*` (en_us/tr_tr, bu üretecin malı).
İÇERİK VERİDEN: maden merdiveni = data/balance/ores.csv kazı kapıları (cevher → gereken kazma → o kazmanın malzemesi), alaşımlar = data/alloys.csv, açıklamalar =
generator/jei_info.py cümleleri (aynı metin JEI'da ve kitapta), boss'lar = data/mobs.csv `cls=boss`. Yeni cevher/alaşım satırı = kendiliğinden yeni görev.
KURALLAR (--check): her önkoşul var ve döngü yok; her görev kökten ulaşılabilir; ödül eşyası hiçbir görevin istediği eşya değil ve izinli küçük tüketim
listesinden (kullanıcı: "ödül bir sonraki başarımları tetiklemeyecek kadar küçük"); ödül miktarı sınırlı; her görevin iki dilde başlığı + açıklaması var.
"""
import json
import pathlib
import sys

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(HERE.parent / "tools/balance"))
import jei_info as J  # noqa: E402

ROOT = HERE.parent
OUT = ROOT / "mods-src/theoria/src/generated/quests/theoria/quests.json"
LANG = ROOT / "mods-src/theoria/src/main/resources/assets/theoria/lang"
PREFIX = "quest.theoria."

# Ödül: yalnız küçük tüketimlikler; hiçbiri bir görevin istediği eşyaya dönüşmez (meşale/ekmek/pişmiş et/ok/fırınlanmış patates). Miktar tavanı tek yerde.
REWARD_POOL = ("minecraft:torch", "minecraft:bread", "minecraft:cooked_beef", "minecraft:baked_potato", "minecraft:arrow")
REWARD_MAX = 16
CHAPTERS = [("start", "minecraft:oak_log", "Getting Started", "Başlangıç"),
            ("ladder", "minecraft:iron_pickaxe", "The Ore Ladder", "Maden Merdiveni"),
            ("gear", "minecraft:iron_chestplate", "Armor", "Teçhizat"),
            ("explore", "minecraft:compass", "Exploration", "Keşif"),
            ("character", "minecraft:experience_bottle", "Character", "Karakter"),
            ("catalyst", "theoria:catalyst_forge", "Catalysts", "Kataliz"),
            ("bosses", "theoria:heart_crystal", "Bosses & Relics", "Boss'lar ve Relic'ler")]
UI = {  # ekran metinleri (tek yer: iki dil birlikte)
    "ui.title": ("Quests", "Görevler"), "ui.button": ("Quests", "Görevler"),
    "ui.done": ("Completed", "Tamamlandı"), "ui.available": ("Available", "Yapılabilir"), "ui.locked": ("Locked", "Kilitli"),
    "ui.task": ("Task:", "Görev:"), "ui.reward": ("Reward:", "Ödül:"), "ui.requires": ("Requires:", "Önce:"),
    "ui.progress": ("%s / %s", "%s / %s"), "ui.kill": ("Defeat %s", "Yen: %s"), "ui.catalyzed": ("Any item with a catalyst applied", "Katalizör uygulanmış herhangi bir eşya"),
    "ui.any_of": ("any of: %s", "şunlardan biri: %s"), "ui.completed_chat": ("Quest completed: %s", "Görev tamamlandı: %s"),
    "ui.count": ("%s quests completed of %s", "%s / %s görev tamamlandı"), "ui.select": ("Select a quest on the left.", "Soldan bir görev seç."),
    "ui.key": ("Open Quests", "Görevleri aç"),
    "ui.claim": ("Claim reward", "Ödülü al"), "ui.claim_all": ("Claim all (%s)", "Hepsini al (%s)"), "ui.claimed": ("Reward taken", "Ödül alındı"),
    "ui.ready": ("Completed — reward waiting", "Tamamlandı — ödülü bekliyor"), "ui.completed_claim": ("Quest completed: %s — claim the reward in the quest book", "Görev tamamlandı: %s — ödülü görev kitabından al"),
    "ui.unlocks": ("Unlocks:", "Açtıkları:"), "ui.next": ("Next quest", "Sıradaki görev"), "ui.level": ("Reach skill level %s", "%s. beceri seviyesine ulaş"),
    "ui.spent": ("Spend %s skill point", "%s beceri puanı harca"), "ui.visit": ("Find: %s", "Bul: %s"),
    "ui.help": ("Drag or scroll to move · Ctrl+scroll to zoom · arrows to browse", "Sürükle ya da kaydır · Ctrl+kaydır ile yakınlaştır · oklarla gez"),
    "ui.tag.minecraft.beds": ("Any bed", "Herhangi bir yatak"),
    # etiket görevlerinin okunur adı: "ui.tag.<ad_alanı>.<yol>" (yoksa ekran ham etiket kimliğini gösterir; --check her etiket görevi için ister)
    "ui.tag.minecraft.logs": ("Any log", "Herhangi bir kütük"),
}


# boss → (structures.csv id, English place suffix, Turkish place suffix)
BOSS_LAIRS = {"mud_king": ("keep_mud", " in the swamps", " içinde (bataklıklarda)"), "storm_drake": ("keep_storm", " on the mountains", " içinde (dağlarda)"),
              "platinum_colossus": ("keep_ancient", " among ancient ruins", " içinde (kadim harabelerde)"), "fire_dragon": ("dragon_lair", " in the Nether", " içinde (Nether'da)"),
              "void_wyrm": ("void_lair", " on the outer End islands", " içinde (End'in dış adalarında)")}


def item_q(item, count=1):
    return {"type": "item", "items": [item], "count": count}


class Builder:
    def __init__(self):
        self.M = J.Model()
        self.sent = {key.removeprefix(J.PREFIX + "info."): (en, tr) for _, key, en, tr in J.sentences(self.M)}
        self.quests, self.lang_en, self.lang_tr = [], {}, {}
        self.by_item = {}

    def add(self, qid, chapter, icon, task, requires, title, desc, reward):
        self.quests.append(dict(id=qid, chapter=chapter, icon=icon, task=task, requires=[r for r in requires if r], reward=reward))
        self.lang_en[f"{PREFIX}{qid}.title"], self.lang_tr[f"{PREFIX}{qid}.title"] = title
        self.lang_en[f"{PREFIX}{qid}.desc"], self.lang_tr[f"{PREFIX}{qid}.desc"] = desc
        if task["type"] == "item" and len(task["items"]) == 1:
            self.by_item[task["items"][0]] = qid
        return qid

    def text(self, *keys):
        en = " ".join(self.sent[k][0] for k in keys if k in self.sent)
        tr = " ".join(self.sent[k][1] for k in keys if k in self.sent)
        return en, tr


def reward(step):
    """Küçük ve kademeyle yavaş büyür: meşale 8 → 16, yanında yiyecek."""
    torches = min(REWARD_MAX, 8 + step // 3)
    food = "minecraft:bread" if step < 8 else "minecraft:cooked_beef"
    return [{"item": "minecraft:torch", "count": torches}, {"item": food, "count": min(REWARD_MAX, 3 + step // 6)}]


def ingredient_of(M, oid):
    special = {"copper": "minecraft:copper_ingot", "iron": "minecraft:iron_ingot", "gold": "minecraft:gold_ingot", "diamond": "minecraft:diamond"}
    if oid in special:
        return special[oid]
    m = M.materials.get(oid)
    return m["ingredient"] if m else None


def pickaxe_of(M, mid):
    if mid == "wood":
        return "minecraft:wooden_pickaxe"
    if mid == "stone":
        return "minecraft:stone_pickaxe"
    m = M.materials[mid]
    return ("minecraft:" if m["vanilla"] == "1" else "theoria:") + f"{m['item_prefix']}_pickaxe"


def build():
    B = Builder()
    M = B.M
    # ── Başlangıç
    B.add("start_wood", "start", "minecraft:oak_log", {"type": "tag", "tag": "minecraft:logs", "count": 4}, [], ("Punch a Tree", "Ağaç Kes"),
          ("Collect 4 logs. This book (the button at the top-left of your inventory) shows the next step at every stage of Theoria's progression.",
           "4 kütük topla. Bu kitap (envanterin sol üstündeki düğme) Theoria ilerlemesinin her aşamasında sıradaki adımı gösterir."), reward(0))
    B.add("start_table", "start", "minecraft:crafting_table", item_q("minecraft:crafting_table"), ["start_wood"], ("Crafting Table", "Çalışma Masası"),
          ("Craft a crafting table from planks.", "Kalaslardan bir çalışma masası yap."), reward(0))
    B.add("start_wooden_pickaxe", "start", "minecraft:wooden_pickaxe", item_q("minecraft:wooden_pickaxe"), ["start_table"], ("Wooden Pickaxe", "Tahta Kazma"),
          ("A wooden pickaxe mines stone and coal.", "Tahta kazma taş ve kömür kazar."), reward(0))
    B.add("start_coal", "start", "minecraft:coal", item_q("minecraft:coal"), ["start_wooden_pickaxe"], ("Coal", "Kömür"),
          ("Mine coal ore (any pickaxe). Fuel for the furnace and torches.", "Kömür cevheri kaz (her kazma). Fırın yakıtı ve meşale."), reward(0))
    B.add("start_stone_pickaxe", "start", "minecraft:stone_pickaxe", item_q("minecraft:stone_pickaxe"), ["start_wooden_pickaxe"], ("Stone Pickaxe", "Taş Kazma"),
          ("A stone pickaxe mines tin and copper — the first two steps of the ore ladder (chapter 2).",
           "Taş kazma kalay ve bakırı kazar — maden merdiveninin ilk iki basamağı (2. bölüm)."), reward(1))
    B.add("start_furnace", "start", "minecraft:furnace", item_q("minecraft:furnace"), ["start_stone_pickaxe"], ("Furnace", "Fırın"),
          ("Smelt raw ores into ingots. A blast furnace does it twice as fast.", "Ham cevherleri külçeye erit. Yüksek fırın iki kat hızlıdır."), reward(1))
    B.add("start_bed", "start", "minecraft:red_bed", {"type": "tag", "tag": "minecraft:beds", "count": 1}, ["start_table"], ("A Bed", "Yatak"),
          ("3 wool and 3 planks. Sleeping sets your respawn point and skips the night. You can also save places with /sethome and return with /home.",
           "3 yün ve 3 kalas. Uyumak doğma noktanı kaydeder ve geceyi atlatır. /sethome ile yer kaydedip /home ile dönebilirsin."), reward(0))
    B.add("start_chest", "start", "minecraft:chest", item_q("minecraft:chest"), ["start_table"], ("A Chest", "Sandık"),
          ("8 planks. Middle-click inside a chest or your inventory to sort it.", "8 kalas. Bir sandığın ya da envanterin içinde orta tık, eşyaları sıralar."), reward(0))
    # ── Maden merdiveni: kazı kapısı sırasıyla cevher → (kazmanın malzemesi) → kazma
    gate_rows = sorted(M.gates.values(), key=lambda g: int(g["tool_idx"]))
    skip = {"coal", "redstone", "lapis", "obsidian", "ancient_debris"}
    tool_mats = {g["tool"] for g in gate_rows if g["ore"] not in skip and g["tool"] not in ("wood", "stone")}
    ore_q, pick_q = {}, {"stone": "start_stone_pickaxe", "wood": "start_wooden_pickaxe"}
    steps = {mid: int(r["step"]) for mid, r in M.gear.items()}
    pending_picks = []
    for g in gate_rows:
        oid = g["ore"]
        if oid in skip:
            continue
        item = ingredient_of(M, oid)
        name_en, name_tr = (M.mat_name(oid, "en"), M.mat_name(oid, "tr")) if oid in M.materials else (oid.title(), oid)
        gem = not item.endswith("_ingot")
        title = (name_en if gem else f"{name_en} Ingot", name_tr if gem else f"{name_tr} Külçesi")
        if oid in M.ores or oid == "gold":
            desc = B.text(f"ore.{oid}", f"ingot.{oid}")
        else:
            tool = M.mat_name(g["tool"], "en") if g["tool"] in M.materials else g["tool"].title()
            tool_tr = M.mat_name(g["tool"], "tr") if g["tool"] in M.materials else {"stone": "Taş", "wood": "Tahta"}.get(g["tool"], g["tool"])
            gear = B.text(f"gear.{oid}")
            desc = (f"{name_en} ore generates as in vanilla Minecraft. It needs a {tool} pickaxe or better. " + gear[0],
                    f"{name_tr} cevheri vanilla Minecraft'taki gibi çıkar. Kazmak için en az {tool_tr} kazma gerekir. " + gear[1])
        needs = [pick_q.get(g["tool"], f"pick_{g['tool']}")]
        dimension = M.ores.get(oid, {}).get("dimension", "overworld")
        if dimension != "overworld":
            needs.append(f"explore_{dimension}")   # keşif bölümündeki "Nether" / "End" görevi: cevher yalnız orada
        ore_q[oid] = B.add(f"ore_{oid}", "ladder", item, item_q(item), needs, title, desc, reward(steps.get(oid, int(g["tool_idx"]))))
    # karbon tozu (çelik, lonsdaleit) — iskelet/kurt düşürür
    B.add("carbon_dust", "ladder", "theoria:carbon_dust", item_q("theoria:carbon_dust"), ["start_furnace"], ("Carbon Dust", "Karbon Tozu"), B.text("carbon_dust"), reward(4))
    # alaşımlar: girdilerinin görevleri önkoşul
    for a in M.alloys:
        result = a["result"] if ":" in a["result"] else "theoria:" + a["result"]
        if result in B.by_item:
            continue   # lonsdaleit sentezi: aynı eşyanın cevher görevi var
        mid = result.split(":")[1].removesuffix("_ingot")
        ins = []
        for part in a["ingredients"].split():
            name = part.partition("*")[0]
            ins.append(name if ":" in name else "minecraft:" + name)
        reqs = sorted({B.by_item.get(i) for i in ins if B.by_item.get(i)})
        title = (f"{M.mat_name(mid, 'en')} Ingot", f"{M.mat_name(mid, 'tr')} Külçesi")
        B.add(f"alloy_{mid}", "ladder", result, item_q(result), reqs, title, B.text(f"ingot.{mid}"), reward(steps.get(mid, 6)))
    # kazmalar: yalnız bir cevherin kapısı olan malzemeler; önkoşul = o malzemenin külçe görevi
    for mid in sorted(tool_mats, key=lambda t: steps.get(t, 99)):
        pick = pickaxe_of(M, mid)
        mat_item = ingredient_of(M, mid) or M.materials[mid]["ingredient"]
        mines = [M.mat_name(g["ore"], "en") if g["ore"] in M.materials else g["ore"].title() for g in gate_rows if g["tool"] == mid and g["ore"] not in skip]
        mines_tr = [M.mat_name(g["ore"], "tr") if g["ore"] in M.materials else g["ore"] for g in gate_rows if g["tool"] == mid and g["ore"] not in skip]
        gear = B.text(f"gear.{mid}")
        desc = (f"{M.mat_name(mid, 'en')} Pickaxe: it can mine {J.join(mines, 'en')} ore — the next steps of the ladder. " + gear[0],
                f"{M.mat_name(mid, 'tr')} Kazma: {J.join(mines_tr, 'tr')} cevherini kazar — merdivenin sonraki basamakları. " + gear[1])
        pick_q[mid] = B.add(f"pick_{mid}", "ladder", pick, item_q(pick), [B.by_item.get(mat_item)], (f"{M.mat_name(mid, 'en')} Pickaxe", f"{M.mat_name(mid, 'tr')} Kazma"),
                            desc, reward(steps.get(mid, 6)))
    # ── Kataliz
    B.add("cat_dust", "catalyst", "theoria:catalyst_dust", item_q("theoria:catalyst_dust"), ["start_furnace"], ("Catalyst Dust", "Katalizör Tozu"),
          B.text("material.catalyst_dust"), reward(3))
    B.add("cat_forge", "catalyst", "theoria:catalyst_forge", item_q("theoria:catalyst_forge"), ["start_furnace"], ("Catalyst Forge", "Kataliz Ocağı"), B.text("catalyst_forge"), reward(4))
    cats = [f"theoria:catalyst/{c['id']}" for c in J.read_csv(J.DATA / "balance/catalysts.csv") if c["kind"] != "netherite"]
    B.add("cat_make", "catalyst", cats[0], {"type": "item", "items": cats, "count": 1}, ["cat_forge", "cat_dust"], ("Forge a Catalyst", "Katalizör Üret"), B.text("catalyst"), reward(5))
    B.add("cat_apply", "catalyst", "minecraft:iron_sword", {"type": "catalyzed"}, ["cat_make"], ("Apply a Catalyst", "Katalizör Uygula"),
          ("Put a weapon, tool, armor piece or bow in the Catalyst Forge's left slot and a catalyst in an input slot, then press Apply. The effect is written on the item.",
           "Kataliz Ocağı'nın sol yuvasına bir silah, alet, zırh ya da yay, girdi yuvasına bir katalizör koy ve Uygula'ya bas. Etki eşyanın üzerinde yazar."), reward(6))
    B.add("cat_essence", "catalyst", "theoria:catalyst_essence", item_q("theoria:catalyst_essence"), ["cat_dust"], ("Catalyst Essence", "Katalizör Özü"),
          B.text("material.catalyst_essence"), reward(8))
    B.add("cat_core", "catalyst", "theoria:catalyst_core", item_q("theoria:catalyst_core"), ["cat_essence"], ("Catalyst Core", "Katalizör Çekirdeği"),
          B.text("material.catalyst_core"), reward(14))
    # ── Boss'lar ve relic'ler (tür kademesine göre sıralı; önkoşul: o kademeye uygun zırh adımının cevher/alaşım görevi yok → yalnız sıralı zincir)
    bosses = sorted((m for m in M.mobs.values() if m["cls"] == "boss"), key=lambda m: int(m["tier"]))
    prev = None
    for m in bosses:
        lair = BOSS_LAIRS[m["id"]]
        row = next(r for r in J.read_csv(J.DATA / "structures.csv") if r["id"] == lair[0])
        tier = int(m["tier"])
        step = min(2 * tier, 27)
        desc = (f"{m['en']}: a tier {tier} boss. It waits in the {row['en']}{lair[1]} (/locate structure theoria:{lair[0]}). Gear around step {step} of the ladder is recommended. Bosses drop Heart Crystals, relics and catalyst cores.",
                f"{m['tr']}: kademe {tier} boss'u. {row['tr']}{lair[2]} bekler (/locate structure theoria:{lair[0]}). Merdivenin yaklaşık {step}. adımındaki teçhizat önerilir. Boss'lar Kalp Kristali, relic ve katalizör çekirdeği düşürür.")
        prev = B.add(f"boss_{m['id']}", "bosses", f"theoria:{m['id']}_spawn_egg", {"type": "kill", "entity": f"theoria:{m['id']}", "count": 1}, [prev or "start_furnace"],
                     (f"Defeat the {m['en']}", f"{m['tr']} Yen"), desc, reward(2 * tier))
    B.add("heart_crystal", "bosses", "theoria:heart_crystal", item_q("theoria:heart_crystal"), [f"boss_{bosses[0]['id']}"], ("Heart Crystal", "Kalp Kristali"), B.text("heart_crystal"), reward(6))
    relics = sorted({line.split(",")[0] for line in (J.DATA / "relics.csv").read_text(encoding="utf-8").splitlines()[1:] if line and not line.startswith("#")} - {"id"})
    B.add("relic_any", "bosses", f"theoria:relic/{relics[0]}", {"type": "item", "items": [f"theoria:relic/{r}" for r in relics], "count": 1}, [f"boss_{bosses[0]['id']}"],
          ("A Relic", "Bir Relic"), ("Bosses, keeps and dungeons can drop relics: wearable trinkets for the Curios slots (press J or the inventory button).",
                                     "Boss'lar, kaleler ve zindanlar relic düşürebilir: Curios yuvalarına takılan tılsımlar (J tuşu ya da envanter düğmesi)."), reward(8))
    B.add("oblivion_orb", "bosses", "theoria:oblivion_orb", item_q("theoria:oblivion_orb"), ["heart_crystal"], ("Orb of Oblivion", "Unutuş Küresi"), B.text("oblivion_orb"), reward(10))
    gear_chapter(B, M)
    explore_chapter(B)
    character_chapter(B)
    order_by_flow(B, steps)
    layout(B)
    for key, (en, tr) in UI.items():
        B.lang_en[PREFIX + key], B.lang_tr[PREFIX + key] = en, tr
    for cid, _, en, tr in CHAPTERS:
        B.lang_en[f"{PREFIX}chapter.{cid}"], B.lang_tr[f"{PREFIX}chapter.{cid}"] = en, tr
    return B


def gear_chapter(B, M):
    """Her zırh adımı için göğüslük görevi; önkoşul = o malzemenin külçe görevi (bir adımı atlamak zinciri kilitlemez)."""
    for gid, g in M.gear.items():
        m = M.materials.get(gid)
        if not m or m["armor"] != "1":
            continue
        ns = "minecraft" if m["vanilla"] == "1" else "theoria"
        item = f"{ns}:{m['item_prefix']}_chestplate"
        ingredient = ingredient_of(M, gid) or m["ingredient"]
        need = B.by_item.get(ingredient) or "start_table"
        B.add(f"gear_{gid}", "gear", item, item_q(item), [need], (f"{m['en']} Chestplate", f"{m['tr']} Göğüslük"), B.text(f"gear.{gid}"), reward(int(g["step"])))


def explore_chapter(B):
    structures = J.read_csv(J.DATA / "structures.csv")
    biomes = {r["id"]: r for r in J.read_csv(J.DATA / "biomes.csv")}

    def visit(qid, where, targets, icon, requires, title, desc, step):
        B.add(qid, "explore", icon, {"type": "visit", "where": where, "items": targets, "count": 1}, requires, title, desc, reward(step))

    def kinds(kind):
        return [f"theoria:{r['id']}" for r in structures if r["kind"] == kind]

    visit("explore_haven", "structure", kinds("haven"), "minecraft:oak_door", ["start_stone_pickaxe"], ("A Haven", "Bir Sığınak"),
          ("Havens are safe houses: nothing spawns inside, and their chests hold food and materials. Walk into one.",
           "Sığınaklar güvenli evlerdir: içlerinde canavar doğmaz, sandıklarında yiyecek ve malzeme vardır. Birinin içine gir."), 2)
    visit("explore_ruin", "structure", kinds("ruin"), "minecraft:mossy_cobblestone", ["explore_haven"], ("Old Ruins", "Eski Harabe"),
          ("Ruins are scattered across the surface and hide modest loot.", "Harabeler yeryüzüne dağılmıştır, mütevazı ganimet saklar."), 4)
    visit("explore_dungeon", "structure", kinds("dungeon"), "minecraft:iron_bars", ["explore_ruin"], ("The Dungeon", "Zindan"),
          ("Dungeons hold stronger enemies, better loot and sometimes a relic. Go prepared.", "Zindanlarda güçlü düşmanlar, iyi ganimet ve bazen bir relic vardır. Hazırlıklı git."), 8)
    visit("explore_keep", "structure", kinds("keep"), "minecraft:chiseled_stone_bricks", ["explore_dungeon"], ("A Keep", "Kale"),
          ("Keeps are the richest structures and the most dangerous. Their chests often hold relics.", "Kaleler en zengin ve en tehlikeli yapılardır. Sandıklarında sık sık relic bulunur."), 14)
    B.add("ore_compass", "explore", "theoria:ore_compass", item_q("theoria:ore_compass"), ["alloy_bronze"], ("Prospector's Compass", "Maden Pusulası"),
          ("Amethyst, bronze, redstone blocks and a compass. Right-click it to identify ores with samples (e.g. 8 raw iron), then hold it: it guides you to the nearest selected ore.",
           "Ametist, bronz, kızıltaş bloğu ve pusula. Sağ tıkla açıp örnek vererek maden tanımla (ör. 8 ham demir), sonra elde tut: seçili madenin en yakınına götürür."), reward(6))
    prev = "start_stone_pickaxe"
    for bid, icon, step, en_hint, tr_hint in (
            ("shadow_forest", "minecraft:dark_oak_sapling", 4, "A dark forest; silver is found under it.", "Karanlık bir orman; altında gümüş bulunur."),
            ("ash_desert", "minecraft:soul_sand", 8, "A burnt desert with nickel and chromium veins.", "Yanık bir çöl; nikel ve krom damarları taşır."),
            ("crystal_caves", "minecraft:amethyst_cluster", 12, "A deep cave biome rich in rare ores.", "Nadir cevherlerce zengin derin bir mağara biyomu."),
            ("meteor_crater", "minecraft:crying_obsidian", 18, "A field scarred by a fallen star.", "Düşen bir yıldızın yaraladığı bir alan."),
            ("mithril_rift", "minecraft:prismarine_shard", 22, "A deep rift underground, rich in vanadium.", "Yer altının derin bir yarığı; vanadyum bakımından zengin."),
            ("platinum_depths", "minecraft:sculk", 26, "The deepest layers of the Overworld.", "Overworld'ün en derin katmanları.")):
        b = biomes[bid]
        prev = f"explore_{bid}"
        visit(prev, "biome", [f"theoria:{bid}"], icon, ["start_stone_pickaxe" if step == 4 else last], (b["en"], b["tr"]), (en_hint, tr_hint), step)
        last = prev
    visit("explore_nether", "dimension", ["minecraft:the_nether"], "minecraft:netherrack", ["ore_diamond"], ("The Nether", "Nether"),
          ("Build a Nether portal (obsidian frame, flint and steel). Titanium, adamantite, lonsdaleit, iridium and mithril are found only in the Nether. Ash Citadels and the Fire Dragon Lair stand here: go armored.",
           "Nether portalı kur (obsidyen çerçeve, çakmak). Titanyum, adamantit, lonsdaleit, iridyum ve mitril yalnız Nether'de bulunur. Kül Hisarları ve Ateş Ejderi Yuvası burada: zırhlı git."), 18)
    visit("explore_end", "dimension", ["minecraft:the_end"], "minecraft:end_stone", ["explore_nether"], ("The End", "End"),
          ("Find a stronghold with Eyes of Ender and step through the portal. Osmium, orichalcum and platinum are found only in the End, just under the surface of the islands. The outer islands hold Void Sanctums and the Void Wyrm.",
           "Ender Gözü ile kaleyi bul ve portaldan geç. Osmiyum, orikalkum ve platin yalnız End'de, adaların yüzeyinin hemen altında bulunur. Dış adalarda Boşluk Mabetleri ve Boşluk Ejderi vardır."), 22)


def character_chapter(B):
    def add(qid, icon, task, requires, title, desc, step):
        B.add(qid, "character", icon, task, requires, title, desc, reward(step))

    add("char_level_5", "minecraft:experience_bottle", {"type": "level", "count": 5}, ["start_wood"], ("First Levels", "İlk Seviyeler"),
        ("Theoria has its own skill level, fed by all the experience you ever collect (spending XP does not lower it). Press K to see it.",
         "Theoria'nın ömür boyu topladığın deneyimle yükselen kendi beceri seviyesi vardır (XP harcamak düşürmez). K ile bak."), 2)
    add("char_spend", "minecraft:enchanted_book", {"type": "spent", "count": 1}, ["char_level_5"], ("Spend a Point", "Puan Harca"),
        ("Press K, add a point to any stat and press Apply.", "K'ye bas, bir özelliğe puan ekle ve Uygula'ya bas."), 3)
    prev = "char_level_5"
    for level, icon, title in ((10, "minecraft:book", ("Level 10", "Seviye 10")), (25, "minecraft:bookshelf", ("Level 25", "Seviye 25")),
                               (50, "minecraft:enchanting_table", ("Level 50", "Seviye 50")), (100, "minecraft:nether_star", ("Level 100", "Seviye 100"))):
        add(f"char_level_{level}", icon, {"type": "level", "count": level}, [prev], title,
            (f"Reach skill level {level}.", f"{level}. beceri seviyesine ulaş."), min(26, level // 2))
        prev = f"char_level_{level}"


GRID = {"gear": 7, "explore": 0}   # sütun sayılı ızgara düzeni (zırh adımları yılan gibi dizilir); diğerleri önkoşul ağacı


def layout(B):
    """Harita koordinatları (x sütun, y satır). Ağaç: x = bölüm içi önkoşul derinliği, ana zincir düz sırada, dallar alta. Izgara: sırayla satır satır."""
    for cid, *_ in CHAPTERS:
        quests = [q for q in B.quests if q["chapter"] == cid]
        ids = {q["id"] for q in quests}
        if GRID.get(cid):
            for i, q in enumerate(quests):
                row, col = divmod(i, GRID[cid])
                q["x"], q["y"] = (col if row % 2 == 0 else GRID[cid] - 1 - col), row
            continue
        depth = {}

        def deep(q):
            if q["id"] not in depth:
                inner = [r for r in q["requires"] if r in ids]
                depth[q["id"]] = 1 + max(deep(by[r]) for r in inner) if inner else 0
            return depth[q["id"]]

        by = {q["id"]: q for q in quests}
        kids, roots = {}, []
        for q in quests:
            deep(q)
        for q in quests:
            inner = [r for r in q["requires"] if r in ids]
            if inner:
                kids.setdefault(max(inner, key=lambda r: depth[r]), []).append(q["id"])
            else:
                roots.append(q["id"])

        def height(n):
            return 1 + max((height(k) for k in kids.get(n, [])), default=0)

        row = [0]

        def place(n):
            by[n]["x"] = depth[n]
            children = sorted(kids.get(n, []), key=lambda k: -height(k))   # en uzun kol aynı satırda devam eder
            if not children:
                by[n]["y"] = row[0]
                row[0] += 1
                return
            for k in children:
                place(k)
            by[n]["y"] = by[children[0]]["y"]

        for r in sorted(roots, key=lambda r: -height(r)):
            place(r)


def order_by_flow(B, steps):
    """Bölüm içinde ekran sırası: önkoşullar önce (topolojik), eşitlikte gear adımı küçük olan (kalay → bakır kazma → kurşun …)."""
    def key(q):
        mid = q["id"].split("_", 1)[1] if "_" in q["id"] else q["id"]
        return (steps.get(mid, 4) + (0.5 if q["id"].startswith("pick_") else 0.0), q["id"])
    out = []
    for cid, *_ in CHAPTERS:
        todo = [q for q in B.quests if q["chapter"] == cid]
        done = {q["id"] for q in B.quests if q["chapter"] != cid}
        while todo:
            ready = sorted((q for q in todo if all(r in done for r in q["requires"])), key=key)
            q = ready[0] if ready else todo[0]
            out.append(q)
            done.add(q["id"])
            todo.remove(q)
    B.quests[:] = out


def validate(quests, en, tr):
    errs = []
    ids = {q["id"] for q in quests}
    if len(ids) != len(quests):
        errs.append("yinelenen görev kimliği")
    task_items = set()
    for q in quests:
        t = q["task"]
        if t["type"] == "item":
            task_items.update(t["items"])
        if t["type"] == "visit" and (t.get("where") not in ("biome", "structure", "dimension") or not t.get("items")):
            errs.append(f"{q['id']}: ziyaret görevinde yer/hedef yok")
        if t["type"] == "tag" and not en.get(f"{PREFIX}ui.tag.{t['tag'].replace(':', '.')}"):
            errs.append(f"{q['id']}: etiket görevinin okunur adı yok (UI 'ui.tag.…'): {t['tag']}")
        for r in q["requires"]:
            if r not in ids:
                errs.append(f"{q['id']}: önkoşul yok: {r}")
        for rw in q["reward"]:
            if rw["item"] not in REWARD_POOL:
                errs.append(f"{q['id']}: ödül {rw['item']} izinli küçük tüketim listesinde değil")
            if rw["count"] > REWARD_MAX:
                errs.append(f"{q['id']}: ödül {rw['count']} > {REWARD_MAX}")
        for k in ("title", "desc"):
            key = f"{PREFIX}{q['id']}.{k}"
            if not en.get(key) or not tr.get(key):
                errs.append(f"{q['id']}: {k} iki dilde yok")
    for q in quests:
        for rw in q["reward"]:
            if rw["item"] in task_items:
                errs.append(f"{q['id']}: ödül {rw['item']} bir görevin istediği eşya (ödül sonraki görevi tetiklememeli)")
    # döngü yok + kökten ulaşılabilir
    req = {q["id"]: q["requires"] for q in quests}
    state = {}

    def visit(n, path):
        if state.get(n) == 2:
            return
        if state.get(n) == 1:
            errs.append("önkoşul döngüsü: " + " → ".join(path + [n]))
            return
        state[n] = 1
        for r in req.get(n, []):
            visit(r, path + [n])
        state[n] = 2

    for n in req:
        visit(n, [])
    cells = {}
    for q in quests:
        cell = (q["chapter"], q.get("x"), q.get("y"))
        if q.get("x") is None or q.get("y") is None:
            errs.append(f"{q['id']}: harita koordinatı yok")
        elif cell in cells:
            errs.append(f"{q['id']}: haritada {cells[cell]} ile aynı hücrede")
        cells[cell] = q["id"]
    roots = [n for n, r in req.items() if not r]
    if not roots:
        errs.append("kök görev yok")
    return errs


def outputs():
    B = build()
    chapters = [dict(id=c, icon=i) for c, i, _, _ in CHAPTERS]
    data = json.dumps({"version": 1, "chapters": chapters, "quests": B.quests}, indent=2, ensure_ascii=False) + "\n"
    return B, {OUT: data, LANG / "en_us.json": lang_text(LANG / "en_us.json", B.lang_en), LANG / "tr_tr.json": lang_text(LANG / "tr_tr.json", B.lang_tr)}


def lang_text(path, generated):
    current = json.loads(path.read_text(encoding="utf-8"))
    merged = {k: v for k, v in current.items() if not k.startswith(PREFIX)}
    merged.update(generated)
    return json.dumps(dict(sorted(merged.items())), indent=2, ensure_ascii=False) + "\n"


def main(argv):
    B, files = outputs()
    if "--break" in argv:
        bad = json.loads(json.dumps(B.quests))
        bad[1]["requires"] = ["nope"]
        bad[2]["reward"] = [{"item": "theoria:tin_ingot", "count": 64}]
        bad[0]["requires"] = [bad[3]["id"]]
        bad[4]["x"], bad[4]["y"], bad[4]["chapter"] = bad[5]["x"], bad[5]["y"], bad[5]["chapter"]
        errs = validate(bad, B.lang_en, B.lang_tr)
        ok = len(errs) >= 3
        print("negatif test: " + ("kırmızı verdi (doğru)" if ok else "YEŞİL KALDI (denetleyici kör)") + f" — {len(errs)} hata")
        return 0 if ok else 1
    errs = validate(B.quests, B.lang_en, B.lang_tr)
    for e in errs:
        print(" ✗ " + e)
    stale = [p for p, c in files.items() if not p.exists() or p.read_text(encoding="utf-8") != c]
    if "--check" in argv:
        for p in stale:
            print(f"BAYAT: {p.relative_to(ROOT)} → python3 -I generator/quests.py")
        if not stale and not errs:
            print(f"quests: {len(B.quests)} görev, {len(CHAPTERS)} bölüm — güncel, kurallar yeşil")
        return 1 if stale or errs else 0
    if errs:
        return 1
    for p in stale:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(files[p], encoding="utf-8")
    print(f"quests: {len(B.quests)} görev ({len(stale)} dosya yazıldı)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
