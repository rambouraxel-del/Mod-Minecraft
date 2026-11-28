package fr.azerya.worldgen.triceratops;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/** Goals of the adult Triceratops, ordered by priority in {@link TriceratopsEntity#registerGoals()}. */
final class TriceratopsGoals {
    private TriceratopsGoals() {}

    static final double WALK = 1.0;
    static final double RUN = 1.7;

    /** Runs away from the threat chosen by {@link TriceratopsThreats}. */
    static final class Flee extends Goal {
        private final TriceratopsEntity mob;
        private int repath;

        Flee(TriceratopsEntity mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override public boolean canUse() { return mob.fleeFrom != null && mob.fleeFrom.isAlive(); }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public void start() { repath = 0; mob.setGrazing(false); }
        @Override public void stop() { mob.getNavigation().stop(); }

        @Override
        public void tick() {
            if (--repath > 0 && !mob.getNavigation().isDone()) return;
            repath = 20;
            Vec3 away = LandRandomPos.getPosAway(mob, 16, 7, mob.fleeFrom.position());
            if (away != null) mob.getNavigation().moveTo(away.x, away.y, away.z, RUN);
        }
    }

    /** Dominance duel between a subordinate male and the dominant. */
    static final class Duel extends Goal {
        private final TriceratopsEntity mob;
        private int attackCooldown;

        Duel(TriceratopsEntity mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override public boolean canUse() { return mob.duelOpponent != null; }
        @Override public boolean canContinueToUse() { return mob.duelOpponent != null; }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { attackCooldown = 20; mob.setGrazing(false); }
        @Override public void stop() { mob.getNavigation().stop(); }

        @Override
        public void tick() {
            TriceratopsEntity other = mob.duelOpponent;
            if (other == null) return;
            TriceratopsConfig c = TriceratopsConfig.get();
            if (!other.isAlive() || other.duelOpponent != mob) {
                mob.endDuelSilently();
                return;
            }
            // Only the challenger arbitrates, so the outcome is decided once.
            if (mob.duelChallenger) {
                boolean mobGivesUp = HerdRules.surrenders(c, mob.healthRatio());
                boolean otherGivesUp = HerdRules.surrenders(c, other.healthRatio());
                long elapsed = mob.level().getGameTime() - mob.duelStart;
                if (mobGivesUp || otherGivesUp || elapsed > c.duelMaxTicks) {
                    // Timeout or simultaneous surrender: the dominant keeps its rank.
                    boolean challengerWins = otherGivesUp && !mobGivesUp;
                    mob.endDuel(challengerWins ? mob : other, challengerWins ? other : mob);
                    return;
                }
            }
            mob.getLookControl().setLookAt(other, 30f, 30f);
            double reach = mob.getBbWidth() * 0.5 + other.getBbWidth() * 0.5 + 1.2;
            double distSq = mob.distanceToSqr(other);
            if (distSq > reach * reach) {
                if (mob.getNavigation().isDone() || mob.tickCount % 10 == 0) mob.getNavigation().moveTo(other, 1.3);
            } else {
                mob.getNavigation().stop();
            }
            if (--attackCooldown <= 0 && distSq <= reach * reach && mob.level() instanceof ServerLevel level) {
                attackCooldown = 22 + mob.getRandom().nextInt(12);
                mob.triggerAnim("action", "attack");
                // Duel shoves are weaker than a defensive charge.
                float damage = (float) (mob.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) * 0.8 * (0.5 + 0.5 * mob.strength()));
                if (other.hurtServer(level, mob.damageSources().mobAttack(mob), damage)) {
                    if (mob.getRandom().nextDouble() < c.mortalWoundChancePerHit) other.inflictMortalWound();
                    else if (mob.getRandom().nextDouble() < c.injuryChancePerHit) other.addInjury();
                }
            }
        }
    }

    /** Drinking and grazing, by need first and occasionally for idle grazing. */
    static final class Needs extends Goal {
        private final TriceratopsEntity mob;
        private BlockPos target;
        private boolean drinking;
        private int feedTicks;
        private int giveUp;

        Needs(TriceratopsEntity mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (mob.inDuel() || mob.fleeFrom != null || mob.getTarget() != null) return false;
            if (mob.tickCount % 20 != (mob.getId() % 20)) return false;
            TriceratopsConfig c = TriceratopsConfig.get();
            boolean thirsty = mob.thirst() < c.needThreshold;
            boolean hungry = mob.hunger() < c.needThreshold;
            boolean idleGraze = !thirsty && !hungry && mob.hunger() < 90 && mob.getRandom().nextInt(30) == 0;
            if (!thirsty && !hungry && !idleGraze) return false;
            drinking = thirsty && (!hungry || mob.thirst() <= mob.hunger());
            target = drinking ? findWater(c.resourceSearchRadius) : findGrass(idleGraze ? 6 : c.resourceSearchRadius);
            return target != null;
        }

        @Override
        public boolean canContinueToUse() {
            return target != null && giveUp > 0 && !mob.inDuel() && mob.fleeFrom == null && mob.getTarget() == null;
        }

