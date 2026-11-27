package dev.theoria.compass;

import dev.theoria.core.Net;
import dev.theoria.core.TheoriaRegistries;
import dev.theoria.core.check.Checks;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

/**
 * Prospector's Compass (2026-11-27, user: "hard enough to craft, upgradable: combine it with iron and it shows the nearest iron, then diamond too, chosen from a menu;
 * ores have to be identified"). An ore is identified in the compass menu by giving it samples; the component keeps what it knows. While held it points at the nearest
 * selected ore in the loaded chunks around the player. Content: data/compass.csv. {@code /theoria test compass}.
 */
public final class CompassModule {
    public static DeferredHolder<DataComponentType<?>, DataComponentType<CompassOres>> ORES;
    public static DeferredItem<OreCompassItem> COMPASS;

    private CompassModule() {}

    public static void init(IEventBus modBus) {
        ORES = TheoriaRegistries.DATA_COMPONENTS.registerComponentType("compass_ores", b -> b.persistent(CompassOres.CODEC).networkSynchronized(CompassOres.STREAM_CODEC));
        COMPASS = TheoriaRegistries.ITEMS.registerItem("ore_compass", OreCompassItem::new, () -> new Item.Properties().stacksTo(1));
        Net.serverbound(CompassActionPayload.TYPE, CompassActionPayload.STREAM_CODEC,
                (payload, player) -> CompassLogic.choose(player, payload.offhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, payload.ore()));
        NeoForge.EVENT_BUS.addListener(PlayerTickEvent.Post.class, CompassModule::onTick);
        modBus.addListener(BuildCreativeModeTabContentsEvent.class, e -> {
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(COMPASS.get());
        });
        Checks.register("compass", "table", s -> table());
    }

    private static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % CompassData.table().updateTicks() != 0) return;
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof OreCompassItem && !CompassLogic.of(stack).selected().isEmpty()) {
                CompassLogic.point(player, stack);
                return;
            }
        }
    }

    /** Every row names real blocks and a real sample item. */
    private static String table() {
        var table = CompassData.table();
        for (CompassData.Ore ore : table.ores()) {
            Checks.require(ore.sampleItem() != Items.AIR, ore.id() + ": unknown sample " + ore.sample());
            Checks.require(ore.blockTypes().stream().noneMatch(b -> b == Blocks.AIR), ore.id() + ": unknown block in " + ore.blocks());
            Checks.require(ore.count() > 0 && ore.range() > 0 && ore.range() <= 96, ore.id() + ": count/range");
        }
        return table.ores().size() + " ores, every block and sample resolves";
    }
}
