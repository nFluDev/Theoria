package dev.theoria.devtest;

import dev.theoria.compass.CompassData;
import dev.theoria.compass.CompassLogic;
import dev.theoria.compass.CompassModule;
import dev.theoria.compass.CompassOres;
import dev.theoria.compass.CompassScanner;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 2026-11-27: the Prospector's Compass through the real server logic: table and recipe, identifying with samples, scanning, pointing. */
final class CompassTests {
    private CompassTests() {}

    static void register(BiConsumer<String, Consumer<GameTestHelper>> add) {
        add.accept("compass_checks", CompassTests::checks);
        add.accept("compass_identify", CompassTests::identify);
        add.accept("compass_points", CompassTests::points);
    }

    private static void checks(GameTestHelper h) {
        ServerPlayer player = FakePlayers.survival(h, "dev-compass-checks");
        List<String> out = new java.util.ArrayList<>();
        int passed = DevGameTests.runCommand(h.getLevel().getServer(), player, "theoria test compass", out);
        FakePlayers.remove(player);
        h.assertTrue(passed >= 1, "/theoria test compass should pass, got " + passed + " " + out);
        var recipe = ResourceKey.create(Registries.RECIPE, dev.theoria.Theoria.id("ore_compass"));
        h.assertTrue(h.getLevel().recipeAccess().byKey(recipe).isPresent(), "the compass recipe is loaded");
        h.succeed();
    }

    private static void identify(GameTestHelper h) {
        ServerPlayer p = FakePlayers.survival(h, "dev-compass-identify");
        try {
            p.getInventory().clearContent();
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(CompassModule.COMPASS.get()));
            ItemStack compass = p.getItemInHand(InteractionHand.MAIN_HAND);
            CompassData.Ore iron = CompassData.byId("iron");
            p.getInventory().add(new ItemStack(Items.RAW_IRON, iron.count() - 1));
            h.assertTrue(CompassLogic.choose(p, InteractionHand.MAIN_HAND, "iron") == CompassLogic.Result.MISSING_SAMPLES, "one sample short is refused");
            h.assertTrue(CompassLogic.samples(p, Items.RAW_IRON) == iron.count() - 1 && CompassLogic.of(compass).known().isEmpty(), "nothing taken, nothing learned");
            p.getInventory().add(new ItemStack(Items.RAW_IRON, 3));
            h.assertTrue(CompassLogic.choose(p, InteractionHand.MAIN_HAND, "iron") == CompassLogic.Result.LEARNED, "enough samples identify the ore");
            h.assertTrue(CompassLogic.samples(p, Items.RAW_IRON) == 2, "exactly the cost is consumed: " + CompassLogic.samples(p, Items.RAW_IRON));
            p.getInventory().add(new ItemStack(Items.DIAMOND, CompassData.byId("diamond").count()));
            h.assertTrue(CompassLogic.choose(p, InteractionHand.MAIN_HAND, "diamond") == CompassLogic.Result.LEARNED, "a second ore is added");
            h.assertTrue(CompassLogic.of(compass).equals(new CompassOres(List.of("iron", "diamond"), "diamond")), "both known, the last one selected: " + CompassLogic.of(compass));
            h.assertTrue(CompassLogic.choose(p, InteractionHand.MAIN_HAND, "iron") == CompassLogic.Result.SELECTED, "a known ore is selected for free");
            h.assertTrue(CompassLogic.samples(p, Items.RAW_IRON) == 2 && CompassLogic.of(compass).selected().equals("iron"), "no second payment");
            h.assertTrue(CompassLogic.choose(p, InteractionHand.MAIN_HAND, "kryptonite") == CompassLogic.Result.INVALID, "unknown ids are refused");
            h.assertTrue(CompassLogic.choose(p, InteractionHand.OFF_HAND, "iron") == CompassLogic.Result.INVALID, "the hand must hold a compass");
            h.succeed();
        } finally {
            FakePlayers.remove(p);
        }
    }

    private static void points(GameTestHelper h) {
        Dev.Report r = new Dev.Report("compass_points");
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 1; y < 6; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        ServerPlayer p = FakePlayers.survival(h, "dev-compass-points");
        try {
            Vec3 at = h.absoluteVec(new Vec3(2.5, 1, 2.5));
            p.teleportTo(at.x, at.y, at.z);
            BlockPos from = p.blockPosition(), near = new BlockPos(5, 2, 2), far = new BlockPos(12, 3, 12);
            h.setBlock(near, Blocks.EMERALD_ORE);
            h.setBlock(far, Blocks.DEEPSLATE_EMERALD_ORE);
            Set<net.minecraft.world.level.block.Block> emerald = Set.copyOf(CompassData.byId("emerald").blockTypes());
            BlockPos found = CompassScanner.nearest(h.getLevel(), from, emerald, 24);
            r.line("from %s: nearest emerald %s (expected %s)", from, found, h.absolutePos(near));
            h.assertTrue(h.absolutePos(near).equals(found), "the nearest ore wins: " + found);
            h.setBlock(near, Blocks.AIR);
            h.assertTrue(h.absolutePos(far).equals(CompassScanner.nearest(h.getLevel(), from, emerald, 24)), "the other variant is found once the near one is gone");
            h.assertTrue(CompassScanner.nearest(h.getLevel(), from, emerald, 4) == null, "outside the horizontal range there is nothing");

            ItemStack compass = new ItemStack(CompassModule.COMPASS.get());
            compass.set(CompassModule.ORES.get(), new CompassOres(List.of("emerald"), "emerald"));
            p.setItemInHand(InteractionHand.MAIN_HAND, compass);
            BlockPos pointed = CompassLogic.point(p, compass);
            var tracker = compass.get(DataComponents.LODESTONE_TRACKER);
            h.assertTrue(pointed != null && tracker != null && !tracker.tracked() && tracker.target().orElseThrow().pos().equals(pointed), "the needle points at the ore: " + tracker);
            h.setBlock(far, Blocks.AIR);
            BlockPos next = CompassLogic.point(p, compass);
            h.assertTrue(next == null || !next.equals(pointed), "a mined ore is not pointed at any more");
            compass.set(CompassModule.ORES.get(), new CompassOres(List.of("emerald"), ""));
            CompassLogic.point(p, compass);
            h.assertTrue(compass.get(DataComponents.LODESTONE_TRACKER) == null, "no selection, spinning needle");
            // arrows: facing south (+Z), a block to the west is on the right
            h.assertTrue(CompassLogic.arrow(0, 0, 5).equals("↑") && CompassLogic.arrow(0, -5, 0).equals("→") && CompassLogic.arrow(0, 5, 0).equals("←") && CompassLogic.arrow(0, 0, -5).equals("↓"), "arrow directions");
            r.write();
            h.succeed();
        } finally {
            FakePlayers.remove(p);
        }
    }
}
