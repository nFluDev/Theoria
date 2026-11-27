package dev.theoria.devtest;

import dev.theoria.quests.QuestData;
import dev.theoria.quests.QuestLogic;
import dev.theoria.quests.QuestModule;
import dev.theoria.quests.QuestProgress;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 2026-11-26: the quest book driven through the real server logic with a mock player (the screen is a client scenario). */
final class QuestTests {
    private QuestTests() {}

    static void register(BiConsumer<String, Consumer<GameTestHelper>> add) {
        add.accept("quests_checks", QuestTests::checks);
        add.accept("quests_flow", QuestTests::flow);
        add.accept("quests_ladder", QuestTests::ladder);
        add.accept("quests_claim", QuestTests::claim);
        add.accept("quests_tasks", QuestTests::tasks);
    }

    private static void checks(GameTestHelper h) {
        ServerPlayer player = FakePlayers.survival(h, "dev-quests-checks");
        List<String> out = new java.util.ArrayList<>();
        int passed = DevGameTests.runCommand(h.getLevel().getServer(), player, "theoria test quests", out);
        FakePlayers.remove(player);
        Dev.Report r = new Dev.Report("quests_checks");
        out.forEach(line -> r.line("out> %s", line));
        r.write();
        h.assertTrue(passed >= 1, "/theoria test quests should pass, got " + passed + " " + out);
        h.succeed();
    }

