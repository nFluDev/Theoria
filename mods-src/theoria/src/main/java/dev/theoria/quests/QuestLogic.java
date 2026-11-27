package dev.theoria.quests;

import dev.theoria.catalyst.Catalysts;
import dev.theoria.stats.PlayerStats;
import dev.theoria.stats.StatsModule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Quest rules (the GameTests drive these): what is available, what is satisfied, completing and claiming. The server alone decides. Completion is automatic; the
 * reward waits until the player claims it in the book ({@link #claim}).
 */
public final class QuestLogic {
    private QuestLogic() {}

    public static boolean available(QuestData.Quest q, QuestProgress p) {
        if (p.isDone(q.id())) return false;
        for (String r : q.requires()) if (!p.isDone(r)) return false;
        return true;
    }

    /** One look at the player's inventory, shared by every item task of the same pass (instead of one scan per quest). */
    public static final class Snapshot {
        private final Map<String, Integer> byId = new HashMap<>();
        private final List<ItemStack> stacks = new ArrayList<>();
        private boolean catalyzed;

        public static Snapshot of(Player player) {
            Snapshot s = new Snapshot();
            var inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (stack.isEmpty()) continue;
                s.stacks.add(stack);
                s.byId.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), Integer::sum);
                if (!Catalysts.of(stack).isEmpty()) s.catalyzed = true;
            }
            return s;
        }

        private int count(List<String> ids) {
            int n = 0;
            for (String id : ids) n += byId.getOrDefault(id, 0);
            return n;
        }

        private int count(TagKey<Item> tag) {
            int n = 0;
            for (ItemStack s : stacks) if (s.is(tag)) n += s.getCount();
            return n;
        }
    }

    /** How far the task is: [have, need] (have is capped at need). Works on both sides (the screen shows it); a VISIT task is only known to the server, and once done. */
    public static int[] progress(Player player, QuestData.Quest q, QuestProgress p, Snapshot inv) {
        QuestData.Task t = q.task();
        int have = p.isDone(q.id()) ? t.count() : switch (t.type()) {
            case ITEM -> inv.count(t.items());
            case TAG -> inv.count(TagKey.create(Registries.ITEM, Identifier.parse(t.tag())));
            case CATALYZED -> inv.catalyzed ? 1 : 0;
            case KILL -> p.kills(t.entity());
            case LEVEL -> stats(player).level();
            case SPENT -> stats(player).spent();
            case VISIT -> player instanceof ServerPlayer server && QuestPlaces.isAt(server, t) ? 1 : 0;
        };
        return new int[] {Math.min(have, t.count()), t.count()};
    }

    private static PlayerStats stats(Player player) {
        return StatsModule.of(player);
    }

    /**
     * Completes every available + satisfied quest, repeating until nothing changes (a chain the player already holds the items for completes in one go).
     * @return the quests completed now, in order
     */
    public static List<QuestData.Quest> evaluate(ServerPlayer player) {
        List<QuestData.Quest> completed = new ArrayList<>();
        QuestProgress p = QuestModule.of(player);
        List<QuestData.Quest> open = new ArrayList<>();
        for (QuestData.Quest q : QuestData.table().quests()) if (!p.isDone(q.id())) open.add(q);
        if (open.isEmpty()) return completed;
        Snapshot inv = Snapshot.of(player);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (var it = open.iterator(); it.hasNext(); ) {
                QuestData.Quest q = it.next();
                if (!available(q, p)) continue;
                int[] pr = progress(player, q, p, inv);
                if (pr[0] < pr[1]) continue;
                p = p.withDone(q.id());
                completed.add(q);
                it.remove();
                changed = true;
            }
        }
        if (!completed.isEmpty()) {
            player.setData(QuestModule.PROGRESS, p);
            for (QuestData.Quest q : completed) player.sendSystemMessage(Component.translatable("quest.theoria.ui.completed_claim", Component.translatable(q.titleKey())).withStyle(ChatFormatting.GOLD));
            player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.4F, 1.4F);
        }
        return completed;
    }

    /** Gives the rewards of one completed quest ({@code id}), or of every waiting one ({@code ""}). Each reward is given exactly once. @return how many quests paid out */
    public static int claim(ServerPlayer player, String id) {
        QuestProgress p = QuestModule.of(player);
        int paid = 0;
        for (QuestData.Quest q : QuestData.table().quests()) {
            if (!(id.isEmpty() || id.equals(q.id())) || !p.isClaimable(q.id())) continue;
            p = p.withClaimed(q.id());
            player.setData(QuestModule.PROGRESS, p); // booked before the items are handed out
            for (QuestData.Reward r : q.reward()) {
                ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(r.item())), r.count());
                if (!player.getInventory().add(stack) && !stack.isEmpty()) player.spawnAtLocation(player.level(), stack);
            }
            paid++;
        }
        if (paid > 0) player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5F, 1.2F);
        return paid;
    }

    /** A kill by this player: counted only for entity types some KILL quest asks for (the attachment stays small). */
    public static void onKill(ServerPlayer player, String entityType) {
        for (QuestData.Quest q : QuestData.table().quests()) {
            if (q.task().type() == QuestData.TaskType.KILL && entityType.equals(q.task().entity())) {
                player.setData(QuestModule.PROGRESS, QuestModule.of(player).withKill(entityType));
                return;
            }
        }
    }
}
