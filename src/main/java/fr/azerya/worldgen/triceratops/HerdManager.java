package fr.azerya.worldgen.triceratops;

import fr.azerya.worldgen.AzeryaWorldgen;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Server-side registry of the herds of one level. Herds are rebuilt from the members'
 * save data as they load, so nothing global is saved. Bookkeeping runs once a second,
 * never a world-wide scan.
 */
public final class HerdManager {
    private static final Map<ServerLevel, HerdManager> BY_LEVEL = new WeakHashMap<>();

    private final ServerLevel level;
    private final Map<UUID, Herd> herds = new HashMap<>();
    private final Map<UUID, TriceratopsEntity> loaded = new HashMap<>();
    private final Map<UUID, Alarm> alarms = new HashMap<>();
    /** Males that became dominant only because they loaded before the saved dominant. */
    private final java.util.Set<UUID> provisionalDominants = new java.util.HashSet<>();
    private long lastMaintenance = Long.MIN_VALUE;

    /** A herd-wide alarm raised by any member that detects a threat. */
    public record Alarm(LivingEntity threat, long until) {}

    private HerdManager(ServerLevel level) {
        this.level = level;
    }

    public static HerdManager of(ServerLevel level) {
        synchronized (BY_LEVEL) {
            return BY_LEVEL.computeIfAbsent(level, HerdManager::new);
        }
    }

    public Collection<Herd> herds() { return herds.values(); }
    public Herd herd(UUID id) { return id == null ? null : herds.get(id); }
    public TriceratopsEntity loaded(UUID id) { return loaded.get(id); }

    /** Called when an entity is added to the level, including after a reload. */
    public void onLoad(TriceratopsEntity e) {
        loaded.put(e.getUUID(), e);
        UUID herdId = e.herdId();
        if (herdId == null) return;
        Herd herd = herds.computeIfAbsent(herdId, Herd::new);
        if (!herd.hasRoomFor(TriceratopsConfig.get(), e.isMale()) && !herd.contains(e.getUUID())) {
            // The herd filled up while this member was unloaded: it disperses.
            e.leaveHerd(level.getGameTime());
            return;
        }
        boolean claimsDominance = e.isDominant();
        herd.add(e.getUUID(), e.isMale());
        if (e.isMale() && claimsDominance && herd.dominant() != null && !herd.dominant().equals(e.getUUID())) {
            // A saved dominant replaces a male that only got the role by loading first;
            // between two saved dominants the stronger one keeps it.
            UUID currentId = herd.dominant();
            TriceratopsEntity current = loaded.get(currentId);
            if (current == null || provisionalDominants.contains(currentId) || e.strength() > current.strength()) {
                herd.setDominant(e.getUUID());
                if (current != null) current.setDominant(false);
            }
        }
        boolean isDominant = e.getUUID().equals(herd.dominant());
        if (isDominant && !claimsDominance) provisionalDominants.add(e.getUUID());
        else provisionalDominants.remove(e.getUUID());
        e.setDominant(isDominant);
    }

    /** Called when an entity leaves the level (death, unload or discard). */
    public void onUnload(TriceratopsEntity e, boolean permanently) {
        loaded.remove(e.getUUID());
        Herd herd = herd(e.herdId());
        if (herd == null) return;
        herd.remove(e.getUUID());
        if (permanently) succession(herd);
        if (herd.isEmpty()) {
            herds.remove(herd.id());
            alarms.remove(herd.id());
        }
    }

    public Herd createHerd(TriceratopsEntity founder) {
        Herd herd = new Herd(UUID.randomUUID());
        herds.put(herd.id(), herd);
        join(herd, founder);
        return herd;
    }

    public void join(Herd herd, TriceratopsEntity e) {
        boolean dominant = herd.add(e.getUUID(), e.isMale());
        e.assignHerd(herd.id(), dominant);
        debug("{} joins {} as {}", e.shortId(), herd, dominant ? "dominant" : e.isMale() ? "subordinate" : "female");
    }

