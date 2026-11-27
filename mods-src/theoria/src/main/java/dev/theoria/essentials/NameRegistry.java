package dev.theoria.essentials;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.theoria.Theoria;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * The server's name book (world saved data): for every player who has joined, their account name and, when chosen, the name they play under. One name belongs to one
 * player: nobody can take another's account name or chosen name, and an account that really is called what someone else chose wins it back by joining.
 */
public final class NameRegistry extends SavedData {
    /** {@code chosen}: "" = plays under the account name. */
    public record Entry(String account, String chosen) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("account").forGetter(Entry::account),
                Codec.STRING.optionalFieldOf("chosen", "").forGetter(Entry::chosen)).apply(i, Entry::new));

        public String playedAs() {
            return chosen.isEmpty() ? account : chosen;
        }
    }

    private static final Codec<NameRegistry> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Entry.CODEC).fieldOf("players").codec()
            .xmap(NameRegistry::new, r -> r.players);
    public static final SavedDataType<NameRegistry> TYPE = new SavedDataType<>(Theoria.id("names"), NameRegistry::new, CODEC);

    private final Map<UUID, Entry> players;

    public NameRegistry() {
        this(Map.of());
    }

    private NameRegistry(Map<UUID, Entry> players) {
        this.players = new HashMap<>(players);
    }

    public Entry get(UUID id) {
        return players.get(id);
    }

    /** Is {@code name} someone else's (their account name or their chosen one)? */
    public boolean takenByOther(UUID id, String name) {
        return players.entrySet().stream().anyMatch(e -> !e.getKey().equals(id)
                && (e.getValue().account().equalsIgnoreCase(name) || e.getValue().chosen().equalsIgnoreCase(name)));
    }

    /** Chooses ({@code ""} = drops) the name of a player this book knows. */
    public void choose(UUID id, String account, String chosen) {
        players.put(id, new Entry(account, chosen));
        setDirty();
    }

    /**
     * A player is joining under the account name {@code account}: remembers it, and takes the name away from anyone who had chosen it (the account's owner wins).
     * @return the name to play under, and the ids that lost their chosen name
     */
    public Joined join(UUID id, String account) {
        List<UUID> lost = new ArrayList<>();
        for (var e : players.entrySet()) {
            if (!e.getKey().equals(id) && e.getValue().chosen().equalsIgnoreCase(account)) lost.add(e.getKey());
        }
        for (UUID other : lost) players.put(other, new Entry(players.get(other).account(), ""));
        Entry before = players.get(id);
        Entry now = new Entry(account, before == null ? "" : before.chosen());
        if (!now.equals(before)) players.put(id, now);
        if (!now.equals(before) || !lost.isEmpty()) setDirty();
        return new Joined(now.playedAs(), lost);
    }

    public record Joined(String playedAs, List<UUID> lostTheirName) {}
}
