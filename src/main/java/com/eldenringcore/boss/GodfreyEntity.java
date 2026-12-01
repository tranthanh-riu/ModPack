package com.eldenringcore.boss;

import com.eldenringcore.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Godfrey, First Elden Lord / Hoarah Loux, Warrior (Leyndell side boss).
 * <ul>
 *   <li>Phase 1 (Godfrey, great axe): axe cleave -> backswing -> overhead chop combo (the chop lands on a marked
 *   spot and sends rock bursts forward), earthshaker stomp (warning ring, stomp, then three expanding
 *   shockwave rings you can jump), lion-claw leap onto a marked landing spot, warcry (temporary Resistance II).</li>
 *   <li>Phase 2 (Hoarah Loux, below 50% HP, unarmed): Hoarah earthshaker (rush, slam, expanding rings),
 *   grab slam (catches a player in front, lifts and slams; whiff = long punish window), wrestler suplex
 *   earthshaker (grab, leap, slam + shockwaves on a marked ring), rush combo (three dashing blows chaining
 *   into grab or earthshaker). Stomp and warcry stay available. Healing is punished.</li>
 * </ul>
 */
public class GodfreyEntity extends EldenBossEntity {

    /** Great-axe moves Hoarah Loux no longer uses. */
    private static final Set<String> AXE_MOVES = Set.of("axe_cleave", "axe_backswing", "axe_overhead", "lion_claw");

    private Vec3 marked;
    private Vec3 lineDir;
    private LivingEntity grabbed;
    private int warcryCooldown = 0;

