package dev.theoria.compass;

import java.util.HashSet;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.LodestoneTracker;
import org.jspecify.annotations.Nullable;

/** Server side of the compass: identifying / selecting an ore, and pointing at the nearest one while it is held. */
public final class CompassLogic {
    public enum Result { SELECTED, LEARNED, MISSING_SAMPLES, INVALID }

    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

    private CompassLogic() {}

    public static CompassOres of(ItemStack stack) {
        return stack.getOrDefault(CompassModule.ORES.get(), CompassOres.NONE);
    }

    public static int samples(ServerPlayer player, Item sample) {
        int count = 0;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack s = inventory.getItem(i);
            if (s.is(sample)) count += s.getCount();
        }
        return count;
    }

    private static void take(ServerPlayer player, Item sample, int count) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize() && count > 0; i++) {
            ItemStack s = inventory.getItem(i);
            if (!s.is(sample)) continue;
            int n = Math.min(count, s.getCount());
            s.shrink(n);
            count -= n;
        }
    }

    /** The menu's one action: select a known ore, or identify an unknown one with samples from the inventory (creative: free) and select it. */
    public static Result choose(ServerPlayer player, InteractionHand hand, String oreId) {
        ItemStack stack = player.getItemInHand(hand);
        CompassData.Ore ore = CompassData.byId(oreId);
        if (ore == null || !(stack.getItem() instanceof OreCompassItem)) return Result.INVALID;
        CompassOres ores = of(stack);
        boolean learn = !ores.knows(oreId);
        if (learn && !player.hasInfiniteMaterials()) {
            Item sample = ore.sampleItem();
            if (samples(player, sample) < ore.count()) {
                player.sendSystemMessage(Component.translatable("compass.theoria.missing", ore.count(), new ItemStack(sample).getHoverName()), true);
                return Result.MISSING_SAMPLES;
            }
            take(player, sample, ore.count());
            player.inventoryMenu.broadcastChanges();
        }
        stack.set(CompassModule.ORES.get(), ores.choose(oreId));
        if (learn) player.sendSystemMessage(Component.translatable("compass.theoria.learned", Component.translatable(ore.nameKey())), true);
        else point(player, stack);
        return learn ? Result.LEARNED : Result.SELECTED;
    }

    /** Scans for the selected ore, turns the needle (vanilla's lodestone tracker) and writes the guide line. Returns the found block. */
    public static @Nullable BlockPos point(ServerPlayer player, ItemStack stack) {
        CompassData.Ore ore = CompassData.byId(of(stack).selected());
        if (ore == null) {
            stack.remove(DataComponents.LODESTONE_TRACKER);
            return null;
        }
        BlockPos from = player.blockPosition();
        BlockPos found = CompassScanner.nearest(player.level(), from, new HashSet<>(ore.blockTypes()), ore.range());
        Component name = Component.translatable(ore.nameKey());
        if (found == null) {
            stack.remove(DataComponents.LODESTONE_TRACKER);
            player.sendSystemMessage(Component.translatable("compass.theoria.none", name, ore.range()), true);
            return null;
        }
        LodestoneTracker tracker = new LodestoneTracker(Optional.of(GlobalPos.of(player.level().dimension(), found)), false);
        if (!tracker.equals(stack.get(DataComponents.LODESTONE_TRACKER))) stack.set(DataComponents.LODESTONE_TRACKER, tracker);
        int dx = found.getX() - from.getX(), dy = found.getY() - from.getY(), dz = found.getZ() - from.getZ();
        Component height = dy > 1 ? Component.literal("▲" + dy) : dy < -1 ? Component.literal("▼" + -dy) : Component.translatable("compass.theoria.level");
        player.sendSystemMessage(Component.translatable("compass.theoria.found", name, (int) Math.round(Math.sqrt((double) dx * dx + (double) dy * dy + (double) dz * dz)),
                arrow(player.getYRot(), dx, dz), height), true);
        return found;
    }

    /** Which way to turn: yaw 0 looks along +Z and grows clockwise. */
    public static String arrow(float yaw, double dx, double dz) {
        if (dx == 0 && dz == 0) return "•";
        float target = (float) Math.toDegrees(Math.atan2(-dx, dz));
        return ARROWS[Math.floorMod(Math.round(Mth.wrapDegrees(target - yaw) / 45.0F), 8)];
    }
}
