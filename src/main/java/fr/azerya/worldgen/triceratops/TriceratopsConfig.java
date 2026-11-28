package fr.azerya.worldgen.triceratops;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Tunable values of the adult Triceratops AI. All probabilities and thresholds are
 * starting values to balance in game, not measured data. Loaded from
 * {@code config/azerya_triceratops.json}; missing fields keep these defaults.
 */
public final class TriceratopsConfig {
    // --- Herd composition -------------------------------------------------
    public int maxMales = 3;
    public int maxFemales = 5;
    /** Radius (blocks) in which a solitary adult looks for a herd or a partner. */
    public double joinRadius = 32.0;
    /** Members start following the leader beyond this distance... */
    public double followStartDistance = 12.0;
    /** ...and stop once closer than this (hysteresis avoids oscillation). */
    public double followStopDistance = 6.0;
    /** Ticks a dispersed adult waits before trying to join a herd again. */
    public int rejoinCooldownTicks = 2400;

    // --- Dominance ---------------------------------------------------------
    /** Daily challenge chance against a healthy / lightly / severely hurt dominant. */
    public double challengeChanceHealthy = 0.05;
    public double challengeChanceLight = 0.15;
    public double challengeChanceSevere = 0.35;
    /** Minecraft days a challenger waits after any duel before challenging again. */
    public int challengerCooldownDays = 3;
    /** Minecraft days during which a dominant cannot be challenged again. */
    public int dominantCooldownDays = 1;
    /** A duellist gives up once at or below this fraction of max health. */
    public double surrenderHealthRatio = 0.20;
    /** Chance per landed duel hit of a lasting injury (one level). */
    public double injuryChancePerHit = 0.12;
    /** Chance per landed duel hit of a mortal wound (rare). */
    public double mortalWoundChancePerHit = 0.004;
    /** Health lost every {@link #mortalWoundIntervalTicks}, increasing by the same step each time. */
    public float mortalWoundDamageStep = 0.5f;
    public int mortalWoundIntervalTicks = 1200;
    /** Ticks needed to heal one injury level. */
    public int injuryHealTicks = 24000;
    /** Duel abandoned if it lasts longer than this (ticks). */
    public int duelMaxTicks = 900;

    // --- Survival ----------------------------------------------------------
    /** Hunger/thirst lost per second (0..100 scale). */
    public double hungerPerSecond = 0.02;
    public double thirstPerSecond = 0.03;
    /** Below this value the need takes priority over social behaviour. */
    public double needThreshold = 35.0;
    public int resourceSearchRadius = 16;
    /** Health lost per 10 s while starving or dehydrated (need at 0). */
    public float starvationDamage = 1.0f;

    // --- Threat response ---------------------------------------------------
    public double threatRadius = 16.0;
    /** Allies within this radius count for the fight-or-flight estimate. */
    public double allyRadius = 16.0;
    /** Below this own health ratio an adult always flees. */
    public double fleeHealthRatio = 0.30;
    /** Fight if (own + allies) strength * courage >= threat strength. */
    public double courageMale = 1.25;
    public double courageFemale = 0.95;
    /** Courage multiplier when the adult is alone (no healthy ally nearby). */
    public double soloCourageFactor = 0.6;

    public boolean debugLogging = false;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static TriceratopsConfig instance = new TriceratopsConfig();

    public static TriceratopsConfig get() {
        return instance;
    }

    public static void set(TriceratopsConfig config) {
        instance = config;
    }

    /** Reads the file if present, otherwise writes the defaults so they can be edited. */
    public static TriceratopsConfig load(Path file) {
        TriceratopsConfig config = new TriceratopsConfig();
        try {
            if (Files.isRegularFile(file)) {
                try (Reader reader = Files.newBufferedReader(file)) {
                    TriceratopsConfig read = GSON.fromJson(reader, TriceratopsConfig.class);
                    if (read != null) config = read;
                }
            }
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file)) {
                GSON.toJson(config, writer);
            }
        } catch (IOException | RuntimeException e) {
            fr.azerya.worldgen.AzeryaWorldgen.LOGGER.warn("Triceratops config {} unreadable, using defaults: {}", file, e.toString());
        }
        instance = config;
        return config;
    }
}