    public GodfreyEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level,
                Component.literal("Godfrey, First Elden Lord").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                BossEvent.BossBarColor.YELLOW);
        this.maxPoise = 180.0f;
        this.currentPoise = 180.0f;
        this.xpReward = 1900;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 1350.0)
                .add(Attributes.MOVEMENT_SPEED, 0.34)
                .add(Attributes.ATTACK_DAMAGE, 24.0)
                .add(Attributes.ARMOR, 15.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 52.0);
    }

    @Override
    protected String getVictoryBannerText() {
        return "LEGEND FELLED";
    }

    @Override
    protected void initMoveset() {
        // ---------------------------------------------------------------- Phase 1: Godfrey (great axe)
        // 1. Axe cleave: wide horizontal cleave; often chains into the backswing.
        this.moveset.add(new BossAttackMove(
                "axe_cleave", "animation.godfrey.axe_cleave",
                18, 10, 18, 0.0, 6.0, 24.0f, false, 32,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 3) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_STRONG, 2.0f, 0.5f);
                        boss.performArcHitbox(6.2, 140.0, 24.0f, 1.3, ParticleTypes.CRIT);
                    }
                    if (t == 8 && target != null && boss.getRandom().nextFloat() < 0.55f) {
                        boss.queueFollowUp("axe_backswing");
                    }
                }
        ));

        // 2. Backswing (combo only): fast return sweep, may chain into the overhead chop.
        this.moveset.add(new BossAttackMove(
                "axe_backswing", "obliterate",
                6, 10, 16, 0.0, 7.0, 20.0f, false, 0,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 3) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.0f, 0.6f);
                        boss.performArcHitbox(6.0, 160.0, 20.0f, 1.0, ParticleTypes.SWEEP_ATTACK);
                    }
                    if (t == 8 && target != null && boss.getRandom().nextFloat() < 0.45f) {
                        boss.queueFollowUp("axe_overhead");
                    }
                }
        ));

        // 3. Overhead chop: the impact spot is ringed 12 ticks ahead, then rock bursts run forward along a marked line.
        this.moveset.add(new BossAttackMove(
                "axe_overhead", "mace_of_spades",
                10, 24, 24, 0.0, 8.0, 28.0f, false, 12,
                (boss, target) -> {
                    GodfreyEntity g = (GodfreyEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1) {
                        g.lineDir = forward(boss);
                        g.marked = boss.position().add(g.lineDir.scale(3.5));
                    }
                    if (g.marked == null || g.lineDir == null) {
                        return;
                    }
                    if (t < 12 && t % 2 == 1) {
                        boss.groundTelegraph(g.marked, 2.6, ParticleTypes.CRIT);
                        for (int k = 1; k <= 3; k++) {
                            boss.groundTelegraph(g.marked.add(g.lineDir.scale(2.5 * k)), 1.6, ParticleTypes.SMOKE);
                        }
                    }
                    if (t == 12) {
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 2.0f, 0.7f);
                        g.blast(g.marked, 2.6, 28.0f, 1.0, ParticleTypes.EXPLOSION);
                        Vec3 origin = g.marked;
                        Vec3 dir = g.lineDir;
                        for (int k = 1; k <= 3; k++) {
                            Vec3 at = origin.add(dir.scale(2.5 * k));
                            boss.schedule(k * 3, () -> {
                                boss.playSound(SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, 1.4f, 0.6f);
                                g.blast(at, 1.8, 14.0f, 0.6, ParticleTypes.CAMPFIRE_COSY_SMOKE);
                            });
                        }
                    }
                }
        ));

        // 4. Earthshaker stomp (both phases): warning ring, stomp, then three expanding shockwave rings (jump them).
        this.moveset.add(new BossAttackMove(
                "earthshaker_stomp", "animation.godfrey.stomp",
                12, 30, 20, 0.0, 14.0, 18.0f, false, 28,
                (boss, target) -> {
                    GodfreyEntity g = (GodfreyEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1) {
                        g.marked = boss.position();
                    }
                    if (g.marked == null) {
                        return;
                    }
                    if (t < 12 && t % 2 == 1) {
                        boss.groundTelegraph(g.marked, 3.5, ParticleTypes.CRIT);
                    }
                    if (t == 12) {
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 2.0f, 0.6f);
                        g.blast(g.marked, 3.5, 20.0f, 1.3, ParticleTypes.EXPLOSION);
                        Vec3 c = g.marked;
                        for (int i = 0; i < 3; i++) {
                            double rad = 6.0 + i * 3.0;
                            boss.schedule(3 + i * 3, () -> g.shockRing(c, rad, 1.5, 16.0f));
                        }
                    }
                }
        ));

        // 5. Lion claw: forward flip onto the player's marked position.
        this.moveset.add(new BossAttackMove(
                "lion_claw", "rupture",
                14, 22, 22, 5.0, 16.0, 26.0f, false, 20,
                (boss, target) -> {
                    GodfreyEntity g = (GodfreyEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1 && target != null) {
                        g.marked = target.position();
                        Vec3 leap = g.marked.subtract(boss.position()).multiply(1, 0, 1);
                        boss.setDeltaMovement(leap.x * 0.1, 0.9, leap.z * 0.1);
                        boss.playSound(SoundEvents.RAVAGER_ROAR, 1.8f, 0.8f);
                    }
                    if (g.marked == null) {
                        return;
                    }
                    if (t < 14 && t % 2 == 0) {
                        boss.groundTelegraph(g.marked, 3.5, ParticleTypes.CRIT);
                    }
                    if (t == 14) {
                        Vec3 m = g.marked;
                        boss.teleportTo(m.x, m.y, m.z);
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 2.0f, 0.8f);
                        g.blast(m, 3.5, 26.0f, 1.5, ParticleTypes.EXPLOSION);
                    }
                    if (t == 18 && target != null && boss.getRandom().nextFloat() < 0.5f) {
                        boss.queueFollowUp("earthshaker_stomp");
                    }
                }
        ));

        // 6. Warcry (both phases, cooldown): roar shove + Resistance II (and Speed in phase 2) for 10 s.
        this.moveset.add(new BossAttackMove(
                "warcry", "unbreakable",
                10, 16, 12, 0.0, 20.0, 6.0f, false, 14,
                (boss, target) -> {
                    GodfreyEntity g = (GodfreyEntity) boss;
                    int t = boss.getStateTick();
                    if (t < 12 && t % 2 == 1) {
                        boss.groundTelegraph(boss.position(), 4.0, ParticleTypes.CRIT);
                    }
                    if (t == 12) {
                        g.warcryCooldown = 500;
                        boss.playSound(SoundEvents.RAVAGER_ROAR, 2.5f, 0.5f);
                        boss.performAoeHitbox(4.0, 6.0f, 2.2, ParticleTypes.CLOUD);
                        boss.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 1));
                        if (boss.isPhaseTwo()) {
                            boss.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 200, 0));
                        }
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.ANGRY_VILLAGER, boss.getX(), boss.getY() + 2.5, boss.getZ(), 8, 0.6, 0.4, 0.6, 0.0);
                        }
                    }
                }
        ));

        // ---------------------------------------------------------------- Phase 2: Hoarah Loux, Warrior
        // 7. Hoarah earthshaker: rush, slam (ring follows him during the rush), then four expanding rings.
        this.moveset.add(new BossAttackMove(
                "hoarah_earthshaker", "animation.godfrey.earthshaker",
                16, 30, 22, 0.0, 16.0, 30.0f, true, 26,
                (boss, target) -> {
                    GodfreyEntity g = (GodfreyEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1 && target != null) {
                        Vec3 rush = target.position().subtract(boss.position()).multiply(1, 0, 1);
                        if (rush.lengthSqr() > 1.0E-4) {
                            rush = rush.normalize();
                            boss.setDeltaMovement(rush.x * 1.7, 0.2, rush.z * 1.7);
                        }
                        boss.playSound(SoundEvents.RAVAGER_ROAR, 2.2f, 0.6f);
                    }
                    if (t < 10 && t % 2 == 1) {
                        boss.groundTelegraph(boss.position(), 6.0, ParticleTypes.CRIT);
                    }
                    if (t == 10) {
                        g.marked = boss.position();
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 2.2f, 0.45f);
                        g.blast(g.marked, 6.0, 26.0f, 1.6, ParticleTypes.CAMPFIRE_COSY_SMOKE);
                        Vec3 c = g.marked;
                        for (int i = 0; i < 4; i++) {
                            double rad = 8.5 + i * 2.5;
                            boss.schedule(3 + i * 3, () -> g.shockRing(c, rad, 1.5, 22.0f));
                        }
                    }
                    if (t == 26 && target != null && boss.getRandom().nextFloat() < 0.3f) {
                        boss.queueFollowUp("grab_slam");
                    }
                }
        ));

        // 8. Grab slam: lunge and catch a player in front, lift and slam them. A whiff leaves a long opening.
        this.moveset.add(new BossAttackMove(
                "grab_slam", "blinding_reflection",
                14, 30, 28, 0.0, 7.0, 30.0f, true, 22,
                (boss, target) -> {
                    GodfreyEntity g = (GodfreyEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1) {
                        g.grabbed = null;
                        if (target != null) {
                            Vec3 lunge = target.position().subtract(boss.position()).multiply(1, 0, 1);
                            if (lunge.lengthSqr() > 1.0E-4) {
                                lunge = lunge.normalize();
                                boss.setDeltaMovement(lunge.x * 0.9, 0.05, lunge.z * 0.9);
                            }
                        }
                    }
                    if (t == 6) {
                        g.tryGrab(target, 4.0, 100.0);
                    }
                    if (g.grabbed == null) {
                        return;
                    }
                    if (t > 6 && t < 22) {
                        g.holdGrabbed(1.6, 1.0 + (t - 6) * 0.08);
                        if (t % 2 == 0) {
                            boss.groundTelegraph(boss.position(), 4.5, ParticleTypes.CRIT);
                        }
                    }
                    if (t == 22) {
                        LivingEntity victim = g.grabbed;
                        g.grabbed = null;
                        Vec3 front = boss.position().add(forward(boss).scale(1.6));
                        victim.teleportTo(front.x, boss.getY(), front.z);
                        victim.hurt(boss.damageSources().mobAttack(boss), 30.0f);
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 2.2f, 0.5f);
                        g.blast(boss.position(), 4.5, 14.0f, 1.2, ParticleTypes.EXPLOSION);
                    }
                    if (t == 24 && target != null && boss.getRandom().nextFloat() < 0.35f) {
                        boss.queueFollowUp("hoarah_earthshaker");
                    }
                }
        ));

        // 9. Wrestler suplex earthshaker: grab attempt, leap (landing ring), slam + four expanding shockwaves.
        //    Lands even on a whiff, so the ring and the waves always matter.
        this.moveset.add(new BossAttackMove(
                "suplex_earthshaker", "animation.godfrey.earthshaker",
                14, 34, 24, 0.0, 10.0, 32.0f, true, 18,
                (boss, target) -> {
                    GodfreyEntity g = (GodfreyEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1) {
                        g.grabbed = null;
                    }
                    if (t == 4) {
                        g.tryGrab(target, 4.5, 120.0);
                    }
                    if (t == 5) {
                        g.marked = boss.position();
                        boss.setDeltaMovement(0, 1.1, 0);
                        boss.playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.8f, 0.6f);
                    }
                    if (g.marked == null) {
                        return;
                    }
                    if (t >= 5 && t < 22) {
                        if (t % 2 == 1) {
                            boss.groundTelegraph(g.marked, 5.0, ParticleTypes.CRIT);
                        }
                        if (g.grabbed != null) {
                            g.holdGrabbed(0.0, 2.6);
                        }
                    }
                    if (t == 18) {
                        boss.setDeltaMovement(0, -1.6, 0);
                    }
                    if (t == 22) {
                        Vec3 c = g.marked;
                        boss.teleportTo(c.x, c.y, c.z);
                        if (g.grabbed != null) {
                            LivingEntity victim = g.grabbed;
                            g.grabbed = null;
                            victim.teleportTo(c.x, c.y, c.z);
                            victim.hurt(boss.damageSources().mobAttack(boss), 32.0f);
                            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 2));
                        }
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 2.5f, 0.35f);
                        g.blast(c, 5.0, 22.0f, 1.6, ParticleTypes.EXPLOSION_EMITTER);
                        for (int i = 0; i < 4; i++) {
                            double rad = 7.0 + i * 3.0;
                            boss.schedule(3 + i * 3, () -> g.shockRing(c, rad, 1.5, 18.0f));
                        }
                    }
                }
        ));

        // 10. Rush combo: three dashing blows (the last launches); chains into the grab or the earthshaker.
        this.moveset.add(new BossAttackMove(
                "rush_combo", "obliterate",
                10, 26, 18, 2.0, 12.0, 18.0f, true, 26,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if ((t == 1 || t == 9 || t == 17) && target != null) {
                        Vec3 dash = target.position().subtract(boss.position()).multiply(1, 0, 1);
                        if (dash.lengthSqr() > 1.0E-4) {
                            dash = dash.normalize();
                            boss.setDeltaMovement(dash.x * 1.3, 0.1, dash.z * 1.3);
                        }
                        boss.playSound(SoundEvents.RAVAGER_ATTACK, 1.8f, 0.8f);
                    }
                    if (t == 4 || t == 12) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 2.0f, 0.6f);
                        boss.performArcHitbox(4.0, 120.0, 16.0f, 0.4, ParticleTypes.CRIT);
                    }
                    if (t == 20) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_STRONG, 2.0f, 0.5f);
                        boss.performArcHitbox(4.2, 120.0, 22.0f, 1.4, ParticleTypes.EXPLOSION);
                    }
                    if (t == 23 && target != null) {
                        float roll = boss.getRandom().nextFloat();
                        if (roll < 0.35f) {
                            boss.queueFollowUp("grab_slam");
                        } else if (roll < 0.6f) {
                            boss.queueFollowUp("hoarah_earthshaker");
                        }
                    }
                }
        ));
    }

    // ------------------------------------------------------------------------------------------------ AI hooks

    @Override
    public void customServerAiStep() {
        super.customServerAiStep();
        if (this.warcryCooldown > 0) {
            this.warcryCooldown--;
        }
        if (this.getBossState() != BossState.ATTACKING) {
            this.grabbed = null; // a stagger or phase change breaks any hold
        }
    }

    /** Phase filter (no axe as Hoarah Loux), warcry cooldown, and heal punish. */
    @Override
    protected BossAttackMove pickMove(double distSqr) {
        LivingEntity target = this.getTarget();
        if (target != null && target.isUsingItem()) {
            String punish = this.isPhaseTwo() ? "rush_combo" : "lion_claw";
            for (BossAttackMove move : this.moveset) {
                if (move.id().equals(punish) && move.canUse(this, distSqr)) {
                    return move;
                }
            }
        }
        List<BossAttackMove> valid = new ArrayList<>();
        int total = 0;
        for (BossAttackMove move : this.moveset) {
            if (move.weight() <= 0 || !move.canUse(this, distSqr)) {
                continue;
            }
            if (this.isPhaseTwo() && AXE_MOVES.contains(move.id())) {
                continue;
            }
            if (move.id().equals("warcry")
                    && (this.warcryCooldown > 0 || this.hasEffect(MobEffects.DAMAGE_RESISTANCE))) {
                continue;
            }
            valid.add(move);
            total += move.weight();
        }
        if (total <= 0) {
            return null;
        }
        int roll = this.random.nextInt(total);
        int cumulative = 0;
        for (BossAttackMove move : valid) {
            cumulative += move.weight();
            if (roll < cumulative) {
                return move;
            }
        }
        return valid.get(0);
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static Vec3 forward(EldenBossEntity boss) {
        Vec3 look = boss.getLookAngle().multiply(1, 0, 1);
        return look.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : look.normalize();
    }

    /** Catches the target if it is within {@code reach} and inside the front cone. */
    private void tryGrab(LivingEntity target, double reach, double coneDegrees) {
        if (target == null || !target.isAlive()) {
            this.playSound(SoundEvents.PLAYER_ATTACK_NODAMAGE, 1.6f, 0.6f);
            return;
        }
        Vec3 to = target.position().subtract(this.position()).multiply(1, 0, 1);
        double dist = to.length();
        boolean inCone = dist < 0.5 || forward(this).dot(to.normalize()) >= Math.cos(Math.toRadians(coneDegrees * 0.5));
        if (dist <= reach && inCone && Math.abs(target.getY() - this.getY()) < 2.5) {
            this.grabbed = target;
            this.playSound(SoundEvents.IRON_GOLEM_ATTACK, 2.0f, 0.6f);
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 4));
            if (this.level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + 1.0, target.getZ(), 15, 0.3, 0.5, 0.3, 0.2);
            }
        } else {
            this.playSound(SoundEvents.PLAYER_ATTACK_NODAMAGE, 1.6f, 0.6f);
        }
    }

    /** Pins the grabbed entity in front of / above the boss. */
    private void holdGrabbed(double ahead, double up) {
        LivingEntity victim = this.grabbed;
        if (victim == null || !victim.isAlive()) {
            this.grabbed = null;
            return;
        }
        Vec3 at = this.position().add(forward(this).scale(ahead)).add(0, up, 0);
        victim.teleportTo(at.x, at.y, at.z);
        victim.setDeltaMovement(Vec3.ZERO);
        victim.hurtMarked = true;
        victim.fallDistance = 0.0f;
    }

    private List<LivingEntity> victims(Vec3 at, double inner, double outer, boolean groundedOnly) {
        AABB box = new AABB(at, at).inflate(outer, 3.0, outer);
        return this.level().getEntitiesOfClass(LivingEntity.class, box, e -> {
            if (e == this || !e.isAlive()) {
                return false;
            }
            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) {
                return false;
            }
            if (groundedOnly && !e.onGround()) {
                return false; // shockwaves can be jumped
            }
            double d = Math.sqrt(e.position().subtract(at).horizontalDistanceSqr());
            return d >= inner && d <= outer;
        });
    }

    private void hit(LivingEntity e, Vec3 from, float damage, double knockback) {
        e.hurt(this.damageSources().mobAttack(this), damage);
        Vec3 push = e.position().subtract(from).multiply(1, 0, 1);
        if (push.lengthSqr() > 1.0E-4 && knockback > 0) {
            push = push.normalize();
            e.push(push.x * knockback, 0.45, push.z * knockback);
        }
    }

    /** Circular blast at a point. */
    private void blast(Vec3 at, double radius, float damage, double knockback, ParticleOptions particle) {
        if (this.level() instanceof ServerLevel sl) {
            int count = particle == ParticleTypes.EXPLOSION_EMITTER ? 2 : 35;
            sl.sendParticles(particle, at.x, at.y + 0.3, at.z, count, radius * 0.45, 0.3, radius * 0.45, 0.06);
        }
        for (LivingEntity e : this.victims(at, 0.0, radius, false)) {
            this.hit(e, at, damage, knockback);
        }
    }

    /** One expanding earthshaker ring: grounded targets inside its width are hit; jump to clear it. */
    private void shockRing(Vec3 c, double radius, double width, float damage) {
        this.groundTelegraph(c, radius, ParticleTypes.CAMPFIRE_COSY_SMOKE);
        this.groundTelegraph(c, radius, ParticleTypes.CRIT);
        if (this.level() instanceof ServerLevel sl) {
            sl.playSound(null, c.x, c.y, c.z, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.HOSTILE, 1.2f, 0.5f);
        }
        for (LivingEntity e : this.victims(c, Math.max(0.0, radius - width), radius + width, true)) {
            this.hit(e, c, damage, 1.0);
        }
    }

    @Override
    protected void onPhaseTwoStart() {
        super.onPhaseTwoStart();
        this.grabbed = null;
        this.bossEvent.setName(Component.literal("Hoarah Loux, Warrior").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
        if (this.level() instanceof ServerLevel sl) {
            Component quote = Component.literal("Hoarah Loux: \"Now I fight as Hoarah Loux! WARRIOR!\"")
                    .withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
            for (ServerPlayer p : sl.getPlayers(pl -> pl.distanceToSqr(this) <= 56.0 * 56.0)) {
                p.sendSystemMessage(quote);
            }
        }
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        for (int i = 0; i < 3; i++) this.spawnAtLocation(ModItems.SOMBER_SMITHING_STONE.get());
    }
}
