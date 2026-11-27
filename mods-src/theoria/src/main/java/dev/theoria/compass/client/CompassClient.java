package dev.theoria.compass.client;

import dev.theoria.compass.CompassData;
import dev.theoria.compass.CompassLogic;
import dev.theoria.compass.CompassOres;
import dev.theoria.compass.OreCompassItem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** Client side of the compass: opens the ore menu and adds the tooltip lines. */
public final class CompassClient {
    private CompassClient() {}

    public static void init() {
        OreCompassItem.openMenu = hand -> Minecraft.getInstance().gui.setScreen(new CompassScreen(hand));
        NeoForge.EVENT_BUS.addListener(ItemTooltipEvent.class, CompassClient::tooltip);
    }

    private static void tooltip(ItemTooltipEvent event) {
        if (!(event.getItemStack().getItem() instanceof OreCompassItem)) return;
        CompassOres ores = CompassLogic.of(event.getItemStack());
        event.getToolTip().add(Component.translatable("compass.theoria.tooltip.known", ores.known().size(), CompassData.table().ores().size()).withStyle(ChatFormatting.GRAY));
        CompassData.Ore selected = CompassData.byId(ores.selected());
        if (selected != null) event.getToolTip().add(Component.translatable("compass.theoria.tooltip.selected", Component.translatable(selected.nameKey())).withStyle(ChatFormatting.GOLD));
        event.getToolTip().add(Component.translatable("compass.theoria.tooltip.use").withStyle(ChatFormatting.DARK_GRAY));
    }
}
