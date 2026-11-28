package fr.azerya.worldgen.triceratops;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Standalone checks of the Triceratops decision rules (run by {@code ./gradlew triceratopsChecks},
 * part of {@code check}). They cover the pure logic only; in-game behaviour still needs a live test.
 */
public final class TriceratopsChecks {
    private static int failures;
    private static int checks;

    public static void main(String[] args) {
        TriceratopsConfig c = new TriceratopsConfig();
        herdComposition(c);
        dispersal(c);
        succession();
        challengeChances(c);
        challengeFrequencySimulation(c);
        duelSafety(c);
        threatReaction(c);
        if (failures > 0) {
            System.err.println("TriceratopsChecks FAILED: " + failures + "/" + checks);
            System.exit(1);
        }
        System.out.println("TriceratopsChecks passed: " + checks + " checks");
    }

    private static void herdComposition(TriceratopsConfig c) {
        Herd h = new Herd(UUID.randomUUID());
        UUID m1 = UUID.randomUUID();
        check(h.add(m1, true), "first male becomes dominant");
        check(!h.add(UUID.randomUUID(), true), "second male joins as subordinate");
        h.add(UUID.randomUUID(), true);
        check(!h.hasRoomFor(c, true), "no room for a 4th male");
        for (int i = 0; i < 5; i++) {
            check(h.hasRoomFor(c, false), "room for female " + (i + 1));
            check(!h.add(UUID.randomUUID(), false), "female never dominant");
        }
        check(!h.hasRoomFor(c, false), "no room for a 6th female");
        check(h.dominant().equals(m1), "dominant unchanged");
        check(h.subordinates().size() == 2, "two subordinates");
        Herd females = new Herd(UUID.randomUUID());
        females.add(UUID.randomUUID(), false);
        check(females.dominant() == null, "female-only herd has no dominant");
        UUID late = UUID.randomUUID();
        check(females.add(late, true) && late.equals(females.dominant()), "a male joining a male-less herd becomes dominant");
    }

    private static void dispersal(TriceratopsConfig c) {
        Herd h = new Herd(UUID.randomUUID());
        UUID dom = UUID.randomUUID();
        h.add(dom, true);
        List<UUID> subs = new ArrayList<>();
        for (int i = 0; i < 4; i++) { UUID s = UUID.randomUUID(); subs.add(s); h.add(s, true); }
        List<UUID> fem = new ArrayList<>();
        for (int i = 0; i < 7; i++) { UUID f = UUID.randomUUID(); fem.add(f); h.add(f, false); }
        List<UUID> out = h.overflow(c);
        check(out.size() == 2 + 2, "overflow: 2 males + 2 females leave, got " + out.size());
        check(!out.contains(dom), "dominant never disperses");
        check(out.contains(subs.get(3)) && out.contains(subs.get(2)), "latest subordinates leave first");
        check(out.contains(fem.get(6)) && out.contains(fem.get(5)), "latest females leave first");
    }

    private static void succession() {
        Herd h = new Herd(UUID.randomUUID());
        UUID dom = UUID.randomUUID(), sub = UUID.randomUUID();
        h.add(dom, true);
        h.add(sub, true);
        h.remove(dom);
        check(h.dominant() == null, "dominant removed");
        check(sub.equals(h.ensureDominant()), "subordinate succeeds");
        h.setDominant(UUID.randomUUID());
        check(sub.equals(h.dominant()), "non-member cannot become dominant");
    }

