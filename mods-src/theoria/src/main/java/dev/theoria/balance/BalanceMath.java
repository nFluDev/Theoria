package dev.theoria.balance;

/** The balance formulas as pure functions. Mirror of tools/balance/tiers.py ({@code dr}); {@code sim_cases.csv} keeps them in step. */
public final class BalanceMath {
    private BalanceMath() {}

    /**
     * Share of a hit that armor removes, before the weapon's {@code armor_effectiveness} step (docs/06 §6): vanilla's own formula, carried on past vanilla's cap.
     * Effective points = {@code max(A / 5, A - H / (2 + T / 4))}; up to vanilla's 20 the share is {@code points / 25} exactly as in vanilla (80 % at 20), beyond it
     * the damage that gets through shrinks in inverse proportion to the points (40 points let through half of what 20 do).
     *
     * @param armor     {@code LivingEntity#getArmorValue()} (already rounded down)
     * @param toughness the {@code armor_toughness} attribute
     * @param hit       H = damage before armor (ADR-003: after shield/helmet/freeze, only the part above i-frame damage)
     */
    public static double armorFraction(CombatParams c, int armor, double toughness, double hit) {
        if (armor <= 0 || hit <= 0) return 0.0;
        double points = Math.max(armor * 0.2, armor - hit / (2.0 + Math.max(0.0, toughness) / 4.0));
        double cap = c.armorVanillaPoints(), fraction = points <= cap ? points / c.armorPointValue() : 1.0 - (1.0 - cap / c.armorPointValue()) * cap / points;
        return Math.min(c.armorCap(), fraction);
    }
}
