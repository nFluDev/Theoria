package dev.theoria.quests.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.theoria.stats.client.StatsClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Client wiring of the quest book: a book button at the inventory's top-left corner (user request) and an unbound, rebindable key. Vanilla GUI only, no mixins. */
public final class QuestClient {
    public static final KeyMapping OPEN = new KeyMapping("quest.theoria.ui.key", InputConstants.UNKNOWN.getValue(), StatsClient.CATEGORY);
    /** Button size and its offset from the inventory panel's top-left corner (just outside the panel, so it never covers a slot or the recipe book button). */
    public static final int SIZE = 20, OFFSET_X = -SIZE - 2, OFFSET_Y = 0;

    private QuestClient() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> e.register(OPEN));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, QuestClient::onTick);
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Init.Post.class, QuestClient::onScreenInit);
    }

    private static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (OPEN.consumeClick()) {
            if (mc.player != null && mc.level != null && mc.gui.screen() == null) mc.gui.setScreen(new QuestScreen(null));
        }
    }

    private static void onScreenInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof InventoryScreen inventory) event.addListener(new BookButton(inventory));
    }

    /** Follows the panel every frame (the recipe book moves the panel sideways). */
    public static final class BookButton extends AbstractButton {
        private static final ItemStack ICON = new ItemStack(Items.WRITABLE_BOOK);
        private final InventoryScreen parent;

        BookButton(InventoryScreen parent) {
            super(parent.getLeftPos() + OFFSET_X, parent.getTopPos() + OFFSET_Y, SIZE, SIZE, Component.translatable("quest.theoria.ui.button"));
            this.parent = parent;
            setTooltip(Tooltip.create(Component.translatable("quest.theoria.ui.title")));
        }

        @Override
        public void onPress(InputWithModifiers input) {
            Minecraft.getInstance().gui.setScreen(new QuestScreen(parent));
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTicks) {
            setX(parent.getLeftPos() + OFFSET_X);
            setY(parent.getTopPos() + OFFSET_Y);
            extractDefaultSprite(g);
            g.item(ICON, getX() + 2, getY() + 2);
            var player = Minecraft.getInstance().player;
            if (player != null) { // a green mark while rewards wait to be claimed
                var p = dev.theoria.quests.QuestModule.of(player);
                if (p.done().size() > p.claimed().size()) {
                    g.fill(getX() + SIZE - 6, getY() - 1, getX() + SIZE + 1, getY() + 6, QuestStyle.READY);
                    g.outline(getX() + SIZE - 6, getY() - 1, 7, 7, 0xFF0A0A10);
                }
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
