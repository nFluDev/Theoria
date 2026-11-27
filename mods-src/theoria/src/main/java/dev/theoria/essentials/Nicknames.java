package dev.theoria.essentials;

import com.mojang.authlib.GameProfile;
import dev.theoria.Theoria;
import dev.theoria.core.TheoriaConfig;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;

/**
 * {@code /nick <name>} (2026-11-26, user: "{@code /give Auren} must work, and be changeable in game, also on servers"): the name a player really plays under —
 * commands, chat, tab list, name tag, by-name data. Same account, UUID, skin, inventory. Takes effect the next time the player joins.
 *
 * <p>Two stores, one command. The host of their own world: the {@code local_world_name} setting, so it follows them into every own world; applied by
 * {@code essentials.client.LocalName} before login. Everyone else (dedicated server, LAN guests): the world's {@link NameRegistry}; applied here, in the
 * configuration phase, by giving the connection a profile with the chosen name before the server creates the player.
 */
public final class Nicknames {
    public static final int MIN_LENGTH = 3, MAX_LENGTH = 16;
    /** Dev scenarios set this to send the host down the server path too, so a real login exercises it. */
    private static final String DEV_HOST_AS_GUEST = "theoria.dev.hostNameViaServer";
    /** Account names of the players online, by id (the profile on the server may carry the chosen name). */
    private static final Map<UUID, String> ACCOUNTS = new ConcurrentHashMap<>();

    private Nicknames() {}

    static void init(IEventBus modBus) {
        modBus.addListener(Nicknames::onConfiguration);
    }

    /** The account-name rule, so every command can still parse the player. */
    public static boolean valid(String name) {
        return name.matches("[A-Za-z0-9_]{" + MIN_LENGTH + "," + MAX_LENGTH + "}");
    }

    public static boolean isHostPath(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        return !server.isDedicatedServer() && server.isSingleplayerOwner(player.nameAndId()) && !Boolean.getBoolean(DEV_HOST_AS_GUEST);
    }

    private static NameRegistry registry(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(NameRegistry.TYPE);
    }

    private static void onConfiguration(RegisterConfigurationTasksEvent event) {
        if (!(event.getListener() instanceof ServerConfigurationPacketListenerImpl listener)) return;
        MinecraftServer server = listener.server; // access transformer
        GameProfile profile = listener.gameProfile;
        boolean host = server.getSingleplayerProfile() != null && server.getSingleplayerProfile().id().equals(profile.id());
        if (host && !server.isDedicatedServer() && !Boolean.getBoolean(DEV_HOST_AS_GUEST)) return; // the host's name was set before login
        NameRegistry.Joined joined = registry(server).join(profile.id(), profile.name());
        ACCOUNTS.put(profile.id(), profile.name());
        for (UUID other : joined.lostTheirName()) Theoria.LOGGER.warn("Player {} lost their chosen name: the account '{}' joined", other, profile.name());
        String name = joined.playedAs();
        if (!TheoriaConfig.allowNameChange() || name.equals(profile.name())) return;
        GameProfile renamed = new GameProfile(profile.id(), name, profile.properties());
        listener.gameProfile = renamed; // before vanilla builds the spawn task and the player from it
        if (host) server.setSingleplayerProfile(renamed); // the owner is recognised by name
        Theoria.LOGGER.info("'{}' ({}) plays as '{}'", profile.name(), profile.id(), name);
    }

    /** The account name behind a player, for {@code /realname}. */
    public static String accountName(ServerPlayer player) {
        NameRegistry.Entry entry = registry(player.level().getServer()).get(player.getUUID());
        if (entry != null) return entry.account();
        return ACCOUNTS.getOrDefault(player.getUUID(), player.getGameProfile().name());
    }

    /** The name this player will have after joining again ({@code ""} = the account name). */
    public static String chosen(ServerPlayer player) {
        if (isHostPath(player)) return TheoriaConfig.localWorldName();
        NameRegistry.Entry entry = registry(player.level().getServer()).get(player.getUUID());
        return entry == null ? "" : entry.chosen();
    }

    /** Chooses ({@code ""} = back to the account name) the name for the next join. */
    public static EssentialsLogic.Result choose(ServerPlayer player, String name) {
        MinecraftServer server = player.level().getServer();
        boolean host = isHostPath(player);
        if (!host && !TheoriaConfig.allowNameChange()) return EssentialsLogic.Result.NAMES_LOCKED;
        if (!name.isEmpty()) {
            if (!valid(name)) return EssentialsLogic.Result.BAD_NICK;
            if (registry(server).takenByOther(player.getUUID(), name)) return EssentialsLogic.Result.NAME_TAKEN;
            for (ServerPlayer other : server.getPlayerList().getPlayers()) {
                if (other != player && other.getGameProfile().name().equalsIgnoreCase(name)) return EssentialsLogic.Result.NAME_TAKEN;
            }
        }
        if (host) TheoriaConfig.setLocalWorldName(name);
        else registry(server).choose(player.getUUID(), accountName(player), name);
        return EssentialsLogic.Result.OK;
    }
}
