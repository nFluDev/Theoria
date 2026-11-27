package dev.theoria.essentials;

import dev.theoria.core.Attachments;
import dev.theoria.core.TheoriaConfig;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Faz 13 (user: "/sethome gibi komutların bulunduğu mod kurulmalı veya yeniden inşa edilmeli"): no mod with these commands exists for 26.3 NeoForge, so Theoria carries them —
 * {@code /sethome /home /delhome /homes /back /tpa /tpahere /tpaccept /tpdeny /tpcancel}, for everyone (no operator rights). Server-authoritative: homes live in the {@code theoria:homes}
 * attachment (saved, kept on death); the limit and the cooldowns are config ({@link TheoriaConfig}). Logic is in {@link EssentialsLogic} so the GameTests drive the real code.
 */
public final class EssentialsModule {
    public static Supplier<AttachmentType<Homes>> HOMES;
    /** Game tick of each player's last teleport (cooldown); not saved. */
    static final Map<UUID, Long> LAST_TELEPORT = new HashMap<>();

    private EssentialsModule() {}

    public static void init(IEventBus modBus) {
        HOMES = Attachments.register("homes", () -> Homes.NONE, b -> b.serialize(Homes.CODEC).copyOnDeath());
        Nicknames.init(modBus);
        EssentialsCommands.init();
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer player) EssentialsLogic.rememberBack(player); // /back after dying
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            LAST_TELEPORT.remove(e.getEntity().getUUID());
            EssentialsLogic.forgetRequests(e.getEntity().getUUID());
        });
        EssentialsChecks.init();
    }

    public static Homes of(ServerPlayer player) {
        return player.getData(HOMES);
    }

    static Optional<Home> back(ServerPlayer player) {
        return Optional.ofNullable(of(player).back());
    }
}
