package dev.theoria.compass;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/** The ore table of the compass, {@code theoria/compass.json} in the jar (generator/compass.py ← data/compass.csv). */
public final class CompassData {
    private static final String RESOURCE = "/theoria/compass.json";

    /** One ore: the sample it is identified with, how many, the horizontal search radius and the blocks that count. Blocks and item resolve lazily (after registration). */
    public record Ore(String id, String sample, int count, int range, List<String> blocks) {
        public String nameKey() {
            return "compass.theoria.ore." + id;
        }

        public Item sampleItem() {
            return BuiltInRegistries.ITEM.getValue(Identifier.parse(sample));
        }

        public List<Block> blockTypes() {
            return blocks.stream().map(b -> BuiltInRegistries.BLOCK.getValue(Identifier.parse(b))).toList();
        }
    }

    public record Table(int updateTicks, List<Ore> ores) {}

    private static Table table;

    private CompassData() {}

    public static synchronized Table table() {
        if (table == null) table = load();
        return table;
    }

    public static @Nullable Ore byId(String id) {
        return table().ores().stream().filter(o -> o.id().equals(id)).findFirst().orElse(null);
    }

    private static Table load() {
        try (InputStream in = CompassData.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException("missing " + RESOURCE + " (python3 -I generator/compass.py)");
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            List<Ore> ores = new ArrayList<>();
            for (var element : root.getAsJsonArray("ores")) {
                JsonObject o = element.getAsJsonObject();
                List<String> blocks = new ArrayList<>();
                o.getAsJsonArray("blocks").forEach(b -> blocks.add(b.getAsString()));
                ores.add(new Ore(o.get("id").getAsString(), o.get("sample").getAsString(), o.get("count").getAsInt(), o.get("range").getAsInt(), List.copyOf(blocks)));
            }
            return new Table(root.get("update_ticks").getAsInt(), List.copyOf(ores));
        } catch (IOException e) {
            throw new IllegalStateException("cannot read " + RESOURCE, e);
        }
    }
}
