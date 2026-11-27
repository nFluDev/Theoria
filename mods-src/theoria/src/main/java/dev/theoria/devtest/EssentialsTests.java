package dev.theoria.devtest;

import dev.theoria.essentials.EssentialsLogic;
import dev.theoria.essentials.Nicknames;
import dev.theoria.essentials.EssentialsLogic.Result;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Faz 13: homes, /back and teleport requests driven through the real logic with mock players (the commands are thin; {@code /theoria test essentials} checks their registration). */
final class EssentialsTests {
    private EssentialsTests() {}

    static void register(BiConsumer<String, Consumer<GameTestHelper>> add) {
        add.accept("essentials_checks", EssentialsTests::checks);
        add.accept("essentials_homes", EssentialsTests::homes);
        add.accept("essentials_tpa", EssentialsTests::tpa);
        add.accept("essentials_nick", EssentialsTests::nick);
    }

    private static void checks(GameTestHelper h) {
        Dev.Report r = new Dev.Report("essentials_checks");
        ServerPlayer player = FakePlayers.survival(h, "dev-essentials-checks");
        java.util.List<String> out = new java.util.ArrayList<>();
        int passed = DevGameTests.runCommand(h.getLevel().getServer(), player, "theoria test essentials", out);
        FakePlayers.remove(player);
        out.forEach(line -> r.line("out> %s", line));
        r.line("/theoria test essentials -> %d checks passed", passed);
        r.write();
        h.assertTrue(passed >= 2, "/theoria test essentials should pass >= 2 checks, got " + passed + " " + out);
        h.succeed();
    }

    private static void homes(GameTestHelper h) {
        ServerPlayer p = FakePlayers.survival(h, "dev-homes");
        p.teleportTo(10.5, 80.0, 10.5);
        h.assertTrue(EssentialsLogic.setHome(p, "base") == Result.OK, "set a home");
        p.teleportTo(40.5, 90.0, -5.5);
        h.assertTrue(EssentialsLogic.goHome(p, "nowhere") == Result.NO_SUCH_HOME, "unknown home is refused");
        Result go = EssentialsLogic.goHome(p, "base");
        h.assertTrue(go == Result.OK, "go home: " + go);
        Vec3 pos = p.position();
        h.assertTrue(Math.abs(pos.x - 10.5) < 0.01 && Math.abs(pos.y - 80.0) < 0.01 && Math.abs(pos.z - 10.5) < 0.01, "arrived at the home: " + pos);
        Result back = EssentialsLogic.goBack(p);
        h.assertTrue(back == Result.COOLDOWN, "a second teleport inside the cooldown is refused (non-operator): " + back);
        h.assertTrue(EssentialsLogic.setHome(p, "bad name") == Result.BAD_NAME, "names are validated");
        for (int i = 0; i < 4; i++) h.assertTrue(EssentialsLogic.setHome(p, "h" + i) == Result.OK, "home " + i);
        h.assertTrue(EssentialsLogic.setHome(p, "one_too_many") == Result.TOO_MANY_HOMES, "the home limit holds (5)");
        h.assertTrue(EssentialsLogic.setHome(p, "base") == Result.OK, "overwriting an existing home is allowed at the limit");
        h.assertTrue(EssentialsLogic.deleteHome(p, "h0") == Result.OK && EssentialsLogic.homeNames(p).size() == 4, "delete frees a slot");
        // through the real command parser: Turkish letters are part of a home name (brigadier's single-word argument would reject them)
        java.util.List<String> out = new java.util.ArrayList<>();
        DevGameTests.runCommand(h.getLevel().getServer(), p, "sethome köy_evi", out);
        h.assertTrue(EssentialsLogic.homeNames(p).contains("köy_evi"), "/sethome accepts Turkish letters: " + out);
        DevGameTests.runCommand(h.getLevel().getServer(), p, "delhome köy_evi", out);
        h.assertTrue(!EssentialsLogic.homeNames(p).contains("köy_evi"), "/delhome accepts the same name: " + out);
        h.succeed();
    }

