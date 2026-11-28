package fr.azerya.worldgen.triceratops;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Scanner: right-click an adult Triceratops to print all its statistics and AI state in
 * chat (health, injuries, needs, herd, hierarchy, duel odds, behaviour, attributes).
 * Read only: scanning never changes the animal.
 */
public class TriceratopsScannerItem extends Item {
    private static final long DAY = 24000L;

    public TriceratopsScannerItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!(target instanceof TriceratopsEntity t)) return InteractionResult.PASS;
        if (player.level() instanceof ServerLevel level) {
            for (Component line : report(t, level)) player.sendSystemMessage(line);
        }
        return InteractionResult.SUCCESS;
    }

    static java.util.List<Component> report(TriceratopsEntity t, ServerLevel level) {
        TriceratopsConfig c = TriceratopsConfig.get();
        HerdManager manager = HerdManager.of(level);
        long now = level.getGameTime();
        java.util.List<Component> out = new java.util.ArrayList<>();

        String role = t.isDominant() ? "Dominant" : t.isMale() ? "Dominé" : "Femelle";
        out.add(Component.literal("=== Scanner Tricératops " + t.shortId() + " ===").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        out.add(line("Identité", (t.isMale() ? "Mâle" : "Femelle") + " adulte · " + role, ChatFormatting.WHITE));

        // Health and condition
        HerdRules.Condition cond = t.condition();
        out.add(line("Santé", String.format("%.1f / %.0f PV (%.0f %%)", t.getHealth(), t.getMaxHealth(), 100 * t.healthRatio()), healthColor(t.healthRatio()))
                .append(Component.literal(" · " + conditionFr(cond)).withStyle(conditionColor(cond))));
        out.add(line("Force estimée", String.format("%.2f (1,00 = adulte en pleine forme)", t.strength()), ChatFormatting.WHITE));
        String injury = t.injuryLevel() == 0 ? "aucune" : t.injuryLevel() + "/3";
        if (t.injuryLevel() > 0 && !t.hasMortalWound()) {
            injury += String.format(" (guérison d'un niveau dans %s)", duration(c.injuryHealTicks - t.injuryHealTimer()));
        }
        out.add(line("Blessures", injury, t.injuryLevel() > 0 ? ChatFormatting.YELLOW : ChatFormatting.GREEN));
        if (t.hasMortalWound()) {
            int next = t.mortalStage() + 1;
            out.add(line("Blessure mortelle", String.format("stade %d · prochaine perte %.1f PV dans %s · ne guérit pas",
                    t.mortalStage(), HerdRules.mortalWoundDamage(c, next), duration(c.mortalWoundIntervalTicks - t.mortalTimer())), ChatFormatting.DARK_RED));
        }

        // Needs
        out.add(line("Faim", need(t.hunger(), c.needThreshold), needColor(t.hunger(), c.needThreshold)));
        out.add(line("Soif", need(t.thirst(), c.needThreshold), needColor(t.thirst(), c.needThreshold)));

        // Herd
        Herd herd = manager.herd(t.herdId());
        if (herd == null) {
            long wait = t.rejoinCooldownUntil() - now;
            out.add(line("Troupeau", "solitaire" + (wait > 0 ? " · cherchera un troupeau dans " + duration(wait) : " · cherche un troupeau"), ChatFormatting.GRAY));
        } else {
            out.add(line("Troupeau", String.format("%s · %d/%d mâles · %d/%d femelles",
                    herd.id().toString().substring(0, 8), herd.males().size(), c.maxMales, herd.females().size(), c.maxFemales), ChatFormatting.AQUA));
            TriceratopsEntity leader = manager.leader(herd);
            if (leader != null && leader != t) {
                out.add(line("Chef suivi", String.format("%s à %.0f blocs", leader.shortId(), Math.sqrt(t.distanceToSqr(leader))), ChatFormatting.AQUA));
            } else if (leader == t) {
                out.add(line("Chef suivi", "c'est lui qui mène le troupeau", ChatFormatting.AQUA));
            }
            if (herd.dominant() != null && !t.isDominant()) {
                TriceratopsEntity dom = manager.loaded(herd.dominant());
                String domInfo = dom == null ? shortId(herd.dominant()) + " (non chargé)"
                        : String.format("%s · %.0f %% PV · %s", dom.shortId(), 100 * dom.healthRatio(), conditionFr(dom.condition()));
                out.add(line("Dominant", domInfo, ChatFormatting.AQUA));
            }
        }

        // Hierarchy
        if (t.isMale() && herd != null) {
            if (t.isDominant()) {
                long protect = herd.lastDuelGameTime + c.dominantCooldownDays * DAY - now;
                out.add(line("Hiérarchie", protect > 0 ? "protégé des défis encore " + duration(protect) : "peut être défié", ChatFormatting.LIGHT_PURPLE));
            } else {
                double chance = t.challengeChance(manager, now);
                long cooldown = t.challengeCooldownUntil() - now;
                String text = chance < 0 ? "pas de défi possible maintenant" : String.format("chance de défier aujourd'hui : %.1f %%", 100 * chance);
                if (cooldown > 0) text += " · repos après duel : " + duration(cooldown);
                long nextRoll = t.nextChallengeRoll() - now;
                if (nextRoll > 0) text += " · prochain tirage dans " + duration(nextRoll);
                out.add(line("Hiérarchie", text, ChatFormatting.LIGHT_PURPLE));
            }
        }

        // Behaviour
        String behaviour;
        if (t.isDeadOrDying()) behaviour = "mort";
        else if (t.inDuel()) behaviour = "en duel contre " + t.duelOpponent().shortId();
        else if (t.fleeFrom != null) behaviour = "fuit " + name(t.fleeFrom);
        else if (t.getTarget() != null) behaviour = "combat " + name(t.getTarget());
        else if (t.isGrazing()) behaviour = "broute / boit";
        else if (t.getNavigation().isInProgress()) behaviour = "se déplace";
        else behaviour = "calme";
        out.add(line("Comportement", behaviour, ChatFormatting.WHITE));
        HerdManager.Alarm alarm = manager.alarm(t.herdId());
        if (alarm != null) out.add(line("Alerte troupeau", name(alarm.threat()), ChatFormatting.RED));

        // Attributes and position
        out.add(line("Attributs", String.format("vitesse %.2f · attaque %.1f · armure %.0f · résistance au recul %.0f %%",
                t.getAttributeValue(Attributes.MOVEMENT_SPEED), t.getAttributeValue(Attributes.ATTACK_DAMAGE),
                t.getAttributeValue(Attributes.ARMOR), 100 * t.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)), ChatFormatting.GRAY));
        Vec3 p = t.position();
        out.add(line("Position", String.format("%.0f %.0f %.0f · UUID %s", p.x, p.y, p.z, t.getUUID()), ChatFormatting.DARK_GRAY));
        return out;
    }

    private static MutableComponent line(String label, String value, ChatFormatting color) {
        return Component.literal(label + " : ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(value).withStyle(color));
    }

    private static String need(double value, double threshold) {
        return String.format("%.0f / 100", value) + (value < threshold ? " · prioritaire" : "");
    }

    private static ChatFormatting needColor(double value, double threshold) {
        return value <= 0 ? ChatFormatting.DARK_RED : value < threshold ? ChatFormatting.YELLOW : ChatFormatting.GREEN;
    }

    private static ChatFormatting healthColor(double ratio) {
        return ratio < 0.4 ? ChatFormatting.RED : ratio < 0.75 ? ChatFormatting.YELLOW : ChatFormatting.GREEN;
    }

    private static String conditionFr(HerdRules.Condition c) {
        return switch (c) {
            case HEALTHY -> "sain";
            case LIGHT -> "légèrement blessé";
            case SEVERE -> "gravement blessé";
        };
    }

    private static ChatFormatting conditionColor(HerdRules.Condition c) {
        return switch (c) {
            case HEALTHY -> ChatFormatting.GREEN;
            case LIGHT -> ChatFormatting.YELLOW;
            case SEVERE -> ChatFormatting.RED;
        };
    }

    /** Ticks as a readable game duration ("2 j 3 h" in Minecraft days and hours, or minutes/seconds). */
    static String duration(long ticks) {
        if (ticks <= 0) return "0 s";
        if (ticks >= DAY) return String.format("%d j %d h", ticks / DAY, (ticks % DAY) / 1000);
        long seconds = ticks / 20;
        return seconds >= 60 ? String.format("%d min %d s", seconds / 60, seconds % 60) : seconds + " s";
    }

    private static String name(LivingEntity e) {
        return e.getName().getString();
    }

    private static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }
}
