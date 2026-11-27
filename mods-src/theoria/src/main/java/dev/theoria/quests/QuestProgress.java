package dev.theoria.quests;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** A player's quest book: completed quest ids, whose reward was claimed, and the kills counted for KILL tasks. Immutable; saved, kept on death, synced (the screen reads it). */
public record QuestProgress(Set<String> done, Set<String> claimed, Map<String, Integer> kills) {
    public static final QuestProgress NONE = new QuestProgress(Set.of(), Set.of(), Map.of());

    /** Saves from before rewards were claimed by hand have no {@code claimed}: their completed quests were already paid, so they count as claimed. */
    public static final MapCodec<QuestProgress> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.STRING.listOf().fieldOf("done").forGetter(p -> List.copyOf(p.done())),
            Codec.STRING.listOf().optionalFieldOf("claimed").forGetter(p -> Optional.of(List.copyOf(p.claimed()))),
            Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("kills").forGetter(QuestProgress::kills)
    ).apply(i, (done, claimed, kills) -> new QuestProgress(Set.copyOf(new HashSet<>(done)), Set.copyOf(new HashSet<>(claimed.orElse(done))), Map.copyOf(kills))));

    public static final StreamCodec<RegistryFriendlyByteBuf, QuestProgress> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), p -> List.copyOf(p.done()),
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), p -> List.copyOf(p.claimed()),
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), p -> new HashMap<>(p.kills()),
            (done, claimed, kills) -> new QuestProgress(Set.copyOf(done), Set.copyOf(claimed), Map.copyOf(kills)));

    public boolean isDone(String id) {
        return done.contains(id);
    }

    /** Completed and the reward still waiting. */
    public boolean isClaimable(String id) {
        return done.contains(id) && !claimed.contains(id);
    }

    public int kills(String entity) {
        return kills.getOrDefault(entity, 0);
    }

    public QuestProgress withDone(String id) {
        return new QuestProgress(plus(done, id), claimed, kills);
    }

    public QuestProgress withClaimed(String id) {
        return new QuestProgress(done, plus(claimed, id), kills);
    }

    public QuestProgress withKill(String entity) {
        Map<String, Integer> next = new HashMap<>(kills);
        next.merge(entity, 1, Integer::sum);
        return new QuestProgress(done, claimed, Map.copyOf(next));
    }

    private static Set<String> plus(Set<String> set, String id) {
        Set<String> next = new HashSet<>(set);
        next.add(id);
        return Set.copyOf(next);
    }
}
