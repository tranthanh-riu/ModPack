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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Wave 2 Demigod Boss: Starscourge Radahn (Caelid)
 * <ul>
 *   <li>Phase 1: Gravity Greatbow volley (real arrows, side-step them), Colossal Dual Cleave that chains into
 *   a spinning cleave (close) or the leap slam (target backing off), Starcaller Cry gravity pull that drags the
 *   player in and chains into a gravity slam, leap slam with a ring on the landing spot.</li>
 *   <li>Phase 2 (&lt; 50% HP): Meteor Crash (rises to the heavens, the ring follows the player then locks,
 *   crashes down, then two expanding gravity shockwave rings), Meteor Rain (delayed rings + blasts around
 *   the player), Greatbow Arrow Rain (arrows falling from the sky onto marked spots).</li>
 * </ul>
 */
public class RadahnEntity extends EldenBossEntity {

    /** Landing spot of the current leap / meteor. */
    private Vec3 marked;

    public RadahnEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level,
                Component.literal("Starscourge Radahn").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD),
                BossEvent.BossBarColor.PURPLE);
        this.maxPoise = 200.0f;
        this.currentPoise = 200.0f;
        this.xpReward = 900;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 1100.0)
                .add(Attributes.MOVEMENT_SPEED, 0.35)
                .add(Attributes.ATTACK_DAMAGE, 22.0)
                .add(Attributes.ARMOR, 15.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 64.0);
    }

    @Override
    protected net.minecraft.core.particles.ParticleOptions getPhaseTwoAuraParticle() {
        return ParticleTypes.DRAGON_BREATH;
    }

    @Override
    protected String getVictoryBannerText() {
        return "DEMIGOD FELLED";
    }

    @Override
    protected void initMoveset() {
        // ---------------------------------------------------------------- Phase 1
        // 1. Gravity Greatbow volley: three draws, two real arrows each (one aimed, one leading). Strafe to dodge.
        this.moveset.add(new BossAttackMove(
                "gravity_greatbow", "animation.radahn.greatbow",
                20, 16, 18, 10.0, 48.0, 14.0f, false, 30,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (target != null && (t == 2 || t == 8 || t == 14)) {
                        boss.playSound(SoundEvents.CROSSBOW_SHOOT, 2.0f, 0.5f);
                        Vec3 from = boss.getEyePosition();
                        Vec3 aim = new Vec3(target.getX(), target.getY(0.5), target.getZ());
                        shootArrow(boss, from, aim, 3.0f, 14.0f, 1.0f, true);
                        Vec3 lead = aim.add(target.getDeltaMovement().multiply(10, 0, 10))
                                .add((boss.getRandom().nextDouble() - 0.5) * 3, 0, (boss.getRandom().nextDouble() - 0.5) * 3);
                        shootArrow(boss, from, lead, 3.0f, 14.0f, 2.0f, true);
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.PORTAL, from.x, from.y, from.z, 20, 0.4, 0.4, 0.4, 0.3);
                        }
                    }
                }
        ));

        // 2. Colossal dual cleave: two huge sweeps; chains into the spin (close) or the leap slam (target fled).
        this.moveset.add(new BossAttackMove(
                "colossal_dual_cleave", "animation.radahn.dual_cleave",
                16, 14, 18, 0.0, 6.5, 22.0f, false, 35,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 3 || t == 13) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.0f, 0.5f);
                        boss.performArcHitbox(6.8, 160.0, 22.0f, 1.2, ParticleTypes.CRIT);
                    }
                    if (t == 14 && target != null) {
                        float roll = boss.getRandom().nextFloat();
                        double d2 = boss.distanceToSqr(target);
                        if (boss.isPhaseTwo() && roll < 0.2f) {
                            boss.queueFollowUp("meteor_crash");
                        } else if (roll < 0.5f) {
                            boss.queueFollowUp(d2 > 6.0 * 6.0 ? "leap_slam" : "cleave_spin");
                        }
                    }
                }
        ));

        // 3. Spinning cleave: two full 360 degree sweeps (combo ender, back off or jump through).
        this.moveset.add(new BossAttackMove(
                "cleave_spin", "animation.model.spin",
                12, 22, 22, 0.0, 5.5, 18.0f, false, 15,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t < 8 && t % 2 == 0) {
                        boss.groundTelegraph(boss.position(), 6.0, ParticleTypes.CRIT);
                    }
                    if (t == 8 || t == 18) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.0f, 0.4f);
                        boss.performAoeHitbox(6.0, 18.0f, 1.1, ParticleTypes.SWEEP_ATTACK);
                    }
                }
        ));

        // 4. Starcaller Cry: gravity drags everything nearby in, then chains into the gravity slam.
        this.moveset.add(new BossAttackMove(
                "starcaller_cry", "animation.radahn.starcaller_cry",
                16, 16, 8, 0.0, 14.0, 0.0f, false, 28,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1) {
                        boss.playSound(SoundEvents.ENDERMAN_SCREAM, 2.0f, 0.5f);
                    }
                    if (t <= 12 && t % 2 == 0) {
                        AABB pullBox = boss.getBoundingBox().inflate(14.0, 4.0, 14.0);
                        for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, pullBox, ent -> valid(boss, ent))) {
                            Vec3 pull = boss.position().subtract(e.position()).multiply(1, 0, 1);
                            if (pull.lengthSqr() > 4.0) {
                                pull = pull.normalize();
                                e.push(pull.x * 0.35, 0.05, pull.z * 0.35);
                                e.hurtMarked = true;
                            }
                        }
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.REVERSE_PORTAL, boss.getX(), boss.getY() + 1.0, boss.getZ(), 40, 6.0, 1.0, 6.0, 0.05);
                        }
                    }
                    if (t >= 4 && t % 2 == 0) {
                        boss.groundTelegraph(boss.position(), 6.5, ParticleTypes.DRAGON_BREATH);
                    }
                    if (t == 15) {
                        boss.queueFollowUp("gravity_slam");
                    }
                }
        ));

        // 5. Gravity slam (follow-up only): the ring keeps showing, then a gravity explosion around him.
        this.moveset.add(new BossAttackMove(
                "gravity_slam", "animation.model.groundSlamHand",
                4, 14, 22, 0.0, 14.0, 24.0f, false, 0,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t < 10 && t % 2 == 0) {
                        boss.groundTelegraph(boss.position(), 6.5, ParticleTypes.DRAGON_BREATH);
                    }
                    if (t == 10) {
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 2.0f, 0.6f);
                        boss.performAoeHitbox(6.5, 24.0f, 1.5, ParticleTypes.DRAGON_BREATH);
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.EXPLOSION, boss.getX(), boss.getY() + 0.5, boss.getZ(), 10, 3.0, 0.3, 3.0, 0.0);
                        }
                    }
                }
        ));

        // 6. Leap slam: jumps at the player; a ring marks the landing spot before he crashes down.
        this.moveset.add(new BossAttackMove(
                "leap_slam", "animation.model.swordSlam",
                14, 20, 22, 6.0, 22.0, 22.0f, false, 22,
                (boss, target) -> {
                    RadahnEntity r = (RadahnEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1 && target != null) {
                        r.marked = target.position();
                        Vec3 leap = r.marked.subtract(boss.position()).multiply(1, 0, 1);
                        boss.setDeltaMovement(leap.x * 0.1, 1.1, leap.z * 0.1);
                        boss.playSound(SoundEvents.ENDER_DRAGON_FLAP, 2.0f, 0.6f);
                    }
                    if (r.marked != null && t < 14 && t % 2 == 0) {
                        boss.groundTelegraph(r.marked, 5.0, ParticleTypes.DRAGON_BREATH);
                    }
                    if (t == 14 && r.marked != null) {
                        boss.teleportTo(r.marked.x, r.marked.y, r.marked.z);
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 2.0f, 0.5f);
                        boss.performAoeHitbox(5.0, 22.0f, 1.3, ParticleTypes.EXPLOSION);
                        r.marked = null;
                    }
                    if (t == 18 && target != null && boss.getRandom().nextFloat() < 0.35f) {
                        boss.queueFollowUp("colossal_dual_cleave");
                    }
                }
        ));

        // ---------------------------------------------------------------- Phase 2
        // 7. METEOR CRASH: rises to the heavens; the ring follows the player, locks, then he crashes down,
        //    followed by two expanding gravity shockwave rings (stay inside or outrun them).
        this.moveset.add(new BossAttackMove(
                "meteor_crash", "animation.radahn.meteor_crash",
                22, 36, 30, 0.0, 28.0, 34.0f, true, 30,
                (boss, target) -> {
                    RadahnEntity r = (RadahnEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1) {
                        boss.setDeltaMovement(0, 2.0, 0);
                        boss.playSound(SoundEvents.FIREWORK_ROCKET_LAUNCH, 2.0f, 0.5f);
                        r.marked = target != null ? target.position() : boss.position();
                    }
                    if (t <= 20 && target != null) {
                        r.marked = target.position();   // tracks the player while rising...
                    }
                    if (t == 20) {
                        boss.playSound(SoundEvents.WITHER_SHOOT, 2.0f, 0.5f);   // ...and locks here
                    }
                    if (r.marked != null && t >= 8 && t < 32 && t % 2 == 0) {
                        boss.groundTelegraph(r.marked, 9.0, t >= 20 ? ParticleTypes.FLAME : ParticleTypes.DRAGON_BREATH);
                    }
                    if (t == 32 && r.marked != null) {
                        Vec3 at = r.marked;
                        boss.teleportTo(at.x, at.y, at.z);
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 2.5f, 0.4f);
                        boss.performAoeHitbox(9.0, 34.0f, 1.8, ParticleTypes.EXPLOSION_EMITTER);
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.FLAME, at.x, at.y + 1.0, at.z, 80, 5.0, 1.5, 5.0, 0.15);
                            sl.sendParticles(ParticleTypes.DRAGON_BREATH, at.x, at.y + 1.0, at.z, 60, 5.0, 1.0, 5.0, 0.05);
                        }
                        // Two expanding shockwave rings, each telegraphed for 12 ticks.
                        double[] outer = {13.0, 17.0};
                        for (int w = 0; w < outer.length; w++) {
                            final double ro = outer[w];
                            final double ri = ro - 4.0;
                            final int start = w * 12;
                            for (int k = 0; k < 12; k += 2) {
                                boss.schedule(start + k, () -> {
                                    boss.groundTelegraph(at, ro, ParticleTypes.DRAGON_BREATH);
                                    boss.groundTelegraph(at, ri, ParticleTypes.DRAGON_BREATH);
                                });
                            }
                            boss.schedule(start + 12, () -> r.ringBlast(at, ri, ro, 18.0f, 1.2));
                        }
                        r.marked = null;
                    }
                }
        ));

        // 8. METEOR RAIN: six meteors fall around the player, each spot ringed for 14 ticks before impact.
        this.moveset.add(new BossAttackMove(
                "meteor_rain", "animation.model.explosion",
                18, 10, 26, 0.0, 40.0, 20.0f, true, 28,
                (boss, target) -> {
                    RadahnEntity r = (RadahnEntity) boss;
                    if (boss.getStateTick() == 2 && target != null) {
                        boss.playSound(SoundEvents.ENDERMAN_SCREAM, 2.0f, 0.4f);
                        Vec3 centre = target.position();
                        for (int i = 0; i < 6; i++) {
                            Vec3 spot = i == 0 ? centre : centre.add((boss.getRandom().nextDouble() - 0.5) * 14, 0,
                                    (boss.getRandom().nextDouble() - 0.5) * 14);
                            int delay = i * 6;
                            for (int k = 0; k < 14; k += 2) {
                                boss.schedule(delay + k, () -> boss.groundTelegraph(spot, 3.5, ParticleTypes.FLAME));
                            }
                            boss.schedule(delay + 10, () -> r.meteorTrail(spot));
                            boss.schedule(delay + 14, () -> r.blastAt(spot, 3.5, 20.0f, 0.9, ParticleTypes.EXPLOSION));
                        }
                    }
                }
        ));

        // 9. Greatbow arrow rain: one arrow to the sky, then real arrows fall onto five ringed spots.
        this.moveset.add(new BossAttackMove(
                "arrow_rain", "animation.radahn.greatbow",
                20, 8, 24, 6.0, 44.0, 12.0f, true, 24,
                (boss, target) -> {
                    RadahnEntity r = (RadahnEntity) boss;
                    if (boss.getStateTick() == 2 && target != null) {
                        boss.playSound(SoundEvents.CROSSBOW_SHOOT, 2.0f, 0.4f);
                        Vec3 eye = boss.getEyePosition();
                        shootArrow(boss, eye, eye.add(0, 30, 0), 3.0f, 0.0f, 0.0f, true);
                        Vec3 centre = target.position();
                        for (int i = 0; i < 5; i++) {
                            Vec3 spot = i == 0 ? centre : centre.add((boss.getRandom().nextDouble() - 0.5) * 10, 0,
                                    (boss.getRandom().nextDouble() - 0.5) * 10);
                            int delay = 6 + i * 4;
                            for (int k = 0; k < 16; k += 2) {
                                boss.schedule(delay + k, () -> boss.groundTelegraph(spot, 2.5, ParticleTypes.PORTAL));
                            }
                            // Arrows fall 16 blocks at ~2.5 b/t, so they land as the ring ends.
                            boss.schedule(delay + 10, () -> r.arrowsFromSky(spot, 4));
                        }
                    }
                }
        ));
    }

    // ---------------------------------------------------------------- helpers

    private static boolean valid(EldenBossEntity boss, LivingEntity e) {
        return e != boss && e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
    }

    /** A real arrow from {@code from} towards {@code aim}; arcs compensate for gravity. Cleaned up later. */
    private static void shootArrow(EldenBossEntity boss, Vec3 from, Vec3 aim, float velocity, float damage, float inaccuracy, boolean crit) {
        Arrow arrow = new Arrow(boss.level(), boss);
        arrow.setPos(from.x, from.y, from.z);
        double dx = aim.x - from.x;
        double dy = aim.y - from.y;
        double dz = aim.z - from.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        dy += 0.03 * horiz * horiz / (velocity * velocity);
        arrow.shoot(dx, dy, dz, velocity, inaccuracy);
        arrow.setBaseDamage(Math.max(0.5, damage / velocity));
        arrow.setCritArrow(crit);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        boss.level().addFreshEntity(arrow);
        boss.schedule(120, () -> {
            if (arrow.isAlive()) {
                arrow.discard();
            }
        });
    }

    /** Arrows dropping straight down onto a ringed spot. */
    private void arrowsFromSky(Vec3 spot, int count) {
        this.playSound(SoundEvents.ARROW_SHOOT, 1.5f, 0.6f);
        for (int i = 0; i < count; i++) {
            Vec3 from = spot.add((this.random.nextDouble() - 0.5) * 3.0, 16.0, (this.random.nextDouble() - 0.5) * 3.0);
            Arrow arrow = new Arrow(this.level(), this);
            arrow.setPos(from.x, from.y, from.z);
            arrow.shoot(0, -1, 0, 2.5f, 1.0f);
            arrow.setBaseDamage(12.0 / 2.5);
            arrow.setCritArrow(true);
            arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
            this.level().addFreshEntity(arrow);
            this.schedule(80, () -> {
                if (arrow.isAlive()) {
                    arrow.discard();
                }
            });
        }
    }

    /** A falling fire column above a meteor spot (pure visual, the blast follows). */
    private void meteorTrail(Vec3 spot) {
        if (this.level() instanceof ServerLevel sl) {
            for (int h = 0; h < 14; h += 2) {
                sl.sendParticles(ParticleTypes.FLAME, spot.x, spot.y + 4 + h, spot.z, 4, 0.3, 0.3, 0.3, 0.02);
            }
            sl.playSound(null, spot.x, spot.y, spot.z, SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 1.5f, 0.5f);
        }
    }

    /** A blast at an arbitrary spot. */
    private void blastAt(Vec3 at, double radius, float damage, double knockback, ParticleOptions particle) {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        sl.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.8f, 0.6f);
        sl.sendParticles(particle, at.x, at.y + 0.5, at.z, 6, radius * 0.4, 0.4, radius * 0.4, 0.0);
        sl.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.5, at.z, 30, radius * 0.5, 0.6, radius * 0.5, 0.08);
        AABB box = new AABB(at, at).inflate(radius, 3.0, radius);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, ent -> valid(this, ent))) {
            double dx = e.getX() - at.x;
            double dz = e.getZ() - at.z;
            if (dx * dx + dz * dz <= radius * radius) {
                e.hurt(this.damageSources().mobAttack(this), damage);
                Vec3 dir = new Vec3(dx, 0, dz).normalize();
                e.push(dir.x * knockback, 0.4, dir.z * knockback);
            }
        }
    }

    /** A gravity shockwave ring: hits only between {@code inner} and {@code outer} (the centre is safe). */
    private void ringBlast(Vec3 at, double inner, double outer, float damage, double knockback) {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        sl.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2.0f, 0.4f);
        int points = (int) (outer * 6);
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            double rr = (inner + outer) * 0.5;
            sl.sendParticles(ParticleTypes.DRAGON_BREATH, at.x + Math.cos(a) * rr, at.y + 0.4, at.z + Math.sin(a) * rr, 2, 0.6, 0.2, 0.6, 0.02);
        }
        AABB box = new AABB(at, at).inflate(outer, 3.0, outer);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, ent -> valid(this, ent))) {
            double dx = e.getX() - at.x;
            double dz = e.getZ() - at.z;
            double d2 = dx * dx + dz * dz;
            if (d2 >= inner * inner && d2 <= outer * outer) {
                e.hurt(this.damageSources().mobAttack(this), damage);
                Vec3 dir = new Vec3(dx, 0, dz).normalize();
                e.push(dir.x * knockback, 0.5, dir.z * knockback);
            }
        }
    }

    /** His own arrows / meteors never hurt (or stagger) him. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() == this) {
            return false;
        }
        return super.hurt(source, amount);
    }

    @Override
    protected void onPhaseTwoStart() {
        super.onPhaseTwoStart();
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.DRAGON_BREATH, getX(), getY() + 2.0, getZ(), 90, 4.0, 2.0, 4.0, 0.1);
            Component line = Component.literal("The Starscourge roars, and the stars themselves answer his call...")
                    .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC);
            for (ServerPlayer p : sl.getPlayers(pl -> pl.distanceToSqr(this) <= 64.0 * 64.0)) {
                p.sendSystemMessage(line);
            }
        }
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        for (int i = 0; i < 3; i++) {
            this.spawnAtLocation(ModItems.SOMBER_SMITHING_STONE.get());
        }
    }
}
