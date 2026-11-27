package dev.theoria.quests;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The quest book table, {@code theoria/quests.json} in the jar (generator/quests.py — content is data, this class only reads it). */
public final class QuestData {
    private static final String RESOURCE = "/theoria/quests.json";

    public enum TaskType { ITEM, TAG, CATALYZED, KILL, LEVEL, SPENT, VISIT }

    /**
     * {@code items}: any of them counts (ITEM: item ids; VISIT: biome / structure / dimension ids, by {@code where}); {@code tag}: an item tag id (TAG);
     * {@code entity}: an entity type id (KILL). {@code count}: how many (LEVEL: the skill level; SPENT: skill points spent).
     */
    public record Task(TaskType type, List<String> items, String tag, String entity, String where, int count) {}

    public record Reward(String item, int count) {}

    /** {@code x}, {@code y}: the quest's cell on its chapter's map (generator/quests.py lays the tree out). */
    public record Quest(String id, String chapter, String icon, Task task, List<String> requires, List<Reward> reward, int x, int y) {
        public String titleKey() {
            return "quest.theoria." + id + ".title";
        }

        public String descKey() {
            return "quest.theoria." + id + ".desc";
        }
    }

    public record Chapter(String id, String icon) {
        public String nameKey() {
            return "quest.theoria.chapter." + id;
        }
    }

    public record Table(List<Chapter> chapters, List<Quest> quests, Map<String, Quest> byId) {}

    private static Table table;

    private QuestData() {}

    public static Table table() {
        if (table == null) table = load();
        return table;
    }

    private static Table load() {
        try (InputStream in = QuestData.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException("Missing jar resource " + RESOURCE + " (python3 -I generator/quests.py)");
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            List<Chapter> chapters = new ArrayList<>();
            for (JsonElement e : root.getAsJsonArray("chapters")) {
                JsonObject c = e.getAsJsonObject();
                chapters.add(new Chapter(c.get("id").getAsString(), c.get("icon").getAsString()));
            }
            List<Quest> quests = new ArrayList<>();
            Map<String, Quest> byId = new LinkedHashMap<>();
            for (JsonElement e : root.getAsJsonArray("quests")) {
                JsonObject q = e.getAsJsonObject();
                JsonObject t = q.getAsJsonObject("task");
                List<String> items = new ArrayList<>();
                if (t.has("items")) t.getAsJsonArray("items").forEach(i -> items.add(i.getAsString()));
                Task task = new Task(TaskType.valueOf(t.get("type").getAsString().toUpperCase(java.util.Locale.ROOT)), List.copyOf(items),
                        t.has("tag") ? t.get("tag").getAsString() : null, t.has("entity") ? t.get("entity").getAsString() : null, t.has("where") ? t.get("where").getAsString() : null, t.has("count") ? t.get("count").getAsInt() : 1);
                List<String> requires = new ArrayList<>();
                q.getAsJsonArray("requires").forEach(r -> requires.add(r.getAsString()));
                List<Reward> reward = new ArrayList<>();
                for (JsonElement r : q.getAsJsonArray("reward")) reward.add(new Reward(r.getAsJsonObject().get("item").getAsString(), r.getAsJsonObject().get("count").getAsInt()));
                Quest quest = new Quest(q.get("id").getAsString(), q.get("chapter").getAsString(), q.get("icon").getAsString(), task, List.copyOf(requires), List.copyOf(reward), q.get("x").getAsInt(), q.get("y").getAsInt());
                quests.add(quest);
                byId.put(quest.id(), quest);
            }
            return new Table(List.copyOf(chapters), List.copyOf(quests), Map.copyOf(byId));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot read " + RESOURCE, e);
        }
    }
}
