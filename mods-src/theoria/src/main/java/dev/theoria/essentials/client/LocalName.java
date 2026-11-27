package dev.theoria.essentials.client;

import com.mojang.authlib.GameProfile;
import dev.theoria.Theoria;
import dev.theoria.core.TheoriaConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.server.IntegratedServer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * The player's name in their OWN worlds (2026-11-26, user: "{@code /give Auren …} must work"): with {@code local_world_name} set, a local world starts with that name —
 * for commands, chat, saves by name, everything. Same UUID and profile properties, so inventory, progress and skin stay. Only while the integrated server runs: the
 * account name comes back when the world closes, so online servers (which verify it) never see the other one. {@code /nick} (by the host) writes this setting.
 */
public final class LocalName {
    private static String accountName;

    private LocalName() {}

    public static void init() {
        // Before the world loads and before the client sends its login: both read the name set here.
        NeoForge.EVENT_BUS.addListener((ServerAboutToStartEvent e) -> {
            String name = TheoriaConfig.localWorldName();
            if (!(e.getServer() instanceof IntegratedServer server) || name.isEmpty() || Boolean.getBoolean("theoria.dev.hostNameViaServer")) return;
            GameProfile profile = server.getSingleplayerProfile();
            if (profile == null) return;
            if (!dev.theoria.essentials.Nicknames.valid(name)) { // the account-name rule: commands only parse these
                Theoria.LOGGER.warn("local_world_name '{}' is not a valid player name (3-16 of A-Z a-z 0-9 _) — keeping '{}'", name, profile.name());
                return;
            }
            server.setSingleplayerProfile(new GameProfile(profile.id(), name, profile.properties()));
            User user = Minecraft.getInstance().getUser();
            if (accountName == null) accountName = user.getName();
            user.name = name; // access transformer
            Theoria.LOGGER.info("Local world: playing as '{}' (account '{}')", name, accountName);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            if (!(e.getServer() instanceof IntegratedServer) || accountName == null) return;
            Minecraft.getInstance().getUser().name = accountName;
            Theoria.LOGGER.info("Local world closed: account name '{}' restored", accountName);
            accountName = null;
        });
    }
}
