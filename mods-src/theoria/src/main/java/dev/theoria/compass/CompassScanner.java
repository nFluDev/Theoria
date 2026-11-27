package dev.theoria.compass;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jspecify.annotations.Nullable;

/**
 * Nearest block of a set within a horizontal radius, loaded chunks only (never loads or generates one). Chunks are visited nearest first and a section is only walked
 * when its palette can hold a wanted block and it could still beat the best hit, so a scan stays cheap even for common ores.
 */
public final class CompassScanner {
    private CompassScanner() {}

    private record Column(int x, int z, long minSq) {}

    /** Squared distance from {@code v} to the interval {@code [lo, lo + 15]}. */
    private static long gapSq(int v, int lo) {
        long d = v < lo ? lo - v : v > lo + 15 ? v - lo - 15 : 0;
        return d * d;
    }

    public static @Nullable BlockPos nearest(ServerLevel level, BlockPos from, Set<Block> blocks, int range) {
        Predicate<BlockState> wanted = s -> blocks.contains(s.getBlock());
        long rangeSq = (long) range * range;
        List<Column> columns = new ArrayList<>();
        for (int cx = (from.getX() - range) >> 4; cx <= (from.getX() + range) >> 4; cx++) {
            for (int cz = (from.getZ() - range) >> 4; cz <= (from.getZ() + range) >> 4; cz++) {
                long minSq = gapSq(from.getX(), cx << 4) + gapSq(from.getZ(), cz << 4);
                if (minSq <= rangeSq) columns.add(new Column(cx, cz, minSq));
            }
        }
        columns.sort(Comparator.comparingLong(Column::minSq));
        BlockPos best = null;
        long bestSq = Long.MAX_VALUE;
        for (Column column : columns) {
            if (column.minSq() >= bestSq) break;
            LevelChunk chunk = level.getChunkSource().getChunkNow(column.x(), column.z());
            if (chunk == null) continue;
            LevelChunkSection[] sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                LevelChunkSection section = sections[i];
                if (section.hasOnlyAir() || !section.maybeHas(wanted)) continue;
                int baseX = column.x() << 4, baseY = level.getSectionYFromSectionIndex(i) << 4, baseZ = column.z() << 4;
                if (column.minSq() + gapSq(from.getY(), baseY) >= bestSq) continue;
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            long dx = baseX + x - from.getX(), dy = baseY + y - from.getY(), dz = baseZ + z - from.getZ();
                            long flat = dx * dx + dz * dz, sq = flat + dy * dy;
                            if (sq >= bestSq || flat > rangeSq || !wanted.test(section.getBlockState(x, y, z))) continue;
                            bestSq = sq;
                            best = new BlockPos(baseX + x, baseY + y, baseZ + z);
                        }
                    }
                }
            }
        }
        return best;
    }
}