    /** /nick through the real command: the choice is booked for the next join (applying it is the client scenario with a real login). */
    private static void nick(GameTestHelper h) {
        Dev.Report r = new Dev.Report("essentials_nick");
        ServerPlayer a = FakePlayers.survival(h, "dev_nick_a");
        ServerPlayer b = FakePlayers.survival(h, "dev_nick_b");
        var server = h.getLevel().getServer();
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            DevGameTests.runCommand(server, a, "nick Auren_test", out);
            h.assertTrue(Nicknames.chosen(a).equals("Auren_test"), "the choice is stored: '" + Nicknames.chosen(a) + "' " + out);
            h.assertTrue(a.getGameProfile().name().equals("dev_nick_a"), "nothing changes before the player joins again");
            h.assertTrue(Nicknames.choose(b, "auren_TEST") == Result.NAME_TAKEN, "another player's chosen name cannot be taken");
            h.assertTrue(Nicknames.choose(b, "no space") == Result.BAD_NICK && Nicknames.choose(b, "köy") == Result.BAD_NICK && Nicknames.choose(b, "ab") == Result.BAD_NICK, "names are validated");
            h.assertTrue(Nicknames.choose(b, "dev_nick_a") == Result.NAME_TAKEN, "another online player's name cannot be taken");

            var book = new dev.theoria.essentials.NameRegistry();
            java.util.UUID one = java.util.UUID.randomUUID(), two = java.util.UUID.randomUUID();
            h.assertTrue(book.join(one, "alice").playedAs().equals("alice"), "a new player plays under the account name");
            book.choose(one, "alice", "Herobrine");
            h.assertTrue(book.join(one, "alice").playedAs().equals("Herobrine") && book.takenByOther(two, "herobrine") && book.takenByOther(two, "Alice"), "chosen and account names are reserved");
            var joined = book.join(two, "Herobrine");
            h.assertTrue(joined.playedAs().equals("Herobrine") && joined.lostTheirName().equals(java.util.List.of(one)) && book.join(one, "alice").playedAs().equals("alice"),
                    "the account that really has the name takes it back");
            var codec = dev.theoria.essentials.NameRegistry.TYPE.codecFactory().create(null);
            var saved = codec.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, book).getOrThrow();
            h.assertTrue(codec.parse(com.mojang.serialization.JsonOps.INSTANCE, saved).getOrThrow().get(two).account().equals("Herobrine"), "the name book survives save/load");
            DevGameTests.runCommand(server, a, "unnick", out);
            h.assertTrue(Nicknames.chosen(a).isEmpty(), "/unnick drops the choice");
            r.line("out %s", out);
            r.write();
            h.succeed();
        } finally {
            FakePlayers.remove(a);
            FakePlayers.remove(b);
        }
    }

    private static void tpa(GameTestHelper h) {
        ServerPlayer a = FakePlayers.survival(h, "dev-tpa-a");
        ServerPlayer b = FakePlayers.survival(h, "dev-tpa-b");
        a.teleportTo(5.5, 80.0, 5.5);
        b.teleportTo(50.5, 80.0, 50.5);
        h.assertTrue(EssentialsLogic.request(a, a, false) == Result.SELF, "no request to yourself");
        h.assertTrue(EssentialsLogic.accept(b) == Result.NO_REQUEST, "nothing to accept yet");
        h.assertTrue(EssentialsLogic.request(a, b, false) == Result.OK, "request sent");
        Result accepted = EssentialsLogic.accept(b);
        h.assertTrue(accepted == Result.OK, "accepted: " + accepted);
        h.assertTrue(a.position().distanceTo(new Vec3(50.5, 80.0, 50.5)) < 0.5, "the sender went to the target: " + a.position());
        // a has just teleported: accepting a second request is refused by the cooldown and must NOT use the request up
        h.assertTrue(EssentialsLogic.request(a, b, false) == Result.OK, "second request sent");
        Result first = EssentialsLogic.accept(b), again = EssentialsLogic.accept(b);
        h.assertTrue(first == Result.COOLDOWN && again == Result.COOLDOWN, "a request refused by the cooldown stays open: " + first + ", " + again);
        h.assertTrue(EssentialsLogic.request(a, b, true) == Result.OK && EssentialsLogic.deny(b) == Result.OK && EssentialsLogic.accept(b) == Result.NO_REQUEST, "deny drops the request");
        h.assertTrue(EssentialsLogic.request(a, b, true) == Result.OK && EssentialsLogic.cancel(a) == Result.OK && EssentialsLogic.accept(b) == Result.NO_REQUEST, "the sender can cancel");
        h.succeed();
    }
}