    private static void challengeChances(TriceratopsConfig c) {
        var H = HerdRules.Condition.HEALTHY;
        var L = HerdRules.Condition.LIGHT;
        var S = HerdRules.Condition.SEVERE;
        near(HerdRules.dailyChallengeChance(c, H, H, 0.5, false, false), 0.05, "healthy dominant 5%");
        near(HerdRules.dailyChallengeChance(c, L, H, 0.5, false, false), 0.15, "lightly hurt dominant 15%");
        near(HerdRules.dailyChallengeChance(c, S, H, 0.5, false, false), 0.35, "severely hurt dominant 35%");
        check(HerdRules.dailyChallengeChance(c, S, H, 0.5, true, false) == 0, "challenger cooldown blocks");
        check(HerdRules.dailyChallengeChance(c, S, H, 0.5, false, true) == 0, "dominant cooldown blocks");
        check(HerdRules.dailyChallengeChance(c, H, S, 0.5, false, false) < HerdRules.dailyChallengeChance(c, H, H, 0.5, false, false),
                "a hurt challenger challenges less");
        check(HerdRules.dailyChallengeChance(c, H, H, 0.8, false, false) > HerdRules.dailyChallengeChance(c, H, H, 0.2, false, false),
                "better odds raise the chance");
        check(HerdRules.condition(1.0, 0, false) == H, "full health healthy");
        check(HerdRules.condition(0.6, 0, false) == L, "60% light");
        check(HerdRules.condition(0.3, 0, false) == S, "30% severe");
        check(HerdRules.condition(1.0, 2, false) == S, "two injuries severe");
        check(HerdRules.condition(1.0, 0, true) == S, "mortal wound severe");
    }

    /** Over 10 000 simulated days a healthy pair should fight ~5% of days (cooldown lowers it). */
    private static void challengeFrequencySimulation(TriceratopsConfig c) {
        Random r = new Random(42);
        int duels = 0, days = 10000, cooldownUntil = -1;
        for (int day = 0; day < days; day++) {
            double p = HerdRules.dailyChallengeChance(c, HerdRules.Condition.HEALTHY, HerdRules.Condition.HEALTHY, 0.5, day < cooldownUntil, false);
            if (r.nextDouble() < p) { duels++; cooldownUntil = day + c.challengerCooldownDays; }
        }
        double rate = duels / (double) days;
        check(rate > 0.035 && rate < 0.05, "simulated healthy duel rate " + rate + " in (3.5%, 5%)");
    }

    private static void duelSafety(TriceratopsConfig c) {
        check(HerdRules.clampDuelDamage(10f, 30f) == 9f, "duel hit leaves at least 1 HP");
        check(HerdRules.clampDuelDamage(1f, 5f) == 0f, "no damage at 1 HP");
        check(HerdRules.clampDuelDamage(50f, 4f) == 4f, "ordinary hit unchanged");
        check(HerdRules.surrenders(c, 0.2) && HerdRules.surrenders(c, 0.1) && !HerdRules.surrenders(c, 0.25), "surrender at 20%");
        check(HerdRules.mortalWoundDamage(c, 3) > HerdRules.mortalWoundDamage(c, 1), "mortal wound worsens");
        // Expected mortal wounds per duel: ~6 landed hits at 0.4% each, i.e. rare (about 2-3%).
        double perDuel = 1 - Math.pow(1 - c.mortalWoundChancePerHit, 6);
        check(perDuel < 0.05, "mortal wound per duel " + perDuel + " < 5%");
    }

    private static void threatReaction(TriceratopsConfig c) {
        double zombie = 20 * 3 / 640.0, ravager = 100 * 12 / 640.0;
        check(HerdRules.react(c, true, 1.0, 1.0, 0, 3 * zombie) == HerdRules.Reaction.FIGHT, "healthy male fights 3 zombies alone");
        check(HerdRules.react(c, false, 0.25, 0.25, 0, zombie) == HerdRules.Reaction.FLEE, "badly hurt female flees");
        check(HerdRules.react(c, true, 1.0, 1.0, 0, 2 * ravager) == HerdRules.Reaction.FLEE, "solo male flees 2 ravagers");
        check(HerdRules.react(c, true, 1.0, 1.0, 4.0, 2 * ravager) == HerdRules.Reaction.FIGHT, "herd of 5 defends against 2 ravagers");
        check(HerdRules.react(c, true, 0.5, 0.5, 0, ravager) == HerdRules.Reaction.FLEE, "solo hurt male flees a ravager");
        check(HerdRules.react(c, true, 0.5, 0.5, 3.0, ravager) == HerdRules.Reaction.FIGHT, "hurt male with allies stands");
    }

    private static void near(double v, double expected, String what) {
        check(Math.abs(v - expected) < 1e-9, what + " (got " + v + ")");
    }

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            failures++;
            System.err.println("FAIL: " + what);
        }
    }
}