        @Override
        public void start() {
            feedTicks = 0;
            giveUp = 400;
            mob.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, WALK);
        }

        @Override
        public void stop() {
            mob.setGrazing(false);
            target = null;
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            giveUp--;
            double reach = drinking ? 3.2 : 2.6;
            double dx = target.getX() + 0.5 - mob.getX(), dz = target.getZ() + 0.5 - mob.getZ();
            boolean arrived = dx * dx + dz * dz <= reach * reach;
            if (!arrived && mob.getNavigation().isDone()) {
                // Close enough if the path ended near the target (water edges).
                arrived = dx * dx + dz * dz <= 6 * 6;
                if (!arrived) { target = null; return; }
            }
            if (!arrived) return;
            mob.getNavigation().stop();
            mob.getLookControl().setLookAt(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
            mob.setGrazing(true);
            if (++feedTicks >= 100) {
                if (drinking) mob.setNeeds(mob.hunger(), Math.min(100, mob.thirst() + 60));
                else mob.setNeeds(Math.min(100, mob.hunger() + 40), mob.thirst());
                target = null;
            }
        }

        /** Samples random columns instead of scanning every block. */
        private BlockPos findWater(int radius) {
            BlockPos origin = mob.blockPosition();
            for (int i = 0; i < 40; i++) {
                int x = origin.getX() + mob.getRandom().nextInt(2 * radius + 1) - radius;
                int z = origin.getZ() + mob.getRandom().nextInt(2 * radius + 1) - radius;
                BlockPos top = mob.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(x, 0, z)).below();
                if (Math.abs(top.getY() - origin.getY()) > 6) continue;
                if (mob.level().getFluidState(top).is(FluidTags.WATER)) return top;
            }
            return null;
        }

        private BlockPos findGrass(int radius) {
            BlockPos origin = mob.blockPosition();
            if (isFood(mob.level().getBlockState(origin)) || isFood(mob.level().getBlockState(origin.below()))) return origin;
            for (int i = 0; i < 30; i++) {
                int x = origin.getX() + mob.getRandom().nextInt(2 * radius + 1) - radius;
                int z = origin.getZ() + mob.getRandom().nextInt(2 * radius + 1) - radius;
                BlockPos top = mob.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
                if (Math.abs(top.getY() - origin.getY()) > 6) continue;
                if (isFood(mob.level().getBlockState(top)) || isFood(mob.level().getBlockState(top.below()))) return top;
            }
            return null;
        }

        private static boolean isFood(BlockState s) {
            return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS)
                    || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN) || s.is(Blocks.MOSS_BLOCK);
        }
    }

    /** Herd members keep close to the leader with hysteresis to avoid oscillation. */
    static final class FollowHerd extends Goal {
        private final TriceratopsEntity mob;
        private TriceratopsEntity leader;
        private int repath;

        FollowHerd(TriceratopsEntity mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (mob.tickCount % 10 != 0 || !(mob.level() instanceof ServerLevel level)) return false;
            HerdManager manager = HerdManager.of(level);
            Herd herd = manager.herd(mob.herdId());
            if (herd == null) return false;
            leader = manager.leader(herd);
            if (leader == null || leader == mob) return false;
            double start = TriceratopsConfig.get().followStartDistance;
            return mob.distanceToSqr(leader) > start * start;
        }

        @Override
        public boolean canContinueToUse() {
            double stop = TriceratopsConfig.get().followStopDistance;
            return leader != null && leader.isAlive() && mob.distanceToSqr(leader) > stop * stop;
        }

        @Override public void start() { repath = 0; }
        @Override public void stop() { leader = null; mob.getNavigation().stop(); }

        @Override
        public void tick() {
            if (--repath > 0) return;
            repath = 20;
            double far = TriceratopsConfig.get().followStartDistance * 2;
            double speed = mob.distanceToSqr(leader) > far * far ? 1.4 : WALK;
            // Aim at a spot beside the leader, not its exact position, so members spread out.
            double ox = (mob.getRandom().nextDouble() - 0.5) * 6, oz = (mob.getRandom().nextDouble() - 0.5) * 6;
            mob.getNavigation().moveTo(leader.getX() + ox, leader.getY(), leader.getZ() + oz, speed);
        }
    }

    /** Leaders and solitary adults wander slowly; members only drift near the leader. */
    static final class HerdStroll extends WaterAvoidingRandomStrollGoal {
        private final TriceratopsEntity tri;

        HerdStroll(TriceratopsEntity mob) {
            super(mob, 0.8);
            this.tri = mob;
            setInterval(160);
        }

        @Override
        protected Vec3 getPosition() {
            if (tri.level() instanceof ServerLevel level) {
                HerdManager manager = HerdManager.of(level);
                Herd herd = manager.herd(tri.herdId());
                TriceratopsEntity leader = herd == null ? null : manager.leader(herd);
                if (leader != null && leader != tri) {
                    return LandRandomPos.getPosTowards(tri, 6, 3, leader.position());
                }
            }
            return LandRandomPos.getPos(tri, 12, 5);
        }
    }
}
