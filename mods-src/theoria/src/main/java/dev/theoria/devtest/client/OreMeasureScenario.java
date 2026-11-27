package dev.theoria.devtest.client;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Measures ore blocks per generated chunk in the Nether and the End on a fresh world ({@code ./gradlew runDevClient -PdevClient=oremeasure -PdevSeed=<new>}):
 * generates real chunks (all pack mods) and counts every ore block plus the host rock. Calibrates tools/balance/ore_freq.py. Results: build/dev-out/client_oremeasure.txt.
 */
final class OreMeasureScenario {
    private static final int SIDE = 14; // SIDE × SIDE chunks per area
    private static boolean done;

    private OreMeasureScenario() {}

    static void tick(Minecraft mc, int t) {
        if (done || mc.player == null || mc.level == null || t < 60) return;
        done = true;
        var server = mc.getSingleplayerServer();
        server.submit(() -> {
            measure(server.getLevel(Level.NETHER), "nether", 20, 20);
            measure(server.getLevel(Level.END), "end main island", -SIDE / 2, -SIDE / 2);
            measure(server.getLevel(Level.END), "end outer islands", 100, 100);
        }).join();
        DevClient.REPORT.line("RESULT PASS");
        DevClient.REPORT.write();
        mc.stop();
    }

    private static void measure(ServerLevel level, String name, int x0, int z0) {
        Map<String, Long> blocks = new LinkedHashMap<>();
        int land = 0;
        long hostTotal = 0;
        for (int cx = x0; cx < x0 + SIDE; cx++) {
            for (int cz = z0; cz < z0 + SIDE; cz++) {
                var chunk = level.getChunk(cx, cz);
                long[] host = {0};
                for (LevelChunkSection section : chunk.getSections()) {
                    if (section.hasOnlyAir()) continue;
                    section.getStates().count((BlockState state, int n) -> {
                        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                        if (id.endsWith("_ore") || id.equals("minecraft:ancient_debris")) blocks.merge(id, (long) n, Long::sum);
                        if (id.equals("minecraft:netherrack") || id.equals("minecraft:basalt") || id.equals("minecraft:blackstone") || id.equals("minecraft:end_stone")) host[0] += n;
                    });
                }
                hostTotal += host[0];
                if (host[0] > 2000) land++;
            }
        }
        int chunks = SIDE * SIDE;
        DevClient.REPORT.line("%s: %d chunks (%d with land), host rock %.0f blocks/chunk", name, chunks, land, hostTotal / (double) chunks);
        blocks.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .forEach(e -> DevClient.REPORT.line("   %-34s %8.2f per chunk", e.getKey(), e.getValue() / (double) chunks));
    }
}
