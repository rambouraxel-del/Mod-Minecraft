package fr.azerya.worldgen.triceratops;

import net.minecraft.server.level.ServerLevel;

/** Solitary adults join a nearby herd with room, or found one with another solitary. */
final class TriceratopsHerding {
    private TriceratopsHerding() {}

    static void trySocialize(TriceratopsEntity self, ServerLevel level, HerdManager manager) {
        TriceratopsConfig c = TriceratopsConfig.get();
        Herd best = null;
        double bestDist = Double.MAX_VALUE;
        TriceratopsEntity partner = null;
        double partnerDist = Double.MAX_VALUE;
        for (TriceratopsEntity other : level.getEntitiesOfClass(TriceratopsEntity.class,
                self.getBoundingBox().inflate(c.joinRadius), e -> e != self && e.isAlive())) {
            double d = self.distanceToSqr(other);
            Herd herd = manager.herd(other.herdId());
            if (herd != null) {
                if (herd.hasRoomFor(c, self.isMale()) && d < bestDist) {
                    best = herd;
                    bestDist = d;
                }
            } else if (d < partnerDist && other.canSocialize(level.getGameTime())) {
                partner = other;
                partnerDist = d;
            }
        }
        if (best != null) {
            manager.join(best, self);
        } else if (partner != null) {
            Herd herd = manager.createHerd(self);
            if (herd.hasRoomFor(c, partner.isMale())) manager.join(herd, partner);
        }
    }
}
