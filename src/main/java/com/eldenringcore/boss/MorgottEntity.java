package com.eldenringcore.boss;

import com.eldenringcore.combat.StatusBuildupManager;
import com.eldenringcore.combat.StatusEffectType;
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
 * Wave 3 Demigod Boss: Morgott, the Omen King (Leyndell)
 * <ul>
 *   <li>Phase 1: holy spear charge, golden sword rain (blades fall on ringed spots), staff combo that chains
 *   into the cursed sword, cursed sword overhead, holy dagger throw (real fast projectiles), holy hammer slam
 *   (ring around him), backstep that chains into the spear charge as a gap closer.</li>
 *   <li>Phase 2 (&lt; 55% HP): cursed-blood slice (Bleed) that chains into the cursed blood spear volley
 *   (burning projectiles that stack Bleed), bloodflame eruption line (ringed pillars walking towards the
 *   player). Every cursed weapon now stacks Bleed.</li>
 * </ul>
 */
public class MorgottEntity extends EldenBossEntity {

    public MorgottEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level,
                Component.literal("Morgott, the Omen King").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                BossEvent.BossBarColor.YELLOW);
        this.maxPoise = 150.0f;
        this.currentPoise = 150.0f;
        this.xpReward = 1000;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 1050.0)
                .add(Attributes.MOVEMENT_SPEED, 0.36)
                .add(Attributes.ATTACK_DAMAGE, 20.0)
                .add(Attributes.ARMOR, 13.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.9)
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    @Override
    protected float getPhaseTwoThreshold() {
        return 0.55f; // Authentic Elden Ring: Morgott unleashes Cursed Bloodflame at ~55% HP
    }

    @Override
    protected net.minecraft.core.particles.ParticleOptions getPhaseTwoAuraParticle() {
        return ParticleTypes.CRIMSON_SPORE;
    }

    @Override
    protected String getVictoryBannerText() {
        return "DEMIGOD FELLED";
    }

    @Override
    protected void initMoveset() {
        // ---------------------------------------------------------------- Phase 1
        // 1. Holy spear charge: lunging thrust (also the gap closer after the backstep).
        this.moveset.add(new BossAttackMove(
                "holy_spear_charge", "animation.morgott.spear_charge",
                14, 10, 16, 3.0, 14.0, 20.0f, false, 30,
                (boss, target) -> {
                    if (boss.getStateTick() == 1 && target != null) {
                        Vec3 lunge = target.position().subtract(boss.position()).multiply(1, 0, 1).normalize();
                        boss.setDeltaMovement(lunge.x * 1.5, 0.1, lunge.z * 1.5);
                        boss.playSound(SoundEvents.TRIDENT_RIPTIDE_2, 1.5f, 1.2f);
                    }
                    if (boss.getStateTick() == 6) {
                        boss.performArcHitbox(5.5, 70.0, 20.0f, 1.0, ParticleTypes.END_ROD);
                    }
                    if (boss.getStateTick() == 9 && target != null && boss.distanceToSqr(target) < 4.5 * 4.5
                            && boss.getRandom().nextFloat() < 0.35f) {
                        boss.queueFollowUp("staff_combo");
                    }
                }
        ));

        // 2. Golden sword rain: holy blades rain down on ringed spots around the player, one after another.
        this.moveset.add(new BossAttackMove(
                "sword_rain", "animation.morgott.sword_rain",
                18, 10, 22, 0.0, 20.0, 12.0f, false, 25,
                (boss, target) -> {
                    MorgottEntity m = (MorgottEntity) boss;
                    if (boss.getStateTick() == 2 && target != null) {
                        boss.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 2.0f, 0.6f);
                        Vec3 centre = target.position();
                        for (int i = 0; i < 6; i++) {
                            Vec3 spot = i == 0 ? centre : centre.add((boss.getRandom().nextDouble() - 0.5) * 10, 0,
                                    (boss.getRandom().nextDouble() - 0.5) * 10);
                            int delay = i * 4;
                            for (int k = 0; k < 14; k += 2) {
                                boss.schedule(delay + k, () -> boss.groundTelegraph(spot, 2.0, ParticleTypes.WAX_ON));
                            }
                            boss.schedule(delay + 8, () -> m.fallingBladeVisual(spot));
                            boss.schedule(delay + 14, () -> m.blastAt(spot, 2.0, 12.0f, 0.3, ParticleTypes.END_ROD, false));
                        }
                    }
                }
        ));

        // 3. Staff combo: three cane sweeps, chains into the cursed sword (cursed blood slice in phase 2).
        this.moveset.add(new BossAttackMove(
                "staff_combo", "swing_staff",
                10, 20, 14, 0.0, 4.5, 12.0f, false, 30,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 3 || t == 10 || t == 17) {
                        if (target != null) {
                            Vec3 step = target.position().subtract(boss.position()).multiply(1, 0, 1).normalize();
                            boss.setDeltaMovement(step.x * 0.35, 0.0, step.z * 0.35);
                        }
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.6f, t == 17 ? 0.7f : 1.0f);
                        boss.performArcHitbox(4.6, 130.0, t == 17 ? 14.0f : 11.0f, t == 17 ? 0.8 : 0.3, ParticleTypes.SWEEP_ATTACK);
                    }
                    if (t == 19 && boss.getRandom().nextFloat() < 0.55f) {
                        boss.queueFollowUp(boss.isPhaseTwo() ? "cursed_blood_slice" : "cursed_sword");
                    }
                }
        ));

        // 4. Cursed sword: conjures his cursed greatsword for a wide overhead cleave.
        this.moveset.add(new BossAttackMove(
                "cursed_sword", "animation.morgott.cursed_slice",
                14, 10, 18, 0.0, 6.0, 20.0f, false, 18,
                (boss, target) -> {
                    if (boss.getStateTick() == 4) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_STRONG, 1.8f, 0.6f);
                        boss.performArcHitbox(6.0, 110.0, 20.0f, 1.0, ParticleTypes.CRIT);
                        if (boss.isPhaseTwo()) {
                            bleedArc(boss, 6.0, 110.0, 30.0f);
                        }
                    }
                }
        ));

        // 5. Holy dagger throw: three fast golden daggers in a fan (real projectiles, side-step them).
        this.moveset.add(new BossAttackMove(
                "holy_dagger_throw", "shoot",
                12, 12, 16, 6.0, 26.0, 10.0f, false, 25,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (target != null && (t == 2 || t == 6 || t == 10)) {
                        boss.playSound(SoundEvents.TRIDENT_THROW, 1.5f, 1.4f);
                        Vec3 from = boss.getEyePosition();
                        Vec3 aim = new Vec3(target.getX(), target.getY(0.5), target.getZ());
                        double spread = t == 2 ? 0.0 : (t == 6 ? -1.6 : 1.6);
                        Vec3 side = aim.subtract(from).multiply(1, 0, 1).normalize().cross(new Vec3(0, 1, 0)).scale(spread);
                        throwProjectile(boss, from, aim.add(side), 2.4f, 10.0f, 0.0f, 0.0f);
                    }
                }
        ));

        // 6. Holy hammer slam: a golden ring around him, then a holy shockwave.
        this.moveset.add(new BossAttackMove(
                "holy_hammer_slam", "lightning_call",
                10, 16, 20, 0.0, 5.5, 22.0f, false, 18,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t < 12 && t % 2 == 0) {
                        boss.groundTelegraph(boss.position(), 5.5, ParticleTypes.END_ROD);
                    }
                    if (t == 12) {
                        boss.playSound(SoundEvents.LIGHTNING_BOLT_THUNDER, 1.4f, 1.3f);
                        boss.performAoeHitbox(5.5, 22.0f, 1.2, ParticleTypes.END_ROD);
                    }
                }
        ));

        // 7. Backstep: hops away from a player hugging him, then closes the gap with the spear charge.
        this.moveset.add(new BossAttackMove(
                "backstep", "teleport",
                4, 8, 4, 0.0, 3.5, 0.0f, false, 14,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1 && target != null) {
                        Vec3 away = boss.position().subtract(target.position()).multiply(1, 0, 1).normalize();
                        boss.setDeltaMovement(away.x * 1.3, 0.4, away.z * 1.3);
                        boss.playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.2f, 1.4f);
                    }
                    if (t == 7) {
                        boss.queueFollowUp(boss.getRandom().nextFloat() < 0.65f ? "holy_spear_charge" : "holy_dagger_throw");
                    }
                }
        ));

        // ---------------------------------------------------------------- Phase 2
        // 8. Cursed-blood slice: wide bloodflame slash (Bleed), often chained into the blood spear volley.
        this.moveset.add(new BossAttackMove(
                "cursed_blood_slice", "animation.morgott.cursed_slice",
                16, 10, 18, 0.0, 7.5, 24.0f, true, 35,
                (boss, target) -> {
                    if (boss.getStateTick() == 3) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.8f, 0.6f);
                        boss.performArcHitbox(7.5, 130.0, 24.0f, 1.1, ParticleTypes.CRIMSON_SPORE);
                        bleedArc(boss, 7.5, 130.0, 55.0f);
                    }
                    if (boss.getStateTick() == 9 && boss.getRandom().nextFloat() < 0.4f) {
                        boss.queueFollowUp("cursed_blood_spears");
                    }
                }
        ));

        // 9. Cursed blood spear volley: five burning blood spears (real projectiles, Bleed + fire on hit).
        this.moveset.add(new BossAttackMove(
                "cursed_blood_spears", "barrage",
                14, 18, 20, 0.0, 28.0, 12.0f, true, 28,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t < 6 && boss.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.CRIMSON_SPORE, boss.getX(), boss.getY() + 3.0, boss.getZ(), 10, 1.5, 0.3, 1.5, 0.02);
                    }
                    if (target != null && t >= 6 && t <= 18 && (t - 6) % 3 == 0) {
                        boss.playSound(SoundEvents.BLAZE_SHOOT, 1.4f, 0.6f);
                        int idx = (t - 6) / 3;   // 0..4
                        Vec3 base = boss.position().add(0, 3.0, 0);
                        Vec3 fwd = target.position().subtract(boss.position()).multiply(1, 0, 1).normalize();
                        Vec3 side = fwd.cross(new Vec3(0, 1, 0)).scale((idx - 2) * 0.9);
                        Vec3 from = base.add(side);
                        Vec3 aim = new Vec3(target.getX(), target.getY(0.5), target.getZ());
                        throwProjectile(boss, from, aim, 2.2f, 12.0f, 1.5f, 18.0f);
                    }
                }
        ));

        // 10. Bloodflame eruption: a line of ringed pillars bursts from Morgott towards the player, one by one.
        this.moveset.add(new BossAttackMove(
                "bloodflame_eruption", "lightning_call",
                16, 8, 24, 3.0, 18.0, 18.0f, true, 22,
                (boss, target) -> {
                    MorgottEntity m = (MorgottEntity) boss;
                    if (boss.getStateTick() == 2 && target != null) {
                        boss.playSound(SoundEvents.FIRECHARGE_USE, 2.0f, 0.5f);
                        Vec3 dir = target.position().subtract(boss.position()).multiply(1, 0, 1).normalize();
                        for (int i = 1; i <= 7; i++) {
                            Vec3 spot = boss.position().add(dir.scale(i * 2.5));
                            int delay = i * 3;
                            for (int k = 0; k < 12; k += 2) {
                                boss.schedule(delay + k, () -> boss.groundTelegraph(spot, 1.8, ParticleTypes.CRIMSON_SPORE));
                            }
                            boss.schedule(delay + 12, () -> m.blastAt(spot, 1.8, 18.0f, 0.5, ParticleTypes.FLAME, true));
                        }
                    }
                }
        ));
    }

    // ---------------------------------------------------------------- helpers

    private static boolean valid(EldenBossEntity boss, LivingEntity e) {
        return e != boss && e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
    }

    /** Bleed build-up for everything inside the frontal arc of a cursed swing. */
    private static void bleedArc(EldenBossEntity boss, double reach, double arcDegrees, float bleed) {
        Vec3 forward = boss.getLookAngle().multiply(1, 0, 1).normalize();
        double minDot = Math.cos(Math.toRadians(arcDegrees * 0.5));
        AABB box = boss.getBoundingBox().inflate(reach, 2.0, reach);
        for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, box, ent -> valid(boss, ent))) {
            Vec3 to = e.position().subtract(boss.position()).multiply(1, 0, 1);
            if (to.length() <= reach && to.length() > 0.001 && forward.dot(to.normalize()) >= minDot) {
                StatusBuildupManager.addBuildup(e, boss, StatusEffectType.BLEED, bleed);
            }
        }
    }

    /**
     * A straight-flying projectile (holy dagger / blood spear). With {@code bleed > 0} it burns and stacks Bleed.
     * No gravity so it flies straight and fast; removed after 40 ticks.
     */
    private static void throwProjectile(EldenBossEntity boss, Vec3 from, Vec3 aim, float velocity, float damage,
                                        float inaccuracy, float bleed) {
        Arrow blade = bleed > 0.0f
                ? new Arrow(boss.level(), boss) {
                    @Override
                    protected void doPostHurtEffects(LivingEntity hit) {
                        super.doPostHurtEffects(hit);
                        StatusBuildupManager.addBuildup(hit, boss, StatusEffectType.BLEED, bleed);
                    }
                }
                : new Arrow(boss.level(), boss);
        blade.setPos(from.x, from.y, from.z);
        blade.shoot(aim.x - from.x, aim.y - from.y, aim.z - from.z, velocity, inaccuracy);
        blade.setBaseDamage(Math.max(0.5, damage / velocity));
        blade.setNoGravity(true);
        blade.setCritArrow(true);
        if (bleed > 0.0f) {
            blade.setSecondsOnFire(100);
        }
        blade.pickup = AbstractArrow.Pickup.DISALLOWED;
        boss.level().addFreshEntity(blade);
        boss.schedule(40, () -> {
            if (blade.isAlive()) {
                blade.discard();
            }
        });
    }

    /** A golden blade streaking down onto a ringed spot (visual before the hit). */
    private void fallingBladeVisual(Vec3 spot) {
        if (this.level() instanceof ServerLevel sl) {
            for (int h = 0; h < 12; h++) {
                sl.sendParticles(ParticleTypes.END_ROD, spot.x, spot.y + 1 + h, spot.z, 1, 0.05, 0.1, 0.05, 0.0);
            }
            sl.playSound(null, spot.x, spot.y, spot.z, SoundEvents.TRIDENT_THROW, SoundSource.HOSTILE, 1.2f, 1.6f);
        }
    }

    /** A blast at an arbitrary spot; {@code cursed} blasts also stack Bleed. */
    private void blastAt(Vec3 at, double radius, float damage, double knockback, ParticleOptions particle, boolean cursed) {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        sl.playSound(null, at.x, at.y, at.z, cursed ? SoundEvents.BLAZE_SHOOT : SoundEvents.ARROW_HIT,
                SoundSource.HOSTILE, 1.6f, cursed ? 0.5f : 1.4f);
        sl.sendParticles(particle, at.x, at.y + 0.8, at.z, 25, radius * 0.4, 0.8, radius * 0.4, 0.05);
        if (cursed) {
            sl.sendParticles(ParticleTypes.CRIMSON_SPORE, at.x, at.y + 1.5, at.z, 30, 0.4, 1.5, 0.4, 0.05);
        }
        AABB box = new AABB(at, at).inflate(radius, 3.0, radius);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, ent -> valid(this, ent))) {
            double dx = e.getX() - at.x;
            double dz = e.getZ() - at.z;
            if (dx * dx + dz * dz <= radius * radius) {
                e.hurt(this.damageSources().mobAttack(this), damage);
                e.push(0, 0.35 + knockback * 0.3, 0);
                e.hurtMarked = true;
                if (cursed) {
                    StatusBuildupManager.addBuildup(e, this, StatusEffectType.BLEED, 25.0f);
                    e.setSecondsOnFire(3);
                }
            }
        }
    }

    /** His own blades never hurt (or stagger) him. */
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
            sl.sendParticles(ParticleTypes.CRIMSON_SPORE, getX(), getY() + 2.0, getZ(), 80, 3.0, 2.0, 3.0, 0.1);
            Component quote = Component.literal("Morgott: \"The thrones... stained by my curse... Such shame I cannot bear.\"")
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC);
            for (ServerPlayer p : sl.getPlayers(pl -> pl.distanceToSqr(this) <= 56.0 * 56.0)) {
                p.sendSystemMessage(quote);
            }
        }
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        this.spawnAtLocation(ModItems.SOMBER_SMITHING_STONE.get());
        this.spawnAtLocation(ModItems.SOMBER_SMITHING_STONE.get());
    }
}
