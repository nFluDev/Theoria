package dev.theoria.quests;

import dev.theoria.core.Attachments;
import dev.theoria.core.Net;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Quest book (2026-11-26, user: "a book at the top-left of the inventory, quests that explain the order, the Catalyst Forge, catalysts"). Content: generator/quests.py →
 * {@code theoria/quests.json}. Server-authoritative: progress in the synced {@code theoria:quests} attachment; every second each player's available quests are checked
 * against the inventory and the surroundings, kills are counted on death. Completed quests wait for the player to claim the reward ({@link QuestClaimPayload}).
 * The screen ({@code quests.client}) only reads and asks. {@code /theoria test quests}.
 */
public final class QuestModule {
    public static Supplier<AttachmentType<QuestProgress>> PROGRESS;
    private static final int CHECK_EVERY = 20;

    private QuestModule() {}

    public static void init() {
        PROGRESS = Attachments.playerState("quests", () -> QuestProgress.NONE, QuestProgress.CODEC, QuestProgress.STREAM_CODEC);
        Net.serverbound(QuestClaimPayload.TYPE, QuestClaimPayload.STREAM_CODEC, (payload, player) -> QuestLogic.claim(player, payload.quest()));
        NeoForge.EVENT_BUS.addListener(PlayerTickEvent.Post.class, QuestModule::onTick);
        NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, QuestModule::onDeath);
        QuestChecks.init();
    }

    public static QuestProgress of(Player player) {
        return player.getData(PROGRESS);
    }

    private static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || (player.tickCount + player.getId()) % CHECK_EVERY != 0) return;
        QuestLogic.evaluate(player);
    }

    private static void onDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        // a hit by the player, else the game's kill credit: a boss finished by fire ticks, lava or a fall still counts
        ServerPlayer player = event.getSource().getEntity() instanceof ServerPlayer direct ? direct : event.getEntity().getKillCredit() instanceof ServerPlayer credited ? credited : null;
        if (player != null) {
            QuestLogic.onKill(player, BuiltInRegistries.ENTITY_TYPE.getKey(event.getEntity().getType()).toString());
        }
    }
}
