package dev.theoria.essentials;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Brigadier front of {@link EssentialsLogic}: every player may use these (no operator permission). Messages are lang keys {@code commands.theoria.home.*} / {@code .tpa.*}. */
final class EssentialsCommands {
    static final String[] NAMES = {"sethome", "home", "delhome", "homes", "back", "tpa", "tpahere", "tpaccept", "tpdeny", "tpcancel", "nick", "unnick", "realname"};

    private EssentialsCommands() {}

    static void init() {
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> register(event.getDispatcher()));
    }

    static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("sethome").executes(c -> setHome(c, EssentialsLogic.DEFAULT_HOME))
                .then(Commands.argument("name", StringArgumentType.greedyString()).executes(c -> setHome(c, StringArgumentType.getString(c, "name")))));
        d.register(Commands.literal("home").executes(c -> home(c, EssentialsLogic.DEFAULT_HOME))
                .then(Commands.argument("name", StringArgumentType.greedyString()).suggests((c, b) -> SharedSuggestionProvider.suggest(names(c), b)).executes(c -> home(c, StringArgumentType.getString(c, "name")))));
        d.register(Commands.literal("delhome")
                .then(Commands.argument("name", StringArgumentType.greedyString()).suggests((c, b) -> SharedSuggestionProvider.suggest(names(c), b)).executes(c -> delHome(c, StringArgumentType.getString(c, "name")))));
        d.register(Commands.literal("homes").executes(EssentialsCommands::homes));
        d.register(Commands.literal("back").executes(c -> report(c, EssentialsLogic.goBack(player(c)), "commands.theoria.back", "")));
        d.register(Commands.literal("tpa").then(Commands.argument("player", EntityArgument.player()).executes(c -> request(c, false))));
        d.register(Commands.literal("tpahere").then(Commands.argument("player", EntityArgument.player()).executes(c -> request(c, true))));
        d.register(Commands.literal("tpaccept").executes(c -> report(c, EssentialsLogic.accept(player(c)), "commands.theoria.tpa.accept", "")));
        d.register(Commands.literal("tpdeny").executes(c -> report(c, EssentialsLogic.deny(player(c)), "commands.theoria.tpa.deny", "")));
        d.register(Commands.literal("nick").executes(EssentialsCommands::showNick)
                .then(Commands.argument("name", StringArgumentType.greedyString()).executes(c -> nick(c, StringArgumentType.getString(c, "name")))));
        d.register(Commands.literal("unnick").executes(c -> nick(c, "")));
        d.register(Commands.literal("realname").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
            ServerPlayer target = EntityArgument.getPlayer(c, "player");
            c.getSource().sendSuccess(() -> Component.translatable("commands.theoria.nick.real", target.getGameProfile().name(), Nicknames.accountName(target)), false);
            return 1;
        })));
        d.register(Commands.literal("tpcancel").executes(c -> report(c, EssentialsLogic.cancel(player(c)), "commands.theoria.tpa.cancel", "")));
    }

    private static ServerPlayer player(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return c.getSource().getPlayerOrException();
    }

    private static Iterable<String> names(CommandContext<CommandSourceStack> c) {
        try {
            return EssentialsLogic.homeNames(player(c));
        } catch (CommandSyntaxException e) {
            return java.util.List.of();
        }
    }

    private static int setHome(CommandContext<CommandSourceStack> c, String name) throws CommandSyntaxException {
        return report(c, EssentialsLogic.setHome(player(c), name), "commands.theoria.home.set", name);
    }

    private static int home(CommandContext<CommandSourceStack> c, String name) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        // `/home` with no name: the home called "home", else the only home there is
        if (name.equals(EssentialsLogic.DEFAULT_HOME) && !EssentialsModule.of(p).homes().containsKey(name) && EssentialsModule.of(p).homes().size() == 1) name = EssentialsLogic.homeNames(p).get(0);
        return report(c, EssentialsLogic.goHome(p, name), "commands.theoria.home.go", name);
    }

    private static int delHome(CommandContext<CommandSourceStack> c, String name) throws CommandSyntaxException {
        return report(c, EssentialsLogic.deleteHome(player(c), name), "commands.theoria.home.del", name);
    }

    /** Stores the choice and says what to do for it to take effect: leave the world / the server and join again. */
    private static int nick(CommandContext<CommandSourceStack> c, String name) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        EssentialsLogic.Result result = Nicknames.choose(p, name);
        if (result != EssentialsLogic.Result.OK) return fail(c, result, name);
        String now = p.getGameProfile().name(), next = name.isEmpty() ? Nicknames.accountName(p) : name;
        String how = Nicknames.isHostPath(p) ? "commands.theoria.nick.rejoin_world" : "commands.theoria.nick.rejoin_server";
        if (name.isEmpty()) c.getSource().sendSuccess(() -> Component.translatable("commands.theoria.nick.reset").append(" ").append(Component.translatable(how)), false);
        else if (next.equals(now)) c.getSource().sendSuccess(() -> Component.translatable("commands.theoria.nick.already", next), false);
        else c.getSource().sendSuccess(() -> Component.translatable("commands.theoria.nick.set", next).append(" ").append(Component.translatable(how).withStyle(net.minecraft.ChatFormatting.YELLOW)), false);
        return 1;
    }

    private static int showNick(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        String now = p.getGameProfile().name(), chosen = Nicknames.chosen(p);
        c.getSource().sendSuccess(() -> chosen.isEmpty() ? Component.translatable("commands.theoria.nick.none", now) : Component.translatable("commands.theoria.nick.show", now, chosen), false);
        return 1;
    }

    private static int homes(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        var list = EssentialsLogic.homeNames(player(c));
        if (list.isEmpty()) c.getSource().sendSuccess(() -> Component.translatable("commands.theoria.home.list.empty"), false);
        else c.getSource().sendSuccess(() -> Component.translatable("commands.theoria.home.list", list.size(), dev.theoria.core.TheoriaConfig.homeLimit(), String.join(", ", list)), false);
        return list.size();
    }

    private static int request(CommandContext<CommandSourceStack> c, boolean here) throws CommandSyntaxException {
        ServerPlayer sender = player(c);
        ServerPlayer target = EntityArgument.getPlayer(c, "player");
        EssentialsLogic.Result r = EssentialsLogic.request(sender, target, here);
        if (r == EssentialsLogic.Result.OK) {
            target.sendSystemMessage(here ? Component.translatable("commands.theoria.tpa.incoming_here", sender.getDisplayName())
                    : Component.translatable("commands.theoria.tpa.incoming", sender.getDisplayName()));
            c.getSource().sendSuccess(() -> Component.translatable("commands.theoria.tpa.sent", target.getGameProfile().name()), false);
            return 1;
        }
        return fail(c, r, target.getGameProfile().name());
    }

    /** One answer line: success text = lang key {@code success} (written in full so tools/check_data.py sees the use), failure text {@code commands.theoria.error.<result>}. */
    private static int report(CommandContext<CommandSourceStack> c, EssentialsLogic.Result result, String success, String arg) {
        if (result == EssentialsLogic.Result.OK) {
            c.getSource().sendSuccess(() -> Component.translatable(success, arg), false);
            return 1;
        }
        return fail(c, result, arg);
    }

    private static int fail(CommandContext<CommandSourceStack> c, EssentialsLogic.Result result, String arg) {
        c.getSource().sendFailure(Component.translatable("commands.theoria.error." + result.name().toLowerCase(java.util.Locale.ROOT), arg,
                dev.theoria.core.TheoriaConfig.homeLimit(), dev.theoria.core.TheoriaConfig.teleportCooldownSeconds()));
        return 0;
    }
}
