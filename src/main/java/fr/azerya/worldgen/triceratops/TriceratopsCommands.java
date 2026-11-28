package fr.azerya.worldgen.triceratops;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import fr.azerya.worldgen.AzeryaWorldgen;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * {@code /triceratops ...} test and debug commands (game master level).
 * <ul>
 *   <li>{@code spawn <male|female> [count]} and {@code group <males> <females>}: solitary adults that form herds by themselves</li>
 *   <li>{@code scan}: full scanner report of the nearest adult; {@code info}: one-line state; {@code herds}: every loaded herd</li>
 *   <li>{@code challenge}: runs the daily challenge roll now; {@code duel}: forces a duel in the nearest herd</li>
 *   <li>{@code wound <none|light|severe|mortal>}, {@code needs <hunger> <thirst>}</li>
 *   <li>{@code predator <type> <count>}: hostile mobs that target the nearest adult</li>
 *   <li>{@code anim <clip|none>}: loops one V10 clip on the nearest adult for visual checks</li>
 *   <li>{@code debug <on|off>}: decision logs</li>
 * </ul>
 */
final class TriceratopsCommands {
    private TriceratopsCommands() {}

    static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("triceratops")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("spawn")
                        .then(Commands.argument("sex", StringArgumentType.word())
                                .executes(ctx -> spawn(ctx, StringArgumentType.getString(ctx, "sex"), 1))
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 16))
                                        .executes(ctx -> spawn(ctx, StringArgumentType.getString(ctx, "sex"), IntegerArgumentType.getInteger(ctx, "count"))))))
                .then(Commands.literal("group")
                        .then(Commands.argument("males", IntegerArgumentType.integer(0, 8))
                                .then(Commands.argument("females", IntegerArgumentType.integer(0, 12))
                                        .executes(ctx -> group(ctx, IntegerArgumentType.getInteger(ctx, "males"), IntegerArgumentType.getInteger(ctx, "females"))))))
                .then(Commands.literal("info").executes(TriceratopsCommands::info))
                .then(Commands.literal("herds").executes(TriceratopsCommands::herds))
                .then(Commands.literal("scan").executes(TriceratopsCommands::scan))
                .then(Commands.literal("challenge").executes(TriceratopsCommands::challenge))
                .then(Commands.literal("duel").executes(TriceratopsCommands::duel))
                .then(Commands.literal("wound")
                        .then(Commands.argument("level", StringArgumentType.word()).executes(TriceratopsCommands::wound)))
                .then(Commands.literal("needs")
                        .then(Commands.argument("hunger", IntegerArgumentType.integer(0, 100))
                                .then(Commands.argument("thirst", IntegerArgumentType.integer(0, 100)).executes(TriceratopsCommands::needs))))
                .then(Commands.literal("predator")
                        .then(Commands.argument("type", StringArgumentType.word())
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 12)).executes(TriceratopsCommands::predator))))
                .then(Commands.literal("anim")
                        .then(Commands.argument("clip", StringArgumentType.word()).executes(TriceratopsCommands::anim)))
                .then(Commands.literal("debug")
                        .then(Commands.argument("state", StringArgumentType.word()).executes(ctx -> {
                            boolean on = StringArgumentType.getString(ctx, "state").equals("on");
                            TriceratopsConfig.get().debugLogging = on;
                            return ok(ctx, "Triceratops debug logs " + (on ? "on" : "off"));
                        }))));
    }

    private static int spawn(CommandContext<CommandSourceStack> ctx, String sex, int count) {
        boolean male = sex.startsWith("m");
        for (int i = 0; i < count; i++) spawnOne(ctx.getSource(), male, i, count);
        return ok(ctx, "Spawned " + count + " " + (male ? "male" : "female") + " Triceratops");
    }

    private static int group(CommandContext<CommandSourceStack> ctx, int males, int females) {
        int total = males + females;
        for (int i = 0; i < total; i++) spawnOne(ctx.getSource(), i < males, i, total);
        return ok(ctx, "Spawned " + males + " males and " + females + " females (solitary, they group by themselves)");
    }

    static TriceratopsEntity spawnOne(CommandSourceStack src, boolean male, int index, int total) {
        ServerLevel level = src.getLevel();
        Vec3 origin = src.getPosition();
        double angle = 2 * Math.PI * index / Math.max(1, total);
        double radius = total > 1 ? 4 + total * 0.8 : 3;
        int x = (int) Math.floor(origin.x + Math.cos(angle) * radius);
        int z = (int) Math.floor(origin.z + Math.sin(angle) * radius);
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
        TriceratopsEntity e = TriceratopsMod.TRICERATOPS.create(level, EntitySpawnReason.COMMAND);
        if (e == null) return null;
        e.snapTo(new Vec3(top.getX() + 0.5, top.getY(), top.getZ() + 0.5));
        e.finalizeSpawn(level, level.getCurrentDifficultyAt(top), EntitySpawnReason.COMMAND, null);
        e.setMale(male);
        level.addFreshEntity(e);
        AzeryaWorldgen.LOGGER.info("[Triceratops] spawned {} {} at {}", male ? "male" : "female", e.shortId(), top.toShortString());
        return e;
    }

    private static TriceratopsEntity nearest(CommandSourceStack src) {
        Vec3 p = src.getPosition();
        List<TriceratopsEntity> list = src.getLevel().getEntitiesOfClass(TriceratopsEntity.class,
                new net.minecraft.world.phys.AABB(p, p).inflate(48), TriceratopsEntity::isAlive);
        return list.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        TriceratopsEntity e = nearest(ctx.getSource());
        if (e == null) return fail(ctx, "No Triceratops within 48 blocks");
        HerdManager m = HerdManager.of(ctx.getSource().getLevel());
        Herd herd = m.herd(e.herdId());
        String text = String.format("%s %s %s | herd %s | health %.1f/%.0f (%s) injury %d%s | hunger %.0f thirst %.0f | %s",
                e.shortId(), e.isMale() ? "male" : "female",
                e.isDominant() ? "DOMINANT" : e.isMale() ? "subordinate" : "",
                herd == null ? "none" : herd.toString(),
                e.getHealth(), e.getMaxHealth(), e.condition(), e.injuryLevel(), e.hasMortalWound() ? " MORTAL" : "",
                e.hunger(), e.thirst(),
                e.inDuel() ? "duelling " + e.duelOpponent().shortId() : e.fleeFrom != null ? "fleeing" : e.getTarget() != null ? "fighting" : e.isGrazing() ? "grazing" : "calm");
        AzeryaWorldgen.LOGGER.info("[Triceratops] info {}", text);
        return ok(ctx, text);
    }

    private static int scan(CommandContext<CommandSourceStack> ctx) {
        TriceratopsEntity e = nearest(ctx.getSource());
        if (e == null) return fail(ctx, "No Triceratops within 48 blocks");
        for (Component line : TriceratopsScannerItem.report(e, ctx.getSource().getLevel())) {
            ctx.getSource().sendSuccess(() -> line, false);
            AzeryaWorldgen.LOGGER.info("[Triceratops] scan {}", line.getString());
        }
        return 1;
    }

    private static int herds(CommandContext<CommandSourceStack> ctx) {
        HerdManager m = HerdManager.of(ctx.getSource().getLevel());
        StringBuilder sb = new StringBuilder("Herds: " + m.herds().size());
        for (Herd h : m.herds()) {
            sb.append("\n ").append(h);
            Vec3 c = m.center(h);
            if (c != null) sb.append(String.format(" center %.0f %.0f %.0f", c.x, c.y, c.z));
        }
        AzeryaWorldgen.LOGGER.info("[Triceratops] {}", sb.toString().replace('\n', ';'));
        return ok(ctx, sb.toString());
    }

    private static int challenge(CommandContext<CommandSourceStack> ctx) {
        HerdManager m = HerdManager.of(ctx.getSource().getLevel());
        StringBuilder sb = new StringBuilder();
        for (Herd h : m.herds()) {
            for (UUID id : h.subordinates()) {
                TriceratopsEntity e = m.loaded(id);
                if (e == null) continue;
                double chance = e.forceChallengeRoll();
                sb.append(String.format("%s chance %.3f%s; ", e.shortId(), chance, e.inDuel() ? " -> DUEL" : ""));
            }
        }
        String text = sb.isEmpty() ? "No subordinate male loaded" : sb.toString();
        AzeryaWorldgen.LOGGER.info("[Triceratops] challenge roll {}", text);
        return ok(ctx, text);
    }

    private static int duel(CommandContext<CommandSourceStack> ctx) {
        TriceratopsEntity e = nearest(ctx.getSource());
        HerdManager m = HerdManager.of(ctx.getSource().getLevel());
        Herd herd = e == null ? null : m.herd(e.herdId());
        if (herd == null || herd.dominant() == null || herd.subordinates().isEmpty()) return fail(ctx, "Nearest herd has no dominant and subordinate pair");
        TriceratopsEntity dominant = m.loaded(herd.dominant());
        TriceratopsEntity challenger = m.loaded(herd.subordinates().get(0));
        if (dominant == null || challenger == null || !challenger.startDuel(dominant)) return fail(ctx, "Duel could not start");
        return ok(ctx, "Duel: " + challenger.shortId() + " challenges " + dominant.shortId());
    }

    private static int wound(CommandContext<CommandSourceStack> ctx) {
        TriceratopsEntity e = nearest(ctx.getSource());
        if (e == null) return fail(ctx, "No Triceratops within 48 blocks");
        String level = StringArgumentType.getString(ctx, "level");
        switch (level) {
            case "none" -> { e.setInjury(0, false); e.setHealth(e.getMaxHealth()); }
            case "light" -> { e.setInjury(1, false); e.setHealth(e.getMaxHealth() * 0.6f); }
            case "severe" -> { e.setInjury(2, false); e.setHealth(e.getMaxHealth() * 0.3f); }
            case "mortal" -> e.setInjury(e.injuryLevel(), true);
            default -> { return fail(ctx, "none|light|severe|mortal"); }
        }
        return ok(ctx, e.shortId() + " is now " + e.condition());
    }

    private static int needs(CommandContext<CommandSourceStack> ctx) {
        TriceratopsEntity e = nearest(ctx.getSource());
        if (e == null) return fail(ctx, "No Triceratops within 48 blocks");
        e.setNeeds(IntegerArgumentType.getInteger(ctx, "hunger"), IntegerArgumentType.getInteger(ctx, "thirst"));
        return ok(ctx, e.shortId() + " hunger/thirst set");
    }

    private static int predator(CommandContext<CommandSourceStack> ctx) {
        TriceratopsEntity target = nearest(ctx.getSource());
        if (target == null) return fail(ctx, "No Triceratops within 48 blocks");
        String type = StringArgumentType.getString(ctx, "type");
        EntityType<? extends Mob> entityType = switch (type) {
            case "ravager" -> EntityTypes.RAVAGER;
            case "wolf" -> EntityTypes.WOLF;
            case "vindicator" -> EntityTypes.VINDICATOR;
            default -> EntityTypes.ZOMBIE;
        };
        int count = IntegerArgumentType.getInteger(ctx, "count");
        ServerLevel level = ctx.getSource().getLevel();
        for (int i = 0; i < count; i++) {
            Mob mob = entityType.create(level, EntitySpawnReason.COMMAND);
            if (mob == null) continue;
            double a = 2 * Math.PI * i / count;
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    BlockPos.containing(target.getX() + Math.cos(a) * 9, 0, target.getZ() + Math.sin(a) * 9));
            mob.snapTo(new Vec3(top.getX() + 0.5, top.getY(), top.getZ() + 0.5));
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(top), EntitySpawnReason.COMMAND, null);
            mob.setPersistenceRequired();
            mob.setTarget(target);
            level.addFreshEntity(mob);
        }
        AzeryaWorldgen.LOGGER.info("[Triceratops] predator test: {} x{} targeting {}", type, count, target.shortId());
        return ok(ctx, count + " " + type + " now target " + target.shortId());
    }

    private static int anim(CommandContext<CommandSourceStack> ctx) {
        TriceratopsEntity e = nearest(ctx.getSource());
        if (e == null) return fail(ctx, "No Triceratops within 48 blocks");
        String clip = StringArgumentType.getString(ctx, "clip");
        if (clip.equals("none")) {
            e.setForcedClip("");
            e.setNoAi(false);
            return ok(ctx, "Animation preview stopped");
        }
        if (!TriceratopsEntity.CLIPS.contains(clip)) return fail(ctx, "Clips: " + TriceratopsEntity.CLIPS + " or none");
        e.setNoAi(true);
        e.setForcedClip(clip);
        return ok(ctx, "Looping animation.triceratops." + clip + " on " + e.shortId() + " (AI paused; 'anim none' to resume)");
    }

    private static int ok(CommandContext<CommandSourceStack> ctx, String text) {
        ctx.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String text) {
        ctx.getSource().sendFailure(Component.literal(text));
        return 0;
    }
}
