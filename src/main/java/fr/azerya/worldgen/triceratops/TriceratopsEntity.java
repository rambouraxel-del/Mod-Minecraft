package fr.azerya.worldgen.triceratops;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import fr.azerya.worldgen.AzeryaWorldgen;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.List;
import java.util.UUID;

/**
 * Adult Triceratops (model V10). Server side it owns its herd role, needs, injuries and
 * duel state; client side the synced flags drive the GeckoLib animations.
 */
public class TriceratopsEntity extends PathfinderMob implements GeoEntity {
    private static final EntityDataAccessor<Boolean> DATA_MALE = SynchedEntityData.defineId(TriceratopsEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_DOMINANT = SynchedEntityData.defineId(TriceratopsEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_RUNNING = SynchedEntityData.defineId(TriceratopsEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_GRAZING = SynchedEntityData.defineId(TriceratopsEntity.class, EntityDataSerializers.BOOLEAN);

    // Clip names exactly as in triceratops.animation.json (V10).
    public static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.triceratops.idle");
    public static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.triceratops.walk");
    public static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.triceratops.run");
    public static final RawAnimation GRAZE = RawAnimation.begin().thenLoop("animation.triceratops.graze");
    public static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.triceratops.attack");
    public static final RawAnimation HURT = RawAnimation.begin().thenPlay("animation.triceratops.hurt");
    public static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("animation.triceratops.death");
    public static final List<String> CLIPS = List.of("idle", "walk", "run", "graze", "attack", "hurt", "death");

    /** Ticks the body stays after death so the 1.8 s death clip can play. */
    private static final int DEATH_TICKS = 40;
    private static final long DAY = 24000L;

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    // --- Saved state ---------------------------------------------------------
    private UUID herdId;
    private int injuryLevel;
    private int injuryHealTimer;
    private boolean mortalWound;
    private int mortalStage;
    private int mortalTimer;
    private double hunger = 80;
    private double thirst = 80;
    private long nextChallengeRoll = -1;
    private long challengeCooldownUntil;
    private long rejoinCooldownUntil;

    // --- Transient state -----------------------------------------------------
    TriceratopsEntity duelOpponent;
    boolean duelChallenger;
    long duelStart;
    /** Threat to run from, set by the threat assessment. */
    LivingEntity fleeFrom;
    /** Forced clip from the debug command (client preview), empty when unused. */
    private String forcedClip = "";

    public TriceratopsEntity(EntityType<? extends TriceratopsEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 80.0)
                .add(Attributes.MOVEMENT_SPEED, 0.22)
                .add(Attributes.ATTACK_DAMAGE, 8.0)
                .add(Attributes.ATTACK_KNOCKBACK, 1.2)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8)
                .add(Attributes.ARMOR, 4.0)
                .add(Attributes.FOLLOW_RANGE, 24.0)
                .add(Attributes.STEP_HEIGHT, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_MALE, true);
        builder.define(DATA_DOMINANT, false);
        builder.define(DATA_RUNNING, false);
        builder.define(DATA_GRAZING, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new TriceratopsGoals.Flee(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.6, true));
        goalSelector.addGoal(3, new TriceratopsGoals.Duel(this));
        goalSelector.addGoal(4, new TriceratopsGoals.Needs(this));
        goalSelector.addGoal(5, new TriceratopsGoals.FollowHerd(this));
        goalSelector.addGoal(6, new TriceratopsGoals.HerdStroll(this));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10.0f));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                        EntitySpawnReason reason, SpawnGroupData data) {
        setMale(getRandom().nextBoolean());
        return super.finalizeSpawn(level, difficulty, reason, data);
    }

    // --- Accessors -------------------------------------------------------------
    public boolean isMale() { return entityData.get(DATA_MALE); }
    public void setMale(boolean male) { entityData.set(DATA_MALE, male); }
    public boolean isDominant() { return entityData.get(DATA_DOMINANT); }
    public void setDominant(boolean dominant) { entityData.set(DATA_DOMINANT, dominant && isMale()); }
    public boolean isRunning() { return entityData.get(DATA_RUNNING); }
    public void setRunning(boolean running) { entityData.set(DATA_RUNNING, running); }
    public boolean isGrazing() { return entityData.get(DATA_GRAZING); }
    public void setGrazing(boolean grazing) { entityData.set(DATA_GRAZING, grazing); }
    public UUID herdId() { return herdId; }
    public int injuryLevel() { return injuryLevel; }
    public boolean hasMortalWound() { return mortalWound; }
    public double hunger() { return hunger; }
    public double thirst() { return thirst; }
    public void setNeeds(double hunger, double thirst) { this.hunger = hunger; this.thirst = thirst; }
    public TriceratopsEntity duelOpponent() { return duelOpponent; }
    public String shortId() { return getUUID().toString().substring(0, 8); }

    public double healthRatio() { return getHealth() / getMaxHealth(); }
    public double strength() { return HerdRules.strength(healthRatio(), injuryLevel, mortalWound); }
    public HerdRules.Condition condition() { return HerdRules.condition(healthRatio(), injuryLevel, mortalWound); }

    void assignHerd(UUID herd, boolean dominant) {
        this.herdId = herd;
        setDominant(dominant);
    }

    /** Leaves the herd without notifying the manager (the caller already updated it). */
    void leaveHerd(long gameTime) {
        herdId = null;
        setDominant(false);
        rejoinCooldownUntil = gameTime + TriceratopsConfig.get().rejoinCooldownTicks;
        endDuelSilently();
    }

    public void addInjury() {
        if (injuryLevel < 3) injuryLevel++;
        injuryHealTimer = 0;
    }

    public void inflictMortalWound() {
        if (mortalWound) return;
        mortalWound = true;
        mortalStage = 0;
        mortalTimer = 0;
        AzeryaWorldgen.LOGGER.info("[Triceratops] {} suffers a mortal wound", shortId());
    }

    public void setInjury(int level, boolean mortal) {
        injuryLevel = Math.max(0, Math.min(3, level));
        if (mortal) inflictMortalWound();
        else mortalWound = false;
    }

    // --- Duels -----------------------------------------------------------------
    public boolean inDuel() { return duelOpponent != null; }

    /** Starts a duel; {@code this} is the challenger. */
    public boolean startDuel(TriceratopsEntity dominant) {
        if (dominant == this || inDuel() || dominant.inDuel() || !dominant.isAlive()) return false;
        long now = level().getGameTime();
        duelOpponent = dominant;
        duelChallenger = true;
        duelStart = now;
        dominant.duelOpponent = this;
        dominant.duelChallenger = false;
        dominant.duelStart = now;
        AzeryaWorldgen.LOGGER.info("[Triceratops] challenge: {} ({}) challenges dominant {} ({})",
                shortId(), condition(), dominant.shortId(), dominant.condition());
        return true;
    }

    void endDuel(TriceratopsEntity winner, TriceratopsEntity loser) {
        long now = level().getGameTime();
        TriceratopsConfig c = TriceratopsConfig.get();
        TriceratopsEntity challenger = duelChallenger ? this : duelOpponent;
        if (challenger != null) challenger.challengeCooldownUntil = now + c.challengerCooldownDays * DAY;
        if (duelOpponent != null) duelOpponent.endDuelSilently();
        endDuelSilently();
        if (level() instanceof ServerLevel server) {
            HerdManager manager = HerdManager.of(server);
            Herd herd = manager.herd(winner.herdId());
            if (herd != null) manager.resolveDuel(herd, winner, loser);
        }
    }

    void endDuelSilently() {
        duelOpponent = null;
        duelChallenger = false;
        setRunning(false);
    }

    @Override
    protected void actuallyHurt(ServerLevel level, DamageSource source, float amount) {
        // An ordinary duel never kills: only a later mortal wound can.
        if (duelOpponent != null && source.getEntity() == duelOpponent) {
            amount = HerdRules.clampDuelDamage(getHealth(), amount);
        }
        super.actuallyHurt(level, source, amount);
        if (amount > 0 && isAlive()) triggerAnim("action", "hurt");
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        triggerAnim("action", "attack");
        return super.doHurtTarget(level, target);
    }

    @Override
    public void die(DamageSource source) {
        if (inDuel()) {
            TriceratopsEntity other = duelOpponent;
            endDuelSilently();
            other.endDuelSilently();
        }
        super.die(source);
    }

    @Override
    protected void tickDeath() {
        ++deathTime;
        if (deathTime >= DEATH_TICKS && !level().isClientSide() && !isRemoved()) {
            level().broadcastEntityEvent(this, (byte) 60);
            remove(RemovalReason.KILLED);
        }
    }

    // --- Server tick -------------------------------------------------------------
    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        HerdManager manager = HerdManager.of(level);
        manager.maintain();
        long now = level.getGameTime();
        int phase = (int) ((now + getId()) % 20);
        if (phase == 0) secondTick(level, manager, now);
        if ((now + getId()) % 10 == 0) TriceratopsThreats.assess(this, level, manager);
        if (nextChallengeRoll < 0) nextChallengeRoll = now + getRandom().nextInt((int) DAY);
        if (now >= nextChallengeRoll) {
            nextChallengeRoll = now + DAY;
            rollDailyChallenge(level, manager, now);
        }
        boolean chasing = getTarget() != null || fleeFrom != null || inDuel();
        if (isRunning() != chasing) setRunning(chasing);
    }

    private void secondTick(ServerLevel level, HerdManager manager, long now) {
        TriceratopsConfig c = TriceratopsConfig.get();
        hunger = Math.max(0, hunger - c.hungerPerSecond);
        thirst = Math.max(0, thirst - c.thirstPerSecond);
        int second = (int) (now / 20);
        if ((hunger <= 0 || thirst <= 0) && second % 10 == 0 && healthRatio() > 0.25) {
            hurtServer(level, damageSources().starve(), c.starvationDamage);
        } else if (!mortalWound && hunger > 50 && thirst > 50 && second % 10 == 0 && getHealth() < getMaxHealth()) {
            heal(injuryLevel > 0 ? 0.25f : 0.5f);
        }
        if (injuryLevel > 0 && !mortalWound) {
            injuryHealTimer += 20;
            if (injuryHealTimer >= c.injuryHealTicks) {
                injuryLevel--;
                injuryHealTimer = 0;
            }
        }
        if (mortalWound) {
            mortalTimer += 20;
            if (mortalTimer >= c.mortalWoundIntervalTicks) {
                mortalTimer = 0;
                mortalStage++;
                hurtServer(level, damageSources().generic(), HerdRules.mortalWoundDamage(c, mortalStage));
            }
        }
        if (herdId == null && now >= rejoinCooldownUntil && second % 5 == (getId() & 3)) {
            TriceratopsHerding.trySocialize(this, level, manager);
        }
        if (herdId != null && manager.herd(herdId) == null) {
            // Herd vanished (e.g. dimension change): start over as a solitary adult.
            herdId = null;
            setDominant(false);
        }
    }

    /** Daily challenge decision; returns the chance used, or -1 when not applicable. */
    private double rollDailyChallenge(ServerLevel level, HerdManager manager, long now) {
        double chance = challengeChance(manager, now);
        if (chance < 0) return -1;
        TriceratopsEntity dominant = manager.loaded(manager.herd(herdId).dominant());
        boolean go = getRandom().nextDouble() < chance;
        HerdManager.debug("{} daily challenge roll: chance={} -> {}", shortId(), String.format("%.3f", chance), go);
        if (go && fleeFrom == null && getTarget() == null) startDuel(dominant);
        return chance;
    }

    /**
     * Today's chance that this subordinate challenges its dominant, without rolling.
     * Returns -1 when not applicable (female, dominant, solitary, duelling, dominant absent).
     */
    public double challengeChance(HerdManager manager, long now) {
        Herd herd = manager.herd(herdId);
        if (herd == null || !isMale() || isDominant() || inDuel() || herd.dominant() == null) return -1;
        TriceratopsEntity dominant = manager.loaded(herd.dominant());
        if (dominant == null || !dominant.isAlive() || distanceToSqr(dominant) > 48 * 48) return -1;
        TriceratopsConfig c = TriceratopsConfig.get();
        return HerdRules.dailyChallengeChance(c, dominant.condition(), condition(),
                HerdRules.estimatedWinChance(strength(), dominant.strength()),
                now < challengeCooldownUntil,
                now < herd.lastDuelGameTime + c.dominantCooldownDays * DAY);
    }

    // Read-only values for the scanner.
    public int mortalStage() { return mortalStage; }
    public int mortalTimer() { return mortalTimer; }
    public int injuryHealTimer() { return injuryHealTimer; }
    public long nextChallengeRoll() { return nextChallengeRoll; }
    public long rejoinCooldownUntil() { return rejoinCooldownUntil; }

    /** Runs the daily roll now (debug command); returns the chance used, -1 if not applicable. */
    public double forceChallengeRoll() {
        if (!(level() instanceof ServerLevel server)) return -1;
        nextChallengeRoll = server.getGameTime() + DAY;
        return rollDailyChallenge(server, HerdManager.of(server), server.getGameTime());
    }

    public boolean canSocialize(long now) { return herdId == null && now >= rejoinCooldownUntil; }
    public long challengeCooldownUntil() { return challengeCooldownUntil; }
    public void clearChallengeCooldown() { challengeCooldownUntil = 0; }

    // --- Persistence ------------------------------------------------------------
    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putBoolean("Male", isMale());
        out.putBoolean("Dominant", isDominant());
        if (herdId != null) out.store("Herd", UUIDUtil.CODEC, herdId);
        out.putInt("InjuryLevel", injuryLevel);
        out.putInt("InjuryHealTimer", injuryHealTimer);
        out.putBoolean("MortalWound", mortalWound);
        out.putInt("MortalStage", mortalStage);
        out.putInt("MortalTimer", mortalTimer);
        out.putDouble("Hunger", hunger);
        out.putDouble("Thirst", thirst);
        out.putLong("NextChallengeRoll", nextChallengeRoll);
        out.putLong("ChallengeCooldownUntil", challengeCooldownUntil);
        out.putLong("RejoinCooldownUntil", rejoinCooldownUntil);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        setMale(in.getBooleanOr("Male", true));
        entityData.set(DATA_DOMINANT, in.getBooleanOr("Dominant", false));
        herdId = in.read("Herd", UUIDUtil.CODEC).orElse(null);
        injuryLevel = in.getIntOr("InjuryLevel", 0);
        injuryHealTimer = in.getIntOr("InjuryHealTimer", 0);
        mortalWound = in.getBooleanOr("MortalWound", false);
        mortalStage = in.getIntOr("MortalStage", 0);
        mortalTimer = in.getIntOr("MortalTimer", 0);
        hunger = in.getDoubleOr("Hunger", 80);
        thirst = in.getDoubleOr("Thirst", 80);
        nextChallengeRoll = in.getLongOr("NextChallengeRoll", -1);
        challengeCooldownUntil = in.getLongOr("ChallengeCooldownUntil", 0);
        rejoinCooldownUntil = in.getLongOr("RejoinCooldownUntil", 0);
    }

    // --- GeckoLib ---------------------------------------------------------------
    /** Debug: makes clients preview one clip in a loop (empty string = normal behaviour). */
    public void setForcedClip(String clip) {
        forcedClip = clip == null ? "" : clip;
        if (!forcedClip.isEmpty()) triggerAnim("preview", forcedClip);
        else stopTriggeredAnim("preview", null);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<TriceratopsEntity>("movement", 5, test -> {
            TriceratopsEntity e = test.animatable();
            if (e.isDeadOrDying()) return test.setAndContinue(DEATH);
            if (e.isGrazing()) return test.setAndContinue(GRAZE);
            if (test.isMoving()) return test.setAndContinue(e.isRunning() ? RUN : WALK);
            return test.setAndContinue(IDLE);
        }));
        controllers.add(new AnimationController<TriceratopsEntity>("action", 2, test -> PlayState.STOP)
                .triggerableAnim("attack", ATTACK)
                .triggerableAnim("hurt", HURT));
        AnimationController<TriceratopsEntity> preview = new AnimationController<>("preview", 0, test -> PlayState.STOP);
        for (String clip : CLIPS) {
            preview.triggerableAnim(clip, RawAnimation.begin().thenLoop("animation.triceratops." + clip));
        }
        controllers.add(preview);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }
}
