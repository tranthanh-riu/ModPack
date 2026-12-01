package com.eldenringcore.boss;

import com.eldenringcore.combat.StatusBuildupManager;
import com.eldenringcore.combat.StatusEffectType;
import com.eldenringcore.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Mohg, Lord of Blood (side boss inside Volcano Manor).
 * <ul>
 *   <li>Phase 1: trident sweep (two swings) that chains into a lunging thrust, the thrust, bloodflame trail
 *   (a telegraphed line of blood-fire eruptions rippling away from him), bloodboon rain (marked rings around
 *   the player that burst one after another), blood orbs (real bloodflame fireballs - dodge or deflect them),
 *   and a bloodflame slam leap with a ring on the landing spot. Every blood hit builds up Hemorrhage.</li>
 *   <li>Phase 2 (below 50% HP, wings out): Nihil (curses everyone near him, three pulses of bleed that heal
 *   Mohg - run far enough away to break the curse), winged swoop across the arena along a marked path,
 *   bloodflame dive (ring on the landing spot, then a shockwave ring of blasts), and blood frenzy (a three
 *   hit combo whose overhead slam ignites a marked line). Trail fans into three lines, rain doubles.</li>
 * </ul>
 */
public class MohgEntity extends EldenBossEntity {

    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.62f, 0.02f, 0.05f), 1.8f);
    private static final DustParticleOptions BLOOD_FINE = new DustParticleOptions(new Vector3f(0.75f, 0.05f, 0.08f), 1.0f);
    private static final int NIHIL_COOLDOWN = 600;

    /** Landing spot of the current leap / dive. */
    private Vec3 marked;
    /** Direction of the current swoop. */
    private Vec3 swoopDir;
    private int lastNihilTick = -100000;
    private final Set<UUID> swoopHit = new HashSet<>();

    public MohgEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level,
                Component.literal("Mohg, Lord of Blood").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD),
                BossEvent.BossBarColor.RED);
        this.maxPoise = 160.0f;
        this.currentPoise = 160.0f;
        this.xpReward = 1200;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 1250.0)
                .add(Attributes.MOVEMENT_SPEED, 0.29)
                .add(Attributes.ATTACK_DAMAGE, 22.0)
                .add(Attributes.ARMOR, 14.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.95)
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    @Override
    protected net.minecraft.core.particles.ParticleOptions getPhaseTwoAuraParticle() {
        return ParticleTypes.CRIMSON_SPORE;
    }

    @Override
    protected String getVictoryBannerText() {
        return "DEMIGOD FELLED";
    }

    /** Lord of the bloodflame: his own fire never burns him. */
    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    protected void initMoveset() {
        // ---------------------------------------------------------------- Phase 1 (and 2)
        // 1. Trident sweep: wide swing + back swing, then chains into the thrust (or the trail in phase 2).
        this.moveset.add(new BossAttackMove(
                "trident_sweep", "animation.mohg.trident_sweep",
                18, 16, 18, 0.0, 6.5, 20.0f, false, 30,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 3) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.8f, 0.55f);
                        slash(6.5, 150.0, 20.0f, 0.9, 30.0f);
                    }
                    if (t == 11) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.8f, 0.7f);
                        slash(6.2, 150.0, 17.0f, 0.7, 25.0f);
                    }
                    if (t == 14 && target != null) {
                        float roll = boss.getRandom().nextFloat();
                        if (boss.distanceToSqr(target) > 4.5 * 4.5 || roll < 0.45f) {
                            boss.queueFollowUp("trident_thrust");
                        } else if (boss.isPhaseTwo() && roll < 0.75f) {
                            boss.queueFollowUp("bloodflame_trail");
                        }
                    }
                }
        ));

        // 2. Trident thrust: steps in with a long narrow stab (combo finisher, also used alone).
        this.moveset.add(new BossAttackMove(
                "trident_thrust", "attack",
                12, 10, 18, 0.0, 9.0, 22.0f, false, 16,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1 && target != null) {
                        Vec3 dash = flatDir(boss.position(), target.position());
                        boss.setDeltaMovement(dash.x * 1.3, 0.05, dash.z * 1.3);
                        boss.playSound(SoundEvents.TRIDENT_THROW, 1.6f, 0.6f);
                    }
                    if (t == 5) {
                        boss.playSound(SoundEvents.TRIDENT_HIT, 1.8f, 0.6f);
                        slash(7.5, 50.0, 22.0f, 1.2, 40.0f);
                    }
                    if (t == 8 && boss.isPhaseTwo() && boss.getRandom().nextFloat() < 0.3f) {
                        boss.queueFollowUp("bloodflame_trail");
                    }
                }
        ));

        // 3. Bloodflame trail: drags the trident, a marked line of blood-fire erupts outward one by one.
        this.moveset.add(new BossAttackMove(
                "bloodflame_trail", "ward",
                14, 24, 20, 0.0, 15.0, 16.0f, false, 20,
                (boss, target) -> {
                    if (boss.getStateTick() == 1) {
                        Vec3 dir = target != null ? flatDir(boss.position(), target.position())
                                : boss.getLookAngle().multiply(1, 0, 1).normalize();
                        boss.playSound(SoundEvents.FIRECHARGE_USE, 2.0f, 0.5f);
                        bloodTrail(dir);
                        if (boss.isPhaseTwo()) {
                            bloodTrail(rotateY(dir, 22.0));
                            bloodTrail(rotateY(dir, -22.0));
                        }
                    }
                }
        ));

        // 4. Bloodboon rain: marks rings on and around the player; each bursts after its warning.
        this.moveset.add(new BossAttackMove(
                "bloodboon_rain", "animation.mohg.bloodboon",
                16, 12, 22, 3.0, 18.0, 14.0f, false, 20,
                (boss, target) -> {
                    if (boss.getStateTick() == 2 && target != null) {
                        boss.playSound(SoundEvents.BLAZE_SHOOT, 1.6f, 0.5f);
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(BLOOD, boss.getX(), boss.getY() + boss.getBbHeight() + 1.0, boss.getZ(),
                                    40, 0.8, 1.2, 0.8, 0.05);
                        }
                        int count = boss.isPhaseTwo() ? 7 : 4;
                        for (int i = 0; i < count; i++) {
                            Vec3 spot = i == 0 ? target.position()
                                    : target.position().add((boss.getRandom().nextDouble() - 0.5) * 10.0, 0,
                                    (boss.getRandom().nextDouble() - 0.5) * 10.0);
                            int delay = 14 + i * 5;
                            warn(spot, 2.4, BLOOD, delay);
                            boss.schedule(delay - 6, () -> rainFall(spot));
                            boss.schedule(delay, () -> bloodBlast(spot, 2.6, 14.0f, 30.0f, true));
                        }
                    }
                }
        ));

        // 5. Blood orbs: a fan of real bloodflame fireballs (strafe through the gaps, or deflect them).
        this.moveset.add(new BossAttackMove(
                "blood_orbs", "corpse_spell",
                14, 14, 18, 4.0, 20.0, 9.0f, false, 16,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (target == null) {
                        return;
                    }
                    if (t == 3) {
                        boss.playSound(SoundEvents.BLAZE_SHOOT, 1.8f, 0.6f);
                        int n = boss.isPhaseTwo() ? 5 : 3;
                        for (int i = 0; i < n; i++) {
                            shootBloodOrb(target, (i - (n - 1) / 2.0) * 12.0);
                        }
                    }
                    if (t == 11 && boss.isPhaseTwo()) {
                        boss.playSound(SoundEvents.BLAZE_SHOOT, 1.8f, 0.8f);
                        for (int i = 0; i < 3; i++) {
                            shootBloodOrb(target, (i - 1) * 7.0);
                        }
                    }
                }
        ));

        // 6. Bloodflame slam: leaps at the player; a ring marks the landing spot before the slam.
        this.moveset.add(new BossAttackMove(
                "bloodflame_slam", "crawl_pounce",
                14, 22, 22, 5.0, 16.0, 22.0f, false, 16,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1 && target != null) {
                        this.marked = target.position();
                        Vec3 leap = this.marked.subtract(boss.position()).multiply(1, 0, 1);
                        boss.setDeltaMovement(leap.x * 0.11, 1.0, leap.z * 0.11);
                        boss.playSound(SoundEvents.RAVAGER_ROAR, 1.6f, 0.6f);
                    }
                    if (this.marked != null && t < 16 && t % 2 == 0) {
                        boss.groundTelegraph(this.marked, 4.5, BLOOD);
                    }
                    if (t == 16 && this.marked != null) {
                        Vec3 at = this.marked;
                        boss.teleportTo(at.x, at.y, at.z);
                        bloodBlast(at, 4.5, 22.0f, 40.0f, true);
                        if (boss.isPhaseTwo()) {
                            ringOfBlasts(at, 7.5, 8, 12, 2.0, 14.0f, 25.0f);
                        }
                    }
                }
        ));

        // ---------------------------------------------------------------- Phase 2 (wings)
        // 7. NIHIL: curses everyone near him; three pulses of bleed that heal Mohg. Get 18+ blocks away to escape.
        this.moveset.add(new BossAttackMove(
                "nihil", "summon",
                24, 48, 26, 0.0, 20.0, 4.0f, true, 14,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1) {
                        this.lastNihilTick = this.tickCount;
                        boss.playSound(SoundEvents.ELDER_GUARDIAN_CURSE, 2.0f, 0.5f);
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(BLOOD, boss.getX(), boss.getY() + 2.5, boss.getZ(), 80, 2.0, 2.0, 2.0, 0.1);
                        }
                    }
                    // mark the cursed: blood swirls above their heads until each pulse
                    if (t < 45 && t % 3 == 0 && boss.level() instanceof ServerLevel sl) {
                        for (LivingEntity e : nihilVictims()) {
                            double a = t * 0.6;
                            sl.sendParticles(BLOOD, e.getX() + Math.cos(a) * 0.8, e.getY() + e.getBbHeight() + 0.6,
                                    e.getZ() + Math.sin(a) * 0.8, 3, 0.05, 0.05, 0.05, 0);
                        }
                    }
                    if (t == 15 || t == 30 || t == 45) {
                        nihilPulse();
                    }
                }
        ));

        // 8. Winged swoop: rises, a blood path is marked, then he glides along it slashing through.
        this.moveset.add(new BossAttackMove(
                "wing_swoop", "phase_two_charge",
                14, 26, 22, 6.0, 22.0, 20.0f, true, 18,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1) {
                        this.swoopHit.clear();
                        this.marked = boss.position();   // take-off point: the marked path starts here
                        this.swoopDir = target != null ? flatDir(boss.position(), target.position())
                                : boss.getLookAngle().multiply(1, 0, 1).normalize();
                        boss.setDeltaMovement(0, 0.85, 0);
                        boss.playSound(SoundEvents.ENDER_DRAGON_FLAP, 2.0f, 0.6f);
                    }
                    if (this.swoopDir == null) {
                        return;
                    }
                    if (t < 12 && t % 2 == 1 && this.marked != null && boss.level() instanceof ServerLevel sl) {
                        // the path he will fly along (about 15 blocks), marked on the ground
                        for (int i = 1; i <= 8; i++) {
                            Vec3 p = this.marked.add(this.swoopDir.scale(i * 2.0));
                            sl.sendParticles(BLOOD, p.x, p.y + 0.2, p.z, 2, 0.25, 0, 0.25, 0);
                        }
                    }
                    if (t >= 4 && t < 12) {
                        boss.setDeltaMovement(0, 0.08, 0);   // hover while the path shows
                    }
                    if (t == 12) {
                        boss.playSound(SoundEvents.PHANTOM_SWOOP, 2.0f, 0.5f);
                    }
                    if (t >= 12 && t <= 21) {
                        boss.setDeltaMovement(this.swoopDir.x * 1.5, t < 15 ? -0.35 : -0.02, this.swoopDir.z * 1.5);
                        swoopContact();
                    }
                }
        ));

        // 9. Bloodflame dive: soars, a ring tracks then locks on the player, he crashes down; shockwave ring follows.
        this.moveset.add(new BossAttackMove(
                "bloodflame_dive", "animation.mohg.wing_dive",
                16, 30, 26, 4.0, 20.0, 26.0f, true, 18,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1) {
                        boss.setDeltaMovement(0, 1.15, 0);
                        boss.playSound(SoundEvents.ENDER_DRAGON_FLAP, 2.0f, 0.5f);
                    }
                    if (t <= 10 && target != null) {
                        this.marked = target.position();   // tracks, then locks at tick 10
                    }
                    if (t >= 10 && t < 20) {
                        boss.setDeltaMovement(0, 0.06, 0);
                    }
                    if (this.marked != null && t >= 2 && t < 24 && t % 2 == 0) {
                        boss.groundTelegraph(this.marked, 6.0, BLOOD);
                        if (t >= 10) {
                            boss.groundTelegraph(this.marked, 3.0, ParticleTypes.FLAME);
                        }
                    }
                    if (t == 20 && this.marked != null) {
                        Vec3 d = this.marked.subtract(boss.position());
                        boss.setDeltaMovement(d.x * 0.25, -1.4, d.z * 0.25);
                        boss.playSound(SoundEvents.PHANTOM_SWOOP, 2.0f, 0.4f);
                    }
                    if (t == 24 && this.marked != null) {
                        Vec3 at = this.marked;
                        boss.teleportTo(at.x, at.y, at.z);
                        bloodBlast(at, 6.0, 26.0f, 65.0f, true);
                        ringOfBlasts(at, 9.5, 10, 12, 2.2, 16.0f, 30.0f);
                    }
                }
        ));

        // 10. Blood frenzy: sweep, back sweep, then an overhead slam that ignites a marked line in front.
        this.moveset.add(new BossAttackMove(
                "blood_frenzy", "phase_two_attack",
                14, 34, 24, 0.0, 7.0, 24.0f, true, 22,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 4) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.8f, 0.6f);
                        slash(6.5, 150.0, 18.0f, 0.6, 25.0f);
                    }
                    if (t == 13) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.8f, 0.75f);
                        slash(6.5, 150.0, 18.0f, 0.6, 25.0f);
                    }
                    if (t == 14) {
                        Vec3 dir = target != null ? flatDir(boss.position(), target.position())
                                : boss.getLookAngle().multiply(1, 0, 1).normalize();
                        for (int i = 0; i < 3; i++) {
                            Vec3 at = boss.position().add(dir.scale(2.5 + i * 2.2));
                            warn(at, 2.0, BLOOD, 14);
                            boss.schedule(14, () -> bloodBlast(at, 2.2, 16.0f, 30.0f, true));
                        }
                    }
                    if (t == 28) {
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 1.8f, 0.6f);
                        slash(7.0, 60.0, 24.0f, 1.2, 40.0f);
                    }
                    if (t == 31 && target != null) {
                        float roll = boss.getRandom().nextFloat();
                        if (boss.distanceToSqr(target) > 8.0 * 8.0 && roll < 0.5f) {
                            boss.queueFollowUp("wing_swoop");
                        } else if (roll < 0.3f) {
                            boss.queueFollowUp("blood_orbs");
                        }
                    }
                }
        ));
    }

    // ------------------------------------------------------------------ move selection

    /** Heal punish (blood orbs / swoop) and Nihil cooldown on top of the weighted pick. */
    @Override
    protected BossAttackMove pickMove(double distSqr) {
        LivingEntity target = this.getTarget();
        if (target != null && target.isUsingItem() && distSqr >= 4.0 * 4.0 && distSqr <= 20.0 * 20.0) {
            String punish = this.isPhaseTwo() && distSqr >= 6.0 * 6.0 && this.random.nextBoolean() ? "wing_swoop" : "blood_orbs";
            BossAttackMove move = findMove(punish);
            if (move != null && move.canUse(this, distSqr)) {
                return move;
            }
        }
        List<BossAttackMove> valid = new ArrayList<>();
        int total = 0;
        for (BossAttackMove move : this.moveset) {
            if (move.weight() <= 0 || !move.canUse(this, distSqr)) {
                continue;
            }
            if (move.id().equals("nihil") && this.tickCount - this.lastNihilTick < NIHIL_COOLDOWN) {
                continue;
            }
            valid.add(move);
            total += move.weight();
        }
        if (valid.isEmpty() || total <= 0) {
            return null;
        }
        int roll = this.random.nextInt(total);
        for (BossAttackMove move : valid) {
            roll -= move.weight();
            if (roll < 0) {
                return move;
            }
        }
        return valid.get(0);
    }

    private BossAttackMove findMove(String id) {
        for (BossAttackMove move : this.moveset) {
            if (move.id().equals(id)) {
                return move;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ helpers

    private boolean isVictim(LivingEntity e) {
        return e != this && e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
    }

    private static Vec3 flatDir(Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from).multiply(1, 0, 1);
        return d.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : d.normalize();
    }

    private static Vec3 rotateY(Vec3 v, double degrees) {
        double r = Math.toRadians(degrees);
        double c = Math.cos(r);
        double s = Math.sin(r);
        return new Vec3(v.x * c - v.z * s, v.y, v.x * s + v.z * c);
    }

    /** Trident cone hit + Hemorrhage build-up on everything inside the same cone. */
    private void slash(double reach, double arc, float damage, double knockback, float bleed) {
        this.performArcHitbox(reach, arc, damage, knockback, ParticleTypes.CRIMSON_SPORE);
        Vec3 forward = this.getLookAngle().multiply(1, 0, 1).normalize();
        double minDot = Math.cos(Math.toRadians(arc * 0.5));
        AABB box = this.getBoundingBox().inflate(reach, 1.5, reach);
        for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, box, this::isVictim)) {
            Vec3 to = e.position().subtract(this.position()).multiply(1, 0, 1);
            double dist = to.length();
            if (dist <= reach && dist > 0.001 && forward.dot(to.normalize()) >= minDot) {
                StatusBuildupManager.addBuildup(e, this, StatusEffectType.BLEED, bleed);
            }
        }
        if (this.level() instanceof ServerLevel sl) {
            Vec3 p = this.position().add(forward.scale(reach * 0.6));
            sl.sendParticles(BLOOD, p.x, p.y + 1.0, p.z, 18, reach * 0.3, 0.3, reach * 0.3, 0.02);
        }
    }

    /** Warning ring for {@code ticks} ticks (redrawn every 2 ticks). */
    private void warn(Vec3 at, double radius, ParticleOptions particle, int ticks) {
        for (int k = 0; k < ticks; k += 2) {
            this.schedule(k, () -> this.groundTelegraph(at, radius, particle));
        }
    }

    /** A bloodflame eruption: damage, Hemorrhage, fire and a small launch. */
    private void bloodBlast(Vec3 at, double radius, float damage, float bleed, boolean ignite) {
        if (!(this.level() instanceof ServerLevel sl) || !this.isAlive()) {
            return;
        }
        sl.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.1f, 0.75f);
        sl.sendParticles(BLOOD, at.x, at.y + 0.8, at.z, 30, radius * 0.4, 0.8, radius * 0.4, 0.05);
        sl.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.4, at.z, 16, radius * 0.35, 0.5, radius * 0.35, 0.04);
        sl.sendParticles(ParticleTypes.LAVA, at.x, at.y + 0.2, at.z, 4, radius * 0.3, 0.1, radius * 0.3, 0);
        AABB box = new AABB(at, at).inflate(radius, 2.5, radius);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, this::isVictim)) {
            Vec3 to = e.position().subtract(at).multiply(1, 0, 1);
            if (to.lengthSqr() > radius * radius) {
                continue;
            }
            if (e.hurt(this.damageSources().mobAttack(this), damage)) {
                Vec3 push = to.lengthSqr() > 1.0E-4 ? to.normalize() : Vec3.ZERO;
                e.push(push.x * 0.4, 0.45, push.z * 0.4);
                e.hurtMarked = true;
            }
            StatusBuildupManager.addBuildup(e, this, StatusEffectType.BLEED, bleed);
            if (ignite) {
                e.setSecondsOnFire(3);
            }
        }
    }

    /** Line of eruptions rippling outward along {@code dir}, each with its own warning. */
    private void bloodTrail(Vec3 dir) {
        Vec3 origin = this.position();
        for (int i = 0; i < 7; i++) {
            Vec3 at = origin.add(dir.scale(2.2 + i * 2.0));
            int delay = 12 + i * 2;
            warn(at, 1.6, BLOOD, delay);
            this.schedule(delay, () -> bloodBlast(at, 1.9, 16.0f, 30.0f, true));
        }
    }

    /** Blood dripping down onto a bloodboon spot just before it bursts. */
    private void rainFall(Vec3 spot) {
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.FALLING_LAVA, spot.x, spot.y + 5.0, spot.z, 14, 1.2, 0.5, 1.2, 0);
            sl.sendParticles(BLOOD, spot.x, spot.y + 3.0, spot.z, 16, 1.0, 1.5, 1.0, 0);
        }
    }

    /** A ring of small blasts around {@code centre}, each warned for {@code warnTicks}. */
    private void ringOfBlasts(Vec3 centre, double ringRadius, int count, int warnTicks, double blastRadius,
                              float damage, float bleed) {
        for (int i = 0; i < count; i++) {
            double a = Math.PI * 2 * i / count;
            Vec3 at = centre.add(Math.cos(a) * ringRadius, 0, Math.sin(a) * ringRadius);
            warn(at, blastRadius, BLOOD, warnTicks);
            this.schedule(warnTicks, () -> bloodBlast(at, blastRadius, damage, bleed, true));
        }
    }

    /** A real bloodflame orb: SmallFireball that does not set blocks alight, builds up bleed and can be deflected. */
    private void shootBloodOrb(LivingEntity target, double yawOffsetDeg) {
        Vec3 origin = new Vec3(this.getX(), this.getY() + this.getBbHeight() * 0.6, this.getZ());
        Vec3 to = new Vec3(target.getX(), target.getY(0.5), target.getZ()).subtract(origin);
        Vec3 dir = rotateY(to, yawOffsetDeg);
        Vec3 flat = flatDir(Vec3.ZERO, dir);
        double out = this.getBbWidth() * 0.5 + 1.2;
        SmallFireball orb = new SmallFireball(this.level(), this, dir.x, dir.y, dir.z) {
            @Override
            public void tick() {
                super.tick();
                if (!this.level().isClientSide && this.level() instanceof ServerLevel sl) {
                    sl.sendParticles(BLOOD, this.getX(), this.getY() + 0.2, this.getZ(), 2, 0.08, 0.08, 0.08, 0);
                    if (this.tickCount > 120) {
                        this.discard();
                    }
                }
            }

            @Override
            protected void onHitEntity(EntityHitResult hit) {
                if (this.level().isClientSide) {
                    return;
                }
                Entity victim = hit.getEntity();
                Entity owner = this.getOwner();
                if (victim == owner) {
                    return;
                }
                if (victim instanceof Player p && (p.isCreative() || p.isSpectator())) {
                    return;
                }
                if (victim.hurt(this.damageSources().fireball(this, owner), 9.0f) && victim instanceof LivingEntity le) {
                    le.setSecondsOnFire(3);
                    if (owner instanceof LivingEntity src) {
                        StatusBuildupManager.addBuildup(le, src, StatusEffectType.BLEED, 25.0f);
                    }
                }
            }

            @Override
            protected void onHitBlock(BlockHitResult hit) {
                // bloodflame splashes, it never sets the manor alight
                if (this.level() instanceof ServerLevel sl) {
                    sl.sendParticles(BLOOD, this.getX(), this.getY(), this.getZ(), 12, 0.3, 0.3, 0.3, 0.02);
                }
            }
        };
        orb.setPos(origin.x + flat.x * out, origin.y, origin.z + flat.z * out);
        this.level().addFreshEntity(orb);
    }

    /** Swoop contact: each creature can be struck once per swoop. */
    private void swoopContact() {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        sl.sendParticles(BLOOD, getX(), getY() + 1.0, getZ(), 10, 1.0, 0.6, 1.0, 0.02);
        sl.sendParticles(ParticleTypes.FLAME, getX(), getY() + 0.5, getZ(), 4, 0.8, 0.3, 0.8, 0.01);
        AABB box = this.getBoundingBox().inflate(2.2, 1.5, 2.2);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, this::isVictim)) {
            if (!this.swoopHit.add(e.getUUID())) {
                continue;
            }
            if (e.hurt(this.damageSources().mobAttack(this), 20.0f) && this.swoopDir != null) {
                e.push(this.swoopDir.x * 1.0, 0.4, this.swoopDir.z * 1.0);
                e.hurtMarked = true;
            }
            StatusBuildupManager.addBuildup(e, this, StatusEffectType.BLEED, 30.0f);
        }
    }

    private List<LivingEntity> nihilVictims() {
        AABB box = this.getBoundingBox().inflate(18.0, 8.0, 18.0);
        return this.level().getEntitiesOfClass(LivingEntity.class, box,
                e -> this.isVictim(e) && e instanceof Player && this.distanceToSqr(e) <= 18.0 * 18.0);
    }

    /** One Nihil pulse: bleed + small damage to everyone still cursed (within 18 blocks); Mohg drinks it. */
    private void nihilPulse() {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        this.playSound(SoundEvents.WITHER_SHOOT, 1.8f, 0.5f);
        sl.sendParticles(BLOOD, getX(), getY() + 2.0, getZ(), 60, 3.0, 1.5, 3.0, 0.1);
        Component cry = Component.literal("NIHIL!").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD);
        int drained = 0;
        for (LivingEntity e : nihilVictims()) {
            if (e instanceof ServerPlayer sp) {
                sp.displayClientMessage(cry, true);
            }
            e.hurt(this.damageSources().indirectMagic(this, this), 4.0f);
            StatusBuildupManager.addBuildup(e, this, StatusEffectType.BLEED, 40.0f);
            sl.sendParticles(ParticleTypes.DAMAGE_INDICATOR, e.getX(), e.getY() + 1.0, e.getZ(), 8, 0.3, 0.5, 0.3, 0.1);
            sl.sendParticles(BLOOD, e.getX(), e.getY() + 1.0, e.getZ(), 30, 0.4, 0.8, 0.4, 0.05);
            drained++;
        }
        if (drained > 0) {
            this.heal(this.getMaxHealth() * 0.025f * Math.min(drained, 3));
            sl.sendParticles(ParticleTypes.HEART, getX(), getY() + this.getBbHeight() + 0.5, getZ(), 4, 0.6, 0.3, 0.6, 0);
        }
    }

    @Override
    protected void onPhaseTwoStart() {
        super.onPhaseTwoStart();
        // Iconic NIHIL! Bloodloss ritual heals Mohg and triggers heavy Bleed on all nearby players
        this.heal(this.getMaxHealth() * 0.15f);
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.CRIMSON_SPORE, getX(), getY() + 2.0, getZ(), 100, 6.0, 2.0, 6.0, 0.1);
            Component quote = Component.literal("Mohg: \"NIHIL! NIHIL! NIHIL!\"")
                    .withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD);
            for (ServerPlayer p : sl.getPlayers(pl -> pl.distanceToSqr(this) <= 48.0 * 48.0)) {
                p.sendSystemMessage(quote);
                StatusBuildupManager.addBuildup(p, this, StatusEffectType.BLEED, 100.0f);
            }
        }
        this.lastNihilTick = this.tickCount;   // the opening ritual counts as a Nihil
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        for (int i = 0; i < 3; i++) this.spawnAtLocation(ModItems.SOMBER_SMITHING_STONE.get());
    }
}
