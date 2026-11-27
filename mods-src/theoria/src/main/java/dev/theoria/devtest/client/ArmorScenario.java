package dev.theoria.devtest.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/**
 * Unattended armor measurement with every pack mod loaded ({@code ./gradlew runDevClient -PdevClient=armor}): a real, ticking survival player wears each loadout
 * and takes the same zombie, skeleton-arrow and creeper-sized hits through {@code hurtServer}; the health lost is printed next to what vanilla's own formula would
 * give. Results: build/dev-out/client_armor.txt.
 */
final class ArmorScenario {
    private static final List<String[]> LOADOUTS = List.of(
            new String[] {"nothing"},
            new String[] {"leather", "minecraft:leather"},
            new String[] {"copper", "minecraft:copper"},
            new String[] {"iron", "minecraft:iron"},
            new String[] {"steel", "theoria:steel"},
            new String[] {"diamond", "minecraft:diamond"},
            new String[] {"platinum", "theoria:platinum"});
    private static final float[] HITS = {3.0F, 4.0F, 12.0F}; // amounts given to hurtServer; on Hard the game scales them (zombie 3 → 4.5)
    private static int phase, start, index;

    private ArmorScenario() {}

    static void tick(Minecraft mc, int t) {
        if (mc.player == null || mc.level == null || t < 60) return;
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        if (phase == 0) {
            // a clean player: leftovers of other scenarios (stat points, effects, relics in Curios slots) would change what a hit does
            mc.player.connection.sendCommand("clear @s");
            mc.player.connection.sendCommand("curios clear @s");
            mc.player.connection.sendCommand("effect clear @s");
            mc.player.connection.sendCommand("theoria stats xp set 0");
            mc.player.connection.sendCommand("theoria stats reset");
            mc.player.connection.sendCommand("difficulty hard"); // the user's world
            server.execute(() -> server.getPlayerList().getPlayer(id).setGameMode(GameType.SURVIVAL));
            DevClient.REPORT.line("%-9s %6s %6s | health lost to zombie 3, arrow 4, blast 12 on HARD (vanilla formula for the same points in brackets, on the Hard-scaled hit)", "armor", "points", "tough");
            phase = 8;
            start = t;
        } else if (phase == 8) {
            if (t - start >= 40) phase = 1;
        } else if (phase == 1) {
            if (index >= LOADOUTS.size()) {
                server.execute(() -> equip(server.getPlayerList().getPlayer(id), null)); // leave the dev world as other scenarios expect it
                server.execute(() -> server.getPlayerList().getPlayer(id).setGameMode(GameType.SURVIVAL));
                mc.player.connection.sendCommand("difficulty normal");
                DevClient.REPORT.line("RESULT PASS");
                DevClient.REPORT.write();
                phase = 9;
                mc.stop();
                return;
            }
            String[] loadout = LOADOUTS.get(index);
            server.execute(() -> equip(server.getPlayerList().getPlayer(id), loadout.length > 1 ? loadout[1] : null));
            phase = 2;
            start = t;
        } else if (phase == 2 && t - start >= 10) { // the equipment's attributes are applied by the player's own tick
            String name = LOADOUTS.get(index)[0];
            DevClient.REPORT.line("%s", server.submit(() -> measure(server.getPlayerList().getPlayer(id), name)).join());
            index++;
            phase = 1;
        }
    }

    private static void equip(ServerPlayer p, String prefix) {
        var slots = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
        var pieces = List.of("helmet", "chestplate", "leggings", "boots");
        for (int i = 0; i < slots.size(); i++) {
            p.setItemSlot(slots.get(i), prefix == null ? ItemStack.EMPTY
                    : new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(prefix + "_" + pieces.get(i)))));
        }
    }

    private static String measure(ServerPlayer p, String name) {
        ServerLevel level = p.level();
        var zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
        var skeleton = EntityTypes.SKELETON.create(level, EntitySpawnReason.COMMAND);
        var creeper = EntityTypes.CREEPER.create(level, EntitySpawnReason.COMMAND);
        for (LivingEntity e : List.of(zombie, skeleton, creeper)) e.setPos(p.getX() + 2, p.getY(), p.getZ());
        var sources = level.damageSources();
        DamageSource[] by = {sources.mobAttack(zombie), sources.mobProjectile(skeleton, skeleton), sources.explosion(creeper, creeper)};
        int points = p.getArmorValue();
        double toughness = p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS);
        StringBuilder line = new StringBuilder(String.format("%-9s %6d %6.1f |", name, points, toughness));
        for (int i = 0; i < HITS.length; i++) {
            p.setHealth(p.getMaxHealth());
            p.damageCooldownTime = 0; // 26.x: the hit cooldown
            float before = p.getHealth() + p.getAbsorptionAmount();
            p.hurtServer(level, by[i], HITS[i]);
            float lost = before - p.getHealth() - p.getAbsorptionAmount();
            float scaled = HITS[i] * 1.5F; // Hard
            float vanilla = scaled * (1 - Math.min(20.0F, Math.max(points / 5.0F, points - scaled / (2.0F + (float) toughness / 4.0F))) / 25.0F);
            line.append(String.format("  %5.2f (%5.2f)", lost, vanilla));
        }
        p.setHealth(p.getMaxHealth());
        p.deathTime = 0;
        return line.toString();
    }
}
