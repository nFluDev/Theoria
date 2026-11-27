package dev.theoria.essentials;

import com.mojang.serialization.JsonOps;
import dev.theoria.core.check.Checks;

/** Area "essentials" of {@code /theoria test}: the commands are registered for everyone, and the saved format round-trips. Teleporting itself is the {@code essentials_*} GameTests. */
final class EssentialsChecks {
    private EssentialsChecks() {}

    static void init() {
        Checks.register("essentials", "commands", source -> {
            var root = source.getServer().getCommands().getDispatcher().getRoot();
            for (String name : EssentialsCommands.NAMES) {
                var node = root.getChild(name);
                Checks.require(node != null, "/" + name + " is not registered");
                Checks.require(node.getRequirement().test(source.withPermission(net.minecraft.server.permissions.PermissionSet.NO_PERMISSIONS)), "/" + name + " must not need operator rights");
            }
            return EssentialsCommands.NAMES.length + " commands registered, none needs operator rights";
        });
        Checks.register("essentials", "format", source -> {
            Homes homes = Homes.NONE.withHome("base", new Home("minecraft:overworld", 1.5, 64.0, -3.25, 90.0F, 10.0F)).withHome("mine", new Home("minecraft:the_nether", 8, 40, 8, 0, 0))
                    .withBack(new Home("minecraft:overworld", 0, 70, 0, 0, 0));
            var json = Homes.CODEC.codec().encodeStart(JsonOps.INSTANCE, homes).getOrThrow();
            Homes back = Homes.CODEC.codec().parse(JsonOps.INSTANCE, json).getOrThrow();
            Checks.require(back.equals(homes), "the homes attachment must survive a save/load round trip: " + back + " vs " + homes);
            Checks.require(EssentialsLogic.validName("base_1") && EssentialsLogic.validName("köy") && !EssentialsLogic.validName("a b") && !EssentialsLogic.validName(""), "home names are [A-Za-z0-9_-]");
            return "2 homes + back round-trip through the saved format; name rules hold";
        });
    }
}
