package dev.theoria.essentials;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/** The {@code theoria:homes} attachment: named homes and the position {@code /back} returns to. Immutable; every change builds a new one. */
public record Homes(Map<String, Home> homes, @Nullable Home back) {
    public static final Homes NONE = new Homes(Map.of(), null);
    public static final MapCodec<Homes> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Home.CODEC).optionalFieldOf("homes", Map.of()).forGetter(Homes::homes),
            Home.CODEC.optionalFieldOf("back").forGetter(h -> java.util.Optional.ofNullable(h.back()))).apply(i, (homes, back) -> new Homes(homes, back.orElse(null))));

    public Homes withHome(String name, Home home) {
        Map<String, Home> next = new TreeMap<>(homes);
        next.put(name, home);
        return new Homes(Map.copyOf(next), back);
    }

    public Homes withoutHome(String name) {
        Map<String, Home> next = new TreeMap<>(homes);
        next.remove(name);
        return new Homes(Map.copyOf(next), back);
    }

    public Homes withBack(Home place) {
        return new Homes(homes, place);
    }
}
