package dev.theoria.devtest.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Items;

/**
 * Unattended name-change scenario across real logins ({@code ./gradlew runDevClient -PdevClient=name -PdevNameStep=<step>}): {@code set} types {@code /nick Auren};
 * the next launch with {@code verify} must be playing as Auren — same UUID, still the world's owner, {@code /give Auren} works — then types {@code /unnick};
 * a launch with {@code back} must be the account name again. {@code -PdevNameViaServer=true} sends the host down the dedicated-server / LAN-guest path.
 * Results: build/dev-out/client_name.txt.
 */
final class NameScenario {
    private static final String WANTED = "Auren";
    private static int phase, start, strings;
    private static boolean failed;

    private NameScenario() {}

    private static void check(boolean ok, String what) {
        DevClient.REPORT.line("%s %s", ok ? "ok  " : "FAIL", what);
        if (!ok) failed = true;
    }

    static void tick(Minecraft mc, int t) {
        if (mc.player == null || mc.level == null || t < 60) return;
        String step = System.getProperty("theoria.dev.nameStep", "back");
        var server = mc.getSingleplayerServer();
        var sp = server.getPlayerList().getPlayers().getFirst();
        String account = mc.getUser().getName();
        if (phase == 0) {
            boolean renamed = step.equals("verify");
            DevClient.REPORT.line("     step %s (via server: %s): server player '%s', client user '%s', client player '%s'", step, Boolean.getBoolean("theoria.dev.hostNameViaServer"),
                    sp.getGameProfile().name(), account, mc.player.getGameProfile().name());
            check(sp.getGameProfile().name().equals(renamed ? WANTED : "Dev"), "playing as " + (renamed ? WANTED : "Dev"));
            check(sp.getUUID().equals(mc.getUser().getProfileId()), "same UUID as the account");
            check(server.isSingleplayerOwner(sp.nameAndId()), "still the world's owner");
            strings = mc.player.getInventory().countItem(Items.STRING);
            if (step.equals("set")) mc.player.connection.sendCommand("nick " + WANTED);
            if (step.equals("verify")) mc.player.connection.sendCommand("give " + WANTED + " minecraft:string 2");
            phase = 1;
            start = t;
        } else if (phase == 1 && t - start >= 40) {
            if (step.equals("set")) check(sp.getGameProfile().name().equals("Dev"), "/nick changes nothing before joining again");
            if (step.equals("verify")) {
                check(mc.player.getInventory().countItem(Items.STRING) == strings + 2, "/give " + WANTED + " reached the player");
                mc.player.connection.sendCommand("unnick");
            }
            phase = 2;
            start = t;
        } else if (phase == 2 && t - start >= 20) {
            DevClient.REPORT.line("RESULT %s", failed ? "FAIL" : "PASS");
            DevClient.REPORT.write();
            phase = 3;
            mc.stop();
        }
    }
}
