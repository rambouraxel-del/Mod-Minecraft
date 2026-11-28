package fr.azerya.worldgen.triceratops;

import fr.azerya.worldgen.AzeryaWorldgen;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Fight-or-flight assessment, run every 10 ticks per adult on a local box query only.
 * Threats: mobs tagged {@code azerya_worldgen:triceratops_threats} that come close,
 * whoever recently hurt this adult, and the herd's shared alarm.
 */
final class TriceratopsThreats {
    static final TagKey<EntityType<?>> THREATS =
            TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(AzeryaWorldgen.ID, "triceratops_threats"));
    /** Tagged mobs only count once this close, unless they attacked. */
    private static final double PROXIMITY = 10.0;

    private TriceratopsThreats() {}

    static void assess(TriceratopsEntity self, ServerLevel level, HerdManager manager) {
        if (!self.isAlive()) return;
        TriceratopsConfig c = TriceratopsConfig.get();
        List<LivingEntity> threats = new ArrayList<>();
        LivingEntity attacker = self.getLastHurtByMob();
        if (attacker != null && attacker.isAlive() && !(attacker instanceof TriceratopsEntity)
                && self.tickCount - self.getLastHurtByMobTimestamp() < 200 && isValidTarget(attacker)) {
            threats.add(attacker);
        }
        HerdManager.Alarm alarm = manager.alarm(self.herdId());
        if (alarm != null && !threats.contains(alarm.threat()) && self.distanceToSqr(alarm.threat()) < 32 * 32
                && isValidTarget(alarm.threat())) {
            threats.add(alarm.threat());
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, self.getBoundingBox().inflate(c.threatRadius),
                e -> e.isAlive() && e.getType().builtInRegistryHolder().is(THREATS)
                        && !(e instanceof net.minecraft.world.entity.TamableAnimal pet && pet.isTame()))) {
            if (threats.contains(e)) continue;
            boolean targetsHerd = e instanceof net.minecraft.world.entity.Mob m && m.getTarget() instanceof TriceratopsEntity;
            if (targetsHerd || self.distanceToSqr(e) < PROXIMITY * PROXIMITY) threats.add(e);
        }

        if (threats.isEmpty()) {
            self.fleeFrom = null;
            LivingEntity target = self.getTarget();
            if (target != null && (!target.isAlive() || self.distanceToSqr(target) > 32 * 32)) self.setTarget(null);
            return;
        }
        double threatStrength = 0;
        LivingEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (LivingEntity t : threats) {
            threatStrength += strengthOf(t);
            double d = self.distanceToSqr(t);
            if (d < nearestDist) { nearestDist = d; nearest = t; }
        }
        double allies = 0;
        Herd herd = manager.herd(self.herdId());
        if (herd != null) {
            for (TriceratopsEntity m : manager.members(herd)) {
                if (m != self && self.distanceToSqr(m) < c.allyRadius * c.allyRadius) allies += m.strength();
            }
            manager.raiseAlarm(herd.id(), nearest);
        }
        HerdRules.Reaction reaction = HerdRules.react(c, self.isMale(), self.healthRatio(), self.strength(), allies, threatStrength);
        if (self.inDuel()) {
            TriceratopsEntity other = self.duelOpponent;
            self.endDuelSilently();
            if (other != null) other.endDuelSilently();
        }
        if (reaction == HerdRules.Reaction.FIGHT) {
            self.fleeFrom = null;
            if (self.getTarget() == null || !threats.contains(self.getTarget())) self.setTarget(nearest);
        } else {
            self.setTarget(null);
            self.fleeFrom = nearest;
        }
        HerdManager.debug("{} threat={} allies={} health={} -> {}", self.shortId(),
                String.format("%.2f", threatStrength), String.format("%.2f", allies),
                String.format("%.2f", self.healthRatio()), reaction);
    }

    private static boolean isValidTarget(LivingEntity e) {
        return !(e instanceof Player p) || !(p.isCreative() || p.isSpectator());
    }

    /** Threat strength in units of one healthy adult Triceratops (80 HP x 8 damage). */
    static double strengthOf(LivingEntity e) {
        double damage = e.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? e.getAttributeValue(Attributes.ATTACK_DAMAGE) : 2.0;
        double s = e.getHealth() * Math.max(1.0, damage) / (80.0 * 8.0);
        // Players and pack hunters are more dangerous than their raw stats suggest.
        if (e instanceof Player) s *= 2.0;
        if (e instanceof TriceratopsEntity t) s = t.strength();
        return s;
    }
}
