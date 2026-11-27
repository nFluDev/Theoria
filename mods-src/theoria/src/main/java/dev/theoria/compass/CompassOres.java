package dev.theoria.compass;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** What one compass has learned: the identified ore ids and the one it is looking for ({@code ""} = none). */
public record CompassOres(List<String> known, String selected) {
    public static final CompassOres NONE = new CompassOres(List.of(), "");
    public static final Codec<CompassOres> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().fieldOf("known").forGetter(CompassOres::known),
            Codec.STRING.optionalFieldOf("selected", "").forGetter(CompassOres::selected)).apply(i, CompassOres::new));
    public static final StreamCodec<ByteBuf, CompassOres> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), CompassOres::known, ByteBufCodecs.STRING_UTF8, CompassOres::selected, CompassOres::new);

    public CompassOres {
        known = List.copyOf(known);
    }

    public boolean knows(String ore) {
        return known.contains(ore);
    }

    /** Learns (if needed) and selects {@code ore}. */
    public CompassOres choose(String ore) {
        if (knows(ore)) return new CompassOres(known, ore);
        List<String> more = new ArrayList<>(known);
        more.add(ore);
        return new CompassOres(more, ore);
    }
}
