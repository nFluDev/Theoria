package dev.theoria.balance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Damage-reduction constants (docs/06 §6). Loaded from {@code data/theoria/balance/combat/default.json}, which {@code tools/balance/tiers.py} generates from
 * data/balance/combat.csv — never edit the numbers here or in the JSON.
 */
public record CombatParams(double armorVanillaPoints, double armorPointValue, double armorCap, double tieredHitCap, double enchScale) {
    private static final Codec<Double> POSITIVE = Codec.doubleRange(1.0e-9, 1.0e9);
    private static final Codec<Double> FRACTION = Codec.doubleRange(1.0e-9, 1.0);

    public static final Codec<CombatParams> CODEC = RecordCodecBuilder.create(i -> i.group(
            POSITIVE.fieldOf("armor_vanilla_points").forGetter(CombatParams::armorVanillaPoints),
            POSITIVE.fieldOf("armor_point_value").forGetter(CombatParams::armorPointValue),
            FRACTION.fieldOf("armor_cap").forGetter(CombatParams::armorCap),
            FRACTION.fieldOf("tiered_hit_cap").forGetter(CombatParams::tieredHitCap),
            FRACTION.fieldOf("ench_scale").forGetter(CombatParams::enchScale)).apply(i, CombatParams::new));
}