    /** Order, reward and "the reward never completes the next quest": 4 logs complete exactly the first quest; a table without logs does nothing. */
    private static void flow(GameTestHelper h) {
        Dev.Report r = new Dev.Report("quests_flow");
        ServerPlayer p = FakePlayers.survival(h, "dev-quests-flow");
        try {
            p.getInventory().clearContent();
            h.assertTrue(QuestLogic.evaluate(p).isEmpty(), "an empty inventory completes nothing");
            p.getInventory().add(new ItemStack(Items.CRAFTING_TABLE));
            h.assertTrue(QuestLogic.evaluate(p).isEmpty(), "start_table is locked until start_wood is done");
            p.getInventory().add(new ItemStack(Items.OAK_LOG, 4));
            List<QuestData.Quest> done = QuestLogic.evaluate(p);
            List<String> ids = done.stream().map(QuestData.Quest::id).toList();
            r.line("4 logs + a table → completed %s", ids);
            h.assertTrue(ids.equals(List.of("start_wood", "start_table")), "the chain completes in order in one pass: " + ids);
            QuestProgress pr = QuestModule.of(p);
            h.assertTrue(pr.isDone("start_wood") && pr.isDone("start_table") && !pr.isDone("start_wooden_pickaxe"), "progress saved in the attachment");
            h.assertTrue(count(p, Items.TORCH) == 0, "completing a quest gives nothing by itself: the reward waits to be claimed");
            h.assertTrue(pr.isClaimable("start_wood") && pr.isClaimable("start_table"), "both rewards are waiting");
            // kill counting: only entity types a KILL quest asks for are counted
            QuestLogic.onKill(p, "minecraft:zombie");
            QuestLogic.onKill(p, "theoria:mud_king");
            h.assertTrue(QuestModule.of(p).kills("minecraft:zombie") == 0 && QuestModule.of(p).kills("theoria:mud_king") == 1, "kills counted for quest targets only");
            // a boss that dies to something with no attacker (fire tick, lava, fall) after the player hit it still counts
            var drake = (net.minecraft.world.entity.LivingEntity) BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse("theoria:storm_drake")).create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            drake.setPos(h.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 1.5)));
            h.getLevel().addFreshEntity(drake);
            drake.hurtServer(h.getLevel(), h.getLevel().damageSources().playerAttack(p), 1.0F);
            drake.damageCooldownTime = 0;
            drake.hurtServer(h.getLevel(), h.getLevel().damageSources().onFire(), 100000.0F);
            r.line("storm drake finished by fire: dead=%s, kills=%d", drake.isDeadOrDying(), QuestModule.of(p).kills("theoria:storm_drake"));
            h.assertTrue(drake.isDeadOrDying() && QuestModule.of(p).kills("theoria:storm_drake") == 1, "a boss finished by fire counts for the player who hit it");
            drake.discard();
            r.write();
            h.succeed();
        } finally {
            FakePlayers.remove(p);
        }
    }

    private static int count(ServerPlayer p, net.minecraft.world.item.Item item) {
        return p.getInventory().countItem(item);
    }

    private static int torches(String quest) {
        return QuestData.table().byId().get(quest).reward().stream().filter(rw -> rw.item().equals("minecraft:torch")).mapToInt(QuestData.Reward::count).sum();
    }

    /** Claiming pays each completed quest exactly once, one or all; an old save (rewards given on completion) has nothing left to claim. */
    private static void claim(GameTestHelper h) {
        Dev.Report r = new Dev.Report("quests_claim");
        ServerPlayer p = FakePlayers.survival(h, "dev-quests-claim");
        try {
            p.getInventory().clearContent();
            h.assertTrue(QuestLogic.claim(p, "start_wood") == 0, "an uncompleted quest pays nothing");
            p.getInventory().add(new ItemStack(Items.OAK_LOG, 4));
            p.getInventory().add(new ItemStack(Items.CRAFTING_TABLE));
            p.getInventory().add(new ItemStack(Items.CHEST));
            QuestLogic.evaluate(p);
            h.assertTrue(QuestLogic.claim(p, "start_wood") == 1 && count(p, Items.TORCH) == torches("start_wood"), "claiming one pays that one: " + count(p, Items.TORCH));
            h.assertTrue(QuestLogic.claim(p, "start_wood") == 0 && count(p, Items.TORCH) == torches("start_wood"), "a second claim pays nothing");
            h.assertTrue(QuestLogic.claim(p, "no_such_quest") == 0, "an unknown id pays nothing");
            int paid = QuestLogic.claim(p, "");
            int expected = torches("start_wood") + torches("start_table") + torches("start_chest");
            r.line("claim all paid %d more; torches %d (expected %d)", paid, count(p, Items.TORCH), expected);
            h.assertTrue(paid == 2 && count(p, Items.TORCH) == expected && QuestLogic.claim(p, "") == 0, "claim all pays the rest once");
            var codec = QuestProgress.CODEC.codec();
            var old = new com.google.gson.JsonObject();
            var done = new com.google.gson.JsonArray();
            done.add("start_wood");
            old.add("done", done);
            old.add("kills", new com.google.gson.JsonObject());
            QuestProgress loaded = codec.parse(com.mojang.serialization.JsonOps.INSTANCE, old).getOrThrow();
            h.assertTrue(loaded.isDone("start_wood") && !loaded.isClaimable("start_wood"), "a quest completed before claiming existed was already paid");
            QuestProgress now = QuestModule.of(p);
            h.assertTrue(codec.parse(com.mojang.serialization.JsonOps.INSTANCE, codec.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, now).getOrThrow()).getOrThrow().equals(now), "save/load round trip");
            r.write();
            h.succeed();
        } finally {
            FakePlayers.remove(p);
        }
    }

    /** The task types that are not about items: skill level (through the stats command) and places (the biome / dimension the player stands in). */
    private static void tasks(GameTestHelper h) {
        Dev.Report r = new Dev.Report("quests_tasks");
        ServerPlayer p = FakePlayers.survival(h, "dev-quests-tasks");
        try {
            p.getInventory().clearContent();
            p.getInventory().add(new ItemStack(Items.OAK_LOG, 4));
            QuestLogic.evaluate(p);
            h.assertTrue(!QuestModule.of(p).isDone("char_level_5"), "level 1 does not reach level 5");
            java.util.List<String> out = new java.util.ArrayList<>();
            DevGameTests.runCommand(h.getLevel().getServer(), h.getLevel().getServer().getPlayerList().getPlayer(p.getUUID()), "theoria stats level 12", out);
            if (dev.theoria.stats.StatsModule.of(p).level() < 12) p.setData(dev.theoria.stats.StatsModule.STATS, dev.theoria.stats.PlayerStats.of(10_000_000L, java.util.Map.of()));
            QuestLogic.evaluate(p);
            h.assertTrue(QuestModule.of(p).isDone("char_level_5") && QuestModule.of(p).isDone("char_level_10"), "level quests follow the skill level");
            String here = h.getLevel().getBiome(p.blockPosition()).unwrapKey().orElseThrow().identifier().toString();
            String dimension = h.getLevel().dimension().identifier().toString();
            r.line("standing in biome %s, dimension %s", here, dimension);
            h.assertTrue(visit(p, "biome", here) == 1 && visit(p, "biome", "minecraft:mushroom_fields") == (here.equals("minecraft:mushroom_fields") ? 1 : 0), "biome visit");
            h.assertTrue(visit(p, "dimension", dimension) == 1 && visit(p, "dimension", "minecraft:the_end") == 0, "dimension visit");
            h.assertTrue(visit(p, "structure", "theoria:keep_mud") == 0, "not inside a keep");
            r.write();
            h.succeed();
        } finally {
            FakePlayers.remove(p);
        }
    }

    private static int visit(ServerPlayer p, String where, String target) {
        var task = new QuestData.Task(QuestData.TaskType.VISIT, List.of(target), null, null, where, 1);
        var quest = new QuestData.Quest("probe", "explore", "minecraft:compass", task, List.of(), List.of(), 0, 0);
        return QuestLogic.progress(p, quest, QuestProgress.NONE, QuestLogic.Snapshot.of(p))[0];
    }

    /** Every ITEM quest of the book can be completed by holding its items: the whole tree is reachable and nothing needs an unobtainable item. */
    private static void ladder(GameTestHelper h) {
        Dev.Report r = new Dev.Report("quests_ladder");
        ServerPlayer p = FakePlayers.survival(h, "dev-quests-ladder");
        try {
            int items = 0, kills = 0, done = 0;
            for (QuestData.Quest q : QuestData.table().quests()) {
                if (q.task().type() == QuestData.TaskType.ITEM) items++;
                if (q.task().type() == QuestData.TaskType.KILL) kills++;
            }
            // hold one of every task item at once (stacks of the needed count), then evaluate to a fixpoint
            p.getInventory().clearContent();
            java.util.List<ItemStack> all = new java.util.ArrayList<>();
            for (QuestData.Quest q : QuestData.table().quests()) {
                if (q.task().type() == QuestData.TaskType.ITEM) all.add(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(q.task().items().getFirst())), q.task().count()));
                if (q.task().type() == QuestData.TaskType.TAG) { // one item of whichever tag the task names
                    var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, Identifier.parse(q.task().tag()));
                    all.add(new ItemStack(BuiltInRegistries.ITEM.get(tag).orElseThrow().get(0).value(), q.task().count()));
                }
            }
            for (QuestData.Quest q : QuestData.table().quests()) if (q.task().type() == QuestData.TaskType.KILL) for (int i = 0; i < q.task().count(); i++) QuestLogic.onKill(p, q.task().entity());
            // the inventory has 36 slots: feed it in batches, evaluating after each (completed quests stay completed)
            for (int i = 0; i < all.size(); i += 30) {
                p.getInventory().clearContent();
                for (ItemStack s : all.subList(i, Math.min(all.size(), i + 30))) p.getInventory().add(s.copy());
                done += QuestLogic.evaluate(p).size();
            }
            // a second sweep: quests whose prerequisites were in a later batch
            for (int pass = 0; pass < 6; pass++) {
                for (int i = 0; i < all.size(); i += 30) {
                    p.getInventory().clearContent();
                    for (ItemStack s : all.subList(i, Math.min(all.size(), i + 30))) p.getInventory().add(s.copy());
                    done += QuestLogic.evaluate(p).size();
                }
            }
            long open = QuestData.table().quests().stream().filter(q -> !QuestModule.of(p).isDone(q.id()) && !needsMoreThanItems(q)).count();
            r.line("%d quests (%d item, %d kill): %d completed by holding the items, %d still open (place / level / catalyst tasks excluded)", QuestData.table().quests().size(), items, kills, done, open);
            r.write();
            h.assertTrue(open == 0, open + " quests could not be completed with their own items — the tree has an unreachable quest");
            h.succeed();
        } finally {
            FakePlayers.remove(p);
        }
    }

    /** Tasks (or prerequisites of tasks) that holding items cannot satisfy. */
    private static boolean needsMoreThanItems(QuestData.Quest q) {
        var type = q.task().type();
        if (type == QuestData.TaskType.CATALYZED || type == QuestData.TaskType.LEVEL || type == QuestData.TaskType.SPENT || type == QuestData.TaskType.VISIT) return true;
        return q.requires().stream().anyMatch(id -> needsMoreThanItems(QuestData.table().byId().get(id)));
    }
}
