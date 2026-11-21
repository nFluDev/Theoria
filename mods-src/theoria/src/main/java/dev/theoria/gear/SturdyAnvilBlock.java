package dev.theoria.gear;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Anvil of a Theoria metal (generator/gear_products.py, `kind: anvil`). It never chips: vanilla's 12 % chip roll applies only to blocks in
 * {@code #minecraft:anvil}, and this block is deliberately NOT in that tag (the tag would also make {@link AnvilMenu} accept it, which our own
 * {@link Menu} does instead). Each use instead has a small chance to destroy the anvil outright; the chance comes from tiers.py
 * ({@code anvil_break_chance(step)} → gear.json {@code break_chance}) and shrinks with the metal's gear step, so a top-tier anvil practically lasts forever.
 */
public class SturdyAnvilBlock extends AnvilBlock {
    private final double breakChance;

    public SturdyAnvilBlock(Properties properties, double breakChance) {
        super(properties);
        this.breakChance = breakChance;
    }

    public double breakChance() {
        return breakChance;
    }

    @Override
    protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        return new SimpleMenuProvider((id, inventory, player) -> new Menu(id, inventory, ContainerLevelAccess.create(level, pos), breakChance), Component.translatable("container.repair"));
    }

    /** Vanilla anvil screen, server side only (the client opens the plain {@link AnvilMenu}, which has no block checks). */
    public static final class Menu extends AnvilMenu {
        private final double breakChance;

        public Menu(int id, Inventory inventory, ContainerLevelAccess access, double breakChance) {
            super(id, inventory, access);
            this.breakChance = breakChance;
        }

        @Override
        protected boolean isValidBlock(BlockState state) {
            return state.getBlock() instanceof SturdyAnvilBlock || super.isValidBlock(state);
        }

        @Override
        protected void onTake(Player player, ItemStack carried) {
            super.onTake(player, carried);   // vanilla: cost, inputs, use sound (our block is not in #minecraft:anvil → no chip roll)
            rollBreak(player);
        }

        /** The per-use destruction roll (public for the GameTest, which drives it with chance 0 and 1). */
        public void rollBreak(Player player) {
            if (player.hasInfiniteMaterials()) return;
            access.execute((level, pos) -> {
                if (level.getBlockState(pos).getBlock() instanceof SturdyAnvilBlock && player.getRandom().nextDouble() < breakChance) {
                    level.removeBlock(pos, false);
                    level.levelEvent(1029, pos, 0);   // vanilla "anvil destroyed" sound
                }
            });
        }
    }
}
