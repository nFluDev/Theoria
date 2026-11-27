package dev.theoria.quests.client;

import dev.theoria.quests.QuestData;
import dev.theoria.quests.QuestLogic;
import dev.theoria.quests.QuestProgress;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Shared look of the quest book: colours, quest states and the texts / icons of a task. */
final class QuestStyle {
    static final int PANEL = 0xF0141420, PANEL_LIGHT = 0xF01E1E2E, EDGE = 0xFF4A4A62, EDGE_LIGHT = 0xFF6E6E8C;
    static final int WHITE = 0xFFFFFFFF, TEXT = 0xFFD8D8E4, GREY = 0xFF9A9AAC, GOLD = 0xFFFFD75A;
    static final int READY = 0xFF55FF7A, CLAIMED = 0xFF3E8E55, AVAILABLE = 0xFFFFD75A, LOCKED = 0xFF55556A;

    enum State { READY, CLAIMED, AVAILABLE, LOCKED }

    private QuestStyle() {}

    static State state(QuestData.Quest q, QuestProgress p) {
        if (p.isDone(q.id())) return p.isClaimable(q.id()) ? State.READY : State.CLAIMED;
        return QuestLogic.available(q, p) ? State.AVAILABLE : State.LOCKED;
    }

    static int colour(State state) {
        return switch (state) {
            case READY -> READY;
            case CLAIMED -> CLAIMED;
            case AVAILABLE -> AVAILABLE;
            case LOCKED -> LOCKED;
        };
    }

    static Component label(State state) {
        return switch (state) {
            case READY -> Component.translatable("quest.theoria.ui.ready");
            case CLAIMED -> Component.translatable("quest.theoria.ui.claimed");
            case AVAILABLE -> Component.translatable("quest.theoria.ui.available");
            case LOCKED -> Component.translatable("quest.theoria.ui.locked");
        };
    }

    static ItemStack stack(String id) {
        Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
        return item == null || item == Items.AIR ? new ItemStack(Items.BARRIER) : new ItemStack(item);
    }

    static ItemStack taskIcon(QuestData.Quest q) {
        return switch (q.task().type()) {
            case ITEM -> stack(q.task().items().getFirst());
            case TAG -> BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, Identifier.parse(q.task().tag())))
                    .flatMap(set -> set.stream().findFirst()).map(h -> new ItemStack(h.value())).orElse(ItemStack.EMPTY);
            case CATALYZED, KILL, LEVEL, SPENT, VISIT -> stack(q.icon());
        };
    }

    static Component taskText(QuestData.Quest q) {
        QuestData.Task t = q.task();
        return switch (t.type()) {
            case ITEM -> t.items().size() == 1 ? stack(t.items().getFirst()).getHoverName()
                    : Component.translatable("quest.theoria.ui.any_of", stack(t.items().getFirst()).getHoverName().getString() + " …");
            case TAG -> Component.translatableWithFallback("quest.theoria.ui.tag." + t.tag().replace(':', '.'), "#" + t.tag());
            case CATALYZED -> Component.translatable("quest.theoria.ui.catalyzed");
            case KILL -> Component.translatable("quest.theoria.ui.kill", BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(t.entity())).getDescription());
            case LEVEL -> Component.translatable("quest.theoria.ui.level", t.count());
            case SPENT -> Component.translatable("quest.theoria.ui.spent", t.count());
            case VISIT -> Component.translatable("quest.theoria.ui.visit", Component.translatable(q.titleKey()));
        };
    }
}
