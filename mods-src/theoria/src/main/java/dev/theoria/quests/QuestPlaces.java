package dev.theoria.quests;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Where the player is, for VISIT tasks: a biome, inside a structure's piece, or a dimension. */
final class QuestPlaces {
    private QuestPlaces() {}

    static boolean isAt(ServerPlayer player, QuestData.Task task) {
        ServerLevel level = player.level();
        var pos = player.blockPosition();
        return switch (task.where()) {
            case "dimension" -> task.items().contains(level.dimension().identifier().toString());
            case "biome" -> task.items().stream().anyMatch(id -> level.getBiome(pos).is(ResourceKey.create(Registries.BIOME, Identifier.parse(id))));
            case "structure" -> level.structureManager().getStructureWithPieceAt(pos,
                    structure -> structure.unwrapKey().map(key -> task.items().contains(key.identifier().toString())).orElse(false)).isValid();
            default -> false;
        };
    }
}
