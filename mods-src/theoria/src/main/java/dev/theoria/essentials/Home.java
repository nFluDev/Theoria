package dev.theoria.essentials;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** A saved place: dimension id, position and facing. Used for named homes and for the "back" position. */
public record Home(String dimension, double x, double y, double z, float yaw, float pitch) {
    public static final Codec<Home> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("dim").forGetter(Home::dimension), Codec.DOUBLE.fieldOf("x").forGetter(Home::x), Codec.DOUBLE.fieldOf("y").forGetter(Home::y),
            Codec.DOUBLE.fieldOf("z").forGetter(Home::z), Codec.FLOAT.optionalFieldOf("yaw", 0.0F).forGetter(Home::yaw),
            Codec.FLOAT.optionalFieldOf("pitch", 0.0F).forGetter(Home::pitch)).apply(i, Home::new));

    /** Where the player stands right now. */
    public static Home of(ServerPlayer player) {
        return new Home(player.level().dimension().identifier().toString(), player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
    }

    /** The level this place is in, or null when that dimension no longer exists. */
    public @Nullable ServerLevel level(MinecraftServer server) {
        Identifier id = Identifier.tryParse(dimension);
        return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    /** Teleports the player here; false when the dimension is gone. */
    public boolean teleport(ServerPlayer player) {
        ServerLevel level = level(player.level().getServer());
        if (level == null) return false;
        return player.teleportTo(level, x, y, z, Set.of(), yaw, pitch, true);
    }

    public static ResourceKey<Level> keyOf(String dimension) {
        return ResourceKey.create(Registries.DIMENSION, Identifier.parse(dimension));
    }
}
