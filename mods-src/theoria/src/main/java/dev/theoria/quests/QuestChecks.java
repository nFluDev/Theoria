package dev.theoria.quests;

import dev.theoria.core.check.Checks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;

/** {@code /theoria test quests}: safe in a live world (reads registries, creates nothing). The generator checks the tree; this checks it against the game. */
final class QuestChecks {
    private QuestChecks() {}

    static void init() {
        Checks.register("quests", "table", s -> {
            QuestData.Table t = QuestData.table();
            int refs = 0;
            for (QuestData.Quest q : t.quests()) {
                Checks.require(item(q.icon()), q.id() + ": icon item missing " + q.icon());
                for (String r : q.requires()) Checks.require(t.byId().containsKey(r), q.id() + ": unknown prerequisite " + r);
                for (String i : q.task().type() == QuestData.TaskType.ITEM ? q.task().items() : java.util.List.<String>of()) {
                    Checks.require(item(i), q.id() + ": task item missing " + i);
                    refs++;
                }
                if (q.task().type() == QuestData.TaskType.TAG) {
                    Checks.require(BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, Identifier.parse(q.task().tag()))).isPresent(), q.id() + ": tag missing " + q.task().tag());
                }
                if (q.task().type() == QuestData.TaskType.KILL) {
                    Checks.require(BuiltInRegistries.ENTITY_TYPE.containsKey(Identifier.parse(q.task().entity())), q.id() + ": entity missing " + q.task().entity());
                }
                if (q.task().type() == QuestData.TaskType.VISIT && !q.task().where().equals("dimension")) {
                    var registry = s.getServer().registryAccess().lookupOrThrow(q.task().where().equals("biome") ? Registries.BIOME : Registries.STRUCTURE);
                    for (String place : q.task().items()) Checks.require(registry.containsKey(Identifier.parse(place)), q.id() + ": " + q.task().where() + " missing " + place);
                }
                for (QuestData.Reward r : q.reward()) Checks.require(item(r.item()) && r.count() > 0 && r.count() <= 64, q.id() + ": bad reward " + r);
                Checks.require(t.chapters().stream().anyMatch(c -> c.id().equals(q.chapter())), q.id() + ": unknown chapter " + q.chapter());
            }
            return t.quests().size() + " quests in " + t.chapters().size() + " chapters; " + refs + " task items, every icon/item/tag/entity resolves";
        });
    }

    private static boolean item(String id) {
        return BuiltInRegistries.ITEM.containsKey(Identifier.parse(id));
    }
}
