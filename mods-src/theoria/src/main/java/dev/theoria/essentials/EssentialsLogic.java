package dev.theoria.essentials;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** The rules of homes, back and teleport requests, with no command syntax in sight (the commands and the tests both call these). */
public final class EssentialsLogic {
    public static final String DEFAULT_HOME = "home";
    public static final int MAX_NAME = 24;

    public enum Result { OK, TOO_MANY_HOMES, BAD_NAME, NO_SUCH_HOME, COOLDOWN, DIMENSION_GONE, NO_BACK, NO_REQUEST, SELF, EXPIRED, BAD_NICK, NAME_TAKEN, NAMES_LOCKED }

    /** A pending teleport request, keyed by the player who must answer it. {@code here}: the target comes to the sender (/tpahere); otherwise the sender goes to the target (/tpa). */
    record Request(UUID sender, boolean here, long expiresTick) {}

    private static final Map<UUID, Request> REQUESTS = new HashMap<>();

    private EssentialsLogic() {}

    // ------------------------------------------------------------------------------------------------ homes
    public static boolean validName(String name) {
        return !name.isEmpty() && name.length() <= MAX_NAME && name.chars().allMatch(c -> Character.isLetterOrDigit(c) || c == '_' || c == '-');
    }

    public static Result setHome(ServerPlayer player, String name) {
        if (!validName(name)) return Result.BAD_NAME;
        Homes homes = EssentialsModule.of(player);
        if (!homes.homes().containsKey(name) && homes.homes().size() >= homeLimit()) return Result.TOO_MANY_HOMES;
        player.setData(EssentialsModule.HOMES, homes.withHome(name, Home.of(player)));
        return Result.OK;
    }

    public static Result deleteHome(ServerPlayer player, String name) {
        Homes homes = EssentialsModule.of(player);
        if (!homes.homes().containsKey(name)) return Result.NO_SUCH_HOME;
        player.setData(EssentialsModule.HOMES, homes.withoutHome(name));
        return Result.OK;
    }

    public static List<String> homeNames(ServerPlayer player) {
        return EssentialsModule.of(player).homes().keySet().stream().sorted().toList();
    }

    /** Teleports to a named home (remembers the place left for /back). */
    public static Result goHome(ServerPlayer player, String name) {
        Home home = EssentialsModule.of(player).homes().get(name);
        if (home == null) return Result.NO_SUCH_HOME;
        return teleport(player, home);
    }

    public static Result goBack(ServerPlayer player) {
        Home back = EssentialsModule.of(player).back();
        if (back == null) return Result.NO_BACK;
        return teleport(player, back);
    }

    /** Cooldown check, then remembers where the player was and moves them. */
    public static Result teleport(ServerPlayer player, Home destination) {
        long now = player.level().getServer().getTickCount();
        Long last = EssentialsModule.LAST_TELEPORT.get(player.getUUID());
        if (last != null && now - last < cooldownTicks() && !player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) return Result.COOLDOWN;
        Home here = Home.of(player);
        if (!destination.teleport(player)) return Result.DIMENSION_GONE;
        player.setData(EssentialsModule.HOMES, EssentialsModule.of(player).withBack(here));
        EssentialsModule.LAST_TELEPORT.put(player.getUUID(), now);
        return Result.OK;
    }

    /** Called when the player dies: the death place becomes the /back target. */
    public static void rememberBack(ServerPlayer player) {
        player.setData(EssentialsModule.HOMES, EssentialsModule.of(player).withBack(Home.of(player)));
    }

    // ------------------------------------------------------------------------------------------------ teleport requests
    public static Result request(ServerPlayer sender, ServerPlayer target, boolean here) {
        if (sender.getUUID().equals(target.getUUID())) return Result.SELF;
        long expires = sender.level().getServer().getTickCount() + tpaExpiryTicks();
        REQUESTS.put(target.getUUID(), new Request(sender.getUUID(), here, expires));
        return Result.OK;
    }

    /** The request waiting for {@code answerer}, or null (expired ones are dropped). */
    static Request pending(ServerPlayer answerer) {
        Request r = REQUESTS.get(answerer.getUUID());
        if (r != null && answerer.level().getServer().getTickCount() > r.expiresTick()) {
            REQUESTS.remove(answerer.getUUID());
            return null;
        }
        return r;
    }

    public static Result accept(ServerPlayer answerer) {
        Request r = pending(answerer);
        if (r == null) return Result.NO_REQUEST;
        ServerPlayer sender = answerer.level().getServer().getPlayerList().getPlayer(r.sender());
        if (sender == null) {
            REQUESTS.remove(answerer.getUUID());
            return Result.EXPIRED;
        }
        ServerPlayer mover = r.here() ? answerer : sender;
        ServerPlayer goal = r.here() ? sender : answerer;
        Result result = teleport(mover, Home.of(goal));
        // a refused teleport (cooldown) keeps the request, so it can be accepted again
        if (result == Result.OK) {
            REQUESTS.remove(answerer.getUUID());
            sender.sendSystemMessage(Component.translatable("commands.theoria.tpa.accepted_by", answerer.getDisplayName()));
        } else if (mover == sender) {
            sender.sendSystemMessage(Component.translatable("commands.theoria.error." + result.name().toLowerCase(java.util.Locale.ROOT), "", homeLimit(), cooldownTicks() / 20));
        }
        return result;
    }

    public static Result deny(ServerPlayer answerer) {
        Request r = REQUESTS.remove(answerer.getUUID());
        if (r == null) return Result.NO_REQUEST;
        ServerPlayer sender = answerer.level().getServer().getPlayerList().getPlayer(r.sender());
        if (sender != null) sender.sendSystemMessage(Component.translatable("commands.theoria.tpa.denied_by", answerer.getDisplayName()));
        return Result.OK;
    }

    /** The sender takes their own request back. */
    public static Result cancel(ServerPlayer sender) {
        boolean removed = REQUESTS.values().removeIf(r -> r.sender().equals(sender.getUUID()));
        return removed ? Result.OK : Result.NO_REQUEST;
    }

    static void forgetRequests(UUID player) {
        REQUESTS.remove(player);
        REQUESTS.values().removeIf(r -> r.sender().equals(player));
    }

    // ------------------------------------------------------------------------------------------------ numbers (config)
    static int homeLimit() {
        return dev.theoria.core.TheoriaConfig.homeLimit();
    }

    static long cooldownTicks() {
        return dev.theoria.core.TheoriaConfig.teleportCooldownSeconds() * 20L;
    }

    static long tpaExpiryTicks() {
        return dev.theoria.core.TheoriaConfig.tpaExpirySeconds() * 20L;
    }
}