    public void leave(TriceratopsEntity e) {
        Herd herd = herd(e.herdId());
        if (herd == null) return;
        herd.remove(e.getUUID());
        succession(herd);
        if (herd.isEmpty()) herds.remove(herd.id());
    }

    /** Duel outcome: the winner becomes or stays dominant. */
    public void resolveDuel(Herd herd, TriceratopsEntity winner, TriceratopsEntity loser) {
        herd.lastDuelGameTime = level.getGameTime();
        if (!herd.contains(winner.getUUID())) return;
        herd.setDominant(winner.getUUID());
        winner.setDominant(true);
        if (loser.isAlive()) loser.setDominant(false);
        AzeryaWorldgen.LOGGER.info("[Triceratops] duel in {}: winner={} loser={} (loser health {})",
                herd, winner.shortId(), loser.shortId(), String.format("%.1f", loser.getHealth()));
    }

    private void succession(Herd herd) {
        UUID before = herd.dominant();
        UUID after = herd.ensureDominant();
        if (after != null && !after.equals(before)) {
            TriceratopsEntity e = loaded.get(after);
            if (e != null) e.setDominant(true);
            AzeryaWorldgen.LOGGER.info("[Triceratops] succession in {}: new dominant {}", herd, after.toString().substring(0, 8));
        }
    }

    public void raiseAlarm(UUID herdId, LivingEntity threat) {
        if (herdId == null || threat == null) return;
        alarms.put(herdId, new Alarm(threat, level.getGameTime() + 200));
    }

    public Alarm alarm(UUID herdId) {
        Alarm a = herdId == null ? null : alarms.get(herdId);
        if (a == null) return null;
        if (a.until() < level.getGameTime() || !a.threat().isAlive()) {
            alarms.remove(herdId);
            return null;
        }
        return a;
    }

    /** Loaded members of a herd. */
    public List<TriceratopsEntity> members(Herd herd) {
        List<TriceratopsEntity> out = new ArrayList<>(herd.size());
        for (UUID id : herd.males()) addLoaded(out, id);
        for (UUID id : herd.females()) addLoaded(out, id);
        return out;
    }

    private void addLoaded(List<TriceratopsEntity> out, UUID id) {
        TriceratopsEntity e = loaded.get(id);
        if (e != null && e.isAlive()) out.add(e);
    }

    /** Leader the herd follows: the dominant male, otherwise its first female. */
    public TriceratopsEntity leader(Herd herd) {
        TriceratopsEntity d = herd.dominant() == null ? null : loaded.get(herd.dominant());
        if (d != null && d.isAlive()) return d;
        for (UUID id : herd.females()) {
            TriceratopsEntity f = loaded.get(id);
            if (f != null && f.isAlive()) return f;
        }
        for (UUID id : herd.males()) {
            TriceratopsEntity m = loaded.get(id);
            if (m != null && m.isAlive()) return m;
        }
        return null;
    }

    public Vec3 center(Herd herd) {
        double x = 0, y = 0, z = 0;
        int n = 0;
        for (TriceratopsEntity e : members(herd)) {
            x += e.getX(); y += e.getY(); z += e.getZ(); n++;
        }
        return n == 0 ? null : new Vec3(x / n, y / n, z / n);
    }

    /** Once-a-second bookkeeping: succession and dispersal of over-full herds. */
    public void maintain() {
        long now = level.getGameTime();
        if (now - lastMaintenance < 20) return;
        lastMaintenance = now;
        provisionalDominants.clear();
        TriceratopsConfig c = TriceratopsConfig.get();
        for (Herd herd : new ArrayList<>(herds.values())) {
            succession(herd);
            for (UUID id : herd.overflow(c)) {
                TriceratopsEntity e = loaded.get(id);
                herd.remove(id);
                if (e != null) {
                    e.leaveHerd(now);
                    debug("{} disperses from over-full {}", e.shortId(), herd);
                }
            }
            if (herd.isEmpty()) herds.remove(herd.id());
        }
    }

    static void debug(String msg, Object... args) {
        if (TriceratopsConfig.get().debugLogging) AzeryaWorldgen.LOGGER.info("[Triceratops] " + msg, args);
    }
}
