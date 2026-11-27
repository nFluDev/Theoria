package dev.theoria.devtest.client;

import dev.theoria.Theoria;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Does every Nether / End structure actually generate in a normal world? ({@code ./gradlew runDevClient -PdevClient=lairs}) — asks the dimension's generator for the
 * nearest one, the way {@code /locate} does. Results: build/dev-out/client_lairs.txt.
 */
final class LairScenario {
    private static boolean done;

    private LairScenario() {}

    static void tick(Minecraft mc, int t) {
        if (done || mc.player == null || t < 60) return;
        done = true;
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            boolean failed = false;
            for (String id : new String[] {"nether_ruin", "nether_fortress", "dragon_lair", "end_ruin", "end_sanctum", "void_lair"}) {
                boolean end = id.startsWith("end") || id.startsWith("void");
                ServerLevel level = server.getLevel(end ? Level.END : Level.NETHER);
                var holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(ResourceKey.create(Registries.STRUCTURE, Theoria.id(id)));
                BlockPos from = end ? new BlockPos(1200, 64, 0) : BlockPos.ZERO.above(64);
                var found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(holder), from, 100, false);
                if (found == null) failed = true;
                DevClient.REPORT.line("%s %s: nearest %s", found == null ? "FAIL" : "ok  ", id, found == null ? "none within 100 chunks" : found.getFirst().toShortString()
                        + " (" + (int) Math.sqrt(found.getFirst().distSqr(new BlockPos(from.getX(), found.getFirst().getY(), from.getZ()))) + " blocks)");
            }
            DevClient.REPORT.line("RESULT %s", failed ? "FAIL" : "PASS");
            DevClient.REPORT.write();
            mc.execute(mc::stop);
        });
    }
}
