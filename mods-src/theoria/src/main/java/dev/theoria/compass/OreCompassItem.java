package dev.theoria.compass;

import java.util.function.Consumer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** The Prospector's Compass: right-click opens the ore menu (client), holding it guides to the nearest selected ore (server). */
public final class OreCompassItem extends Item {
    /** Set by the client entry point; the dedicated server never opens anything. */
    public static Consumer<InteractionHand> openMenu = hand -> {};

    public OreCompassItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) openMenu.accept(hand);
        return InteractionResult.SUCCESS;
    }

    // The needle changes the stack every second: that must not replay the raise animation or reset block breaking.
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || !newStack.is(oldStack.getItem());
    }

    @Override
    public boolean shouldCauseBlockBreakReset(ItemStack oldStack, ItemStack newStack) {
        return !newStack.is(oldStack.getItem());
    }
}
