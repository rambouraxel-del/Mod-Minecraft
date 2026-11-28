package fr.azerya.worldgen.triceratops;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Membership and hierarchy of one herd: 1–3 males (one dominant) and up to 5 females.
 * Pure data, keyed by entity UUID, so the rules are testable without Minecraft. The
 * per-entity save data (herd id, dominant flag) rebuilds it after a reload.
 */
public final class Herd {
    private final UUID id;
    private final Set<UUID> males = new LinkedHashSet<>();
    private final Set<UUID> females = new LinkedHashSet<>();
    private UUID dominant;
    /** Game time of the last duel against the dominant, for the dominant cooldown. */
    public long lastDuelGameTime = Long.MIN_VALUE / 2;

    public Herd(UUID id) {
        this.id = id;
    }

    public UUID id() { return id; }
    public UUID dominant() { return dominant; }
    public Set<UUID> males() { return males; }
    public Set<UUID> females() { return females; }
    public int size() { return males.size() + females.size(); }
    public boolean isEmpty() { return size() == 0; }
    public boolean contains(UUID member) { return males.contains(member) || females.contains(member); }

    public boolean hasRoomFor(TriceratopsConfig c, boolean male) {
        return male ? males.size() < c.maxMales : females.size() < c.maxFemales;
    }

    /**
     * Adds a member. A male joins as subordinate unless the herd has no dominant.
     * Returns true when the new member is the dominant.
     */
    public boolean add(UUID member, boolean male) {
        if (male) {
            males.add(member);
            if (dominant == null) dominant = member;
            return member.equals(dominant);
        }
        females.add(member);
        return false;
    }

    public void remove(UUID member) {
        males.remove(member);
        females.remove(member);
        if (member.equals(dominant)) dominant = null;
    }

    /** Makes {@code male} the dominant (after a won duel or a succession). */
    public void setDominant(UUID male) {
        if (males.contains(male)) dominant = male;
    }

    /** Picks a successor when the dominant left or died: the first remaining male. */
    public UUID ensureDominant() {
        if (dominant == null && !males.isEmpty()) dominant = males.iterator().next();
        return dominant;
    }

    public List<UUID> subordinates() {
        List<UUID> out = new ArrayList<>();
        for (UUID m : males) if (!m.equals(dominant)) out.add(m);
        return out;
    }

    /**
     * Members to disperse when the herd exceeds its capacity: the most recently joined
     * subordinates and females beyond the limits. The dominant never leaves this way.
     */
    public List<UUID> overflow(TriceratopsConfig c) {
        List<UUID> out = new ArrayList<>();
        List<UUID> subs = subordinates();
        int extraMales = males.size() - c.maxMales;
        for (int i = subs.size() - 1; i >= 0 && extraMales > 0; i--, extraMales--) out.add(subs.get(i));
        List<UUID> fem = new ArrayList<>(females);
        int extraFemales = females.size() - c.maxFemales;
        for (int i = fem.size() - 1; i >= 0 && extraFemales > 0; i--, extraFemales--) out.add(fem.get(i));
        return out;
    }

    @Override
    public String toString() {
        return "Herd[" + id.toString().substring(0, 8) + " males=" + males.size()
                + " females=" + females.size() + " dominant=" + (dominant == null ? "-" : dominant.toString().substring(0, 8)) + "]";
    }
}
