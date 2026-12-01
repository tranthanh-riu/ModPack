package com.eldenringcore.boss;

import com.eldenringcore.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Radagon of the Golden Order / Elden Beast (Erdtree Sanctuary) - the final boss, the hardest moveset.
 * <ul>
 *   <li>Phase 1: golden teleport smash (ring marks where he lands), hammer combo (two swings into an
 *   overhead slam on a marked spot), golden spear throw (real projectile, lightning on impact), holy lightning
 *   pillars (three waves of marked strikes around the player), golden leap slam with a jumpable shockwave.
 *   Retaliates with a golden burst when struck in the open (15%, cooldown). Punishes healing with the spear.</li>
 *   <li>Phase 2 (Elden Beast, second health bar): triple golden slam chain (full ring, outer band, epicentre +
 *   expanding jumpable shockwaves), Elden-light shockwave (burst then five expanding rings), Elden Stars rain
 *   (ten marked strikes), sword-of-light rush combo; the spear becomes a three-spear volley.</li>
 * </ul>
 */
public class RadagonEntity extends EldenBossEntity {

    private Vec3 marked;
    private int counterCooldown = 0;

    public RadagonEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level,
                Component.literal("Radagon of the Golden Order").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                BossEvent.BossBarColor.YELLOW);
        this.maxPoise = 170.0f;
        this.currentPoise = 170.0f;
        this.xpReward = 2500;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 1500.0)
                .add(Attributes.MOVEMENT_SPEED, 0.34)
                .add(Attributes.ATTACK_DAMAGE, 25.0)
                .add(Attributes.ARMOR, 16.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 56.0);
    }

    @Override
    protected boolean usesSecondHealthBar() {
        return true; // Authentic: Radagon of the Golden Order -> Elden Beast!
    }

    @Override
    protected net.minecraft.core.particles.ParticleOptions getPhaseTwoAuraParticle() {
        return ParticleTypes.END_ROD;
    }

    @Override
    protected void onPhaseTwoStart() {
        super.onPhaseTwoStart();
        this.bossEvent.setName(Component.literal("Elden Beast").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        this.bossEvent.setColor(BossEvent.BossBarColor.YELLOW);
    }

    @Override
    protected String getVictoryBannerText() {
        return "GOD SLAIN";
    }

    @Override
    protected void initMoveset() {
        // ---------------------------------------------------------------- Phase 1 (kept in phase 2)
        // 1. Golden teleport smash: a ring marks the spot behind the player, he blinks there and slams.
        this.moveset.add(new BossAttackMove(
                "golden_teleport_smash", "animation.radagon.teleport_smash",
                10, 24, 16, 4.0, 24.0, 24.0f, false, 30,
                (boss, target) -> {
                    RadagonEntity r = (RadagonEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1 && target != null) {
                        Vec3 back = target.getLookAngle().multiply(1, 0, 1);
                        back = back.lengthSqr() < 1.0E-4 ? Vec3.ZERO : back.normalize().scale(2.5);
                        r.marked = new Vec3(target.getX() - back.x, target.getY(), target.getZ() - back.z);
                        boss.playSound(SoundEvents.BEACON_POWER_SELECT, 1.8f, 1.4f);
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.WAX_ON, boss.getX(), boss.getY() + 1.5, boss.getZ(), 30, 0.6, 1.2, 0.6, 0.1);
                        }
                    }
                    if (r.marked == null) {
                        return;
                    }
                    if (t < 13 && t % 2 == 1) {
                        boss.groundTelegraph(r.marked, 4.5, ParticleTypes.WAX_ON);
                    }
                    if (t == 10) {
                        Vec3 m = r.marked;
                        if (!boss.randomTeleport(m.x, m.y, m.z, true)) {
                            boss.teleportTo(m.x, m.y, m.z);
                        }
                        boss.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.8f, 1.2f);
                        if (target != null) {
                            boss.getLookControl().setLookAt(target, 90.0f, 90.0f);
                        }
                    }
                    if (t == 13) {
                        boss.playSound(SoundEvents.ANVIL_LAND, 2.0f, 0.7f);
                        r.blast(r.marked, 4.5, 24.0f, 1.2, ParticleTypes.END_ROD, false);
                        holyLightning(boss, r.marked);
                    }
                    if (t == 20 && target != null) {
                        float roll = boss.getRandom().nextFloat();
                        if (boss.isPhaseTwo() && roll < 0.4f) {
                            boss.queueFollowUp("triple_golden_slam");
                        } else if (roll < 0.45f) {
                            boss.queueFollowUp("hammer_combo");
                        }
                    }
                }
        ));

        // 2. Hammer combo: two swings, then an overhead slam on a spot marked by a ring; may chain.
        this.moveset.add(new BossAttackMove(
                "hammer_combo", "mace_of_spades_phase_1",
                12, 34, 18, 0.0, 6.0, 22.0f, false, 32,
                (boss, target) -> {
                    RadagonEntity r = (RadagonEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 4) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_STRONG, 2.0f, 0.6f);
                        boss.performArcHitbox(5.5, 120.0, 20.0f, 0.6, ParticleTypes.WAX_ON);
                    }
                    if (t == 8 && target != null) {
                        Vec3 step = target.position().subtract(boss.position()).multiply(1, 0, 1);
                        if (step.lengthSqr() > 1.0E-4) {
                            step = step.normalize();
                            boss.setDeltaMovement(step.x * 0.7, 0.05, step.z * 0.7);
                        }
                    }
                    if (t == 13) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_STRONG, 2.0f, 0.5f);
                        boss.performArcHitbox(5.5, 120.0, 22.0f, 0.7, ParticleTypes.WAX_ON);
                        Vec3 fwd = forward(boss);
                        r.marked = boss.position().add(fwd.scale(3.0));
                    }
                    if (r.marked != null && t > 13 && t < 26 && t % 2 == 0) {
                        boss.groundTelegraph(r.marked, 3.5, ParticleTypes.WAX_ON);
                    }
                    if (t == 26 && r.marked != null) {
                        boss.playSound(SoundEvents.ANVIL_LAND, 2.2f, 0.6f);
                        r.blast(r.marked, 3.5, 26.0f, 1.3, ParticleTypes.END_ROD, false);
                        Vec3 c = r.marked;
                        boss.schedule(3, () -> r.shockRing(c, 5.5, 1.2, 14.0f));
                    }
                    if (t == 30 && target != null && boss.getRandom().nextFloat() < 0.35f) {
                        boss.queueFollowUp(boss.distanceToSqr(target) > 64.0 ? "golden_spear" : "holy_pillars");
                    }
                }
        ));

        // 3. Golden spear: a real, fast projectile (sidestep it); lightning bursts where it lands.
        //    Phase 2: a three-spear fan.
        this.moveset.add(new BossAttackMove(
                "golden_spear", "animation.radagon.golden_spear",
                14, 10, 18, 6.0, 30.0, 20.0f, false, 26,
                (boss, target) -> {
                    RadagonEntity r = (RadagonEntity) boss;
                    if (boss.getStateTick() == 3 && target != null) {
                        boss.playSound(SoundEvents.TRIDENT_THROW, 2.0f, 0.7f);
                        boss.playSound(SoundEvents.TRIDENT_THUNDER, 1.4f, 1.3f);
                        Vec3 from = boss.getEyePosition().add(0, 0.3, 0);
                        Vec3 aim = target.position().add(0, target.getBbHeight() * 0.5, 0).subtract(from);
                        if (boss.isPhaseTwo()) {
                            for (int i = -1; i <= 1; i++) {
                                r.launchSpear(from, aim.yRot((float) Math.toRadians(i * 12.0)), 1.15, 20.0f);
                            }
                        } else {
                            r.launchSpear(from, aim, 1.1, 20.0f);
                        }
                    }
                }
        ));

        // 4. Holy lightning pillars: three waves of marked strikes on and around the player.
        this.moveset.add(new BossAttackMove(
                "holy_pillars", "rupture_phase_1",
                16, 12, 22, 0.0, 26.0, 18.0f, false, 24,
                (boss, target) -> {
                    RadagonEntity r = (RadagonEntity) boss;
                    if (boss.getStateTick() == 2 && target != null) {
                        boss.playSound(SoundEvents.BEACON_ACTIVATE, 2.0f, 1.6f);
                        for (int wave = 0; wave < 3; wave++) {
                            final int w = wave;
                            boss.schedule(wave * 10, () -> {
                                LivingEntity tg = boss.getTarget();
                                if (tg == null || !tg.isAlive()) {
                                    return;
                                }
                                Vec3 centre = tg.position();
                                List<Vec3> spots = new ArrayList<>();
                                if (w == 0) {
                                    spots.add(centre);
                                } else {
                                    int n = w == 1 ? 3 : 5;
                                    double rad = w == 1 ? 3.5 : 5.5;
                                    double start = boss.getRandom().nextDouble() * Math.PI * 2;
                                    for (int k = 0; k < n; k++) {
                                        double a = start + Math.PI * 2 * k / n;
                                        spots.add(centre.add(Math.cos(a) * rad, 0, Math.sin(a) * rad));
                                    }
                                    if (w == 2) {
                                        spots.add(centre);
                                    }
                                }
                                for (Vec3 s : spots) {
                                    warn(boss, s, 2.2, ParticleTypes.WAX_ON, 14);
                                }
                                boss.schedule(14, () -> {
                                    holyLightning(boss, spots.get(0));
                                    for (Vec3 s : spots) {
                                        r.pillar(s, 2.2, 18.0f);
                                    }
                                });
                            });
                        }
                    }
                }
        ));

        // 5. Golden leap: leaps onto the player's marked position, slam + a jumpable shockwave.
        this.moveset.add(new BossAttackMove(
                "golden_leap", "obliterate_phase_1",
                14, 22, 20, 6.0, 18.0, 26.0f, false, 18,
                (boss, target) -> {
                    RadagonEntity r = (RadagonEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1 && target != null) {
                        r.marked = target.position();
                        Vec3 leap = r.marked.subtract(boss.position()).multiply(1, 0, 1);
                        boss.setDeltaMovement(leap.x * 0.1, 1.0, leap.z * 0.1);
                        boss.playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.6f, 0.8f);
                    }
                    if (r.marked == null) {
                        return;
                    }
                    if (t < 16 && t % 2 == 0) {
                        boss.groundTelegraph(r.marked, 4.0, ParticleTypes.WAX_ON);
                    }
                    if (t == 16) {
                        Vec3 m = r.marked;
                        boss.teleportTo(m.x, m.y, m.z);
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 2.0f, 0.7f);
                        r.blast(m, 4.0, 26.0f, 1.4, ParticleTypes.END_ROD, false);
                        boss.schedule(3, () -> r.shockRing(m, 6.0, 1.2, 16.0f));
                        boss.schedule(6, () -> r.shockRing(m, 8.5, 1.2, 14.0f));
                    }
                }
        ));

        // 6. Golden retaliation (weight 0): forced by hurt() when he is struck in the open.
        this.moveset.add(new BossAttackMove(
                "golden_retaliation", "unbreakable",
                6, 8, 16, 0.0, 6.0, 18.0f, false, 0,
                (boss, target) -> {
                    if (boss.getStateTick() == 2) {
                        boss.playSound(SoundEvents.BELL_RESONATE, 2.0f, 1.4f);
                        boss.performAoeHitbox(4.0, 18.0f, 1.8, ParticleTypes.WAX_ON);
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.FLASH, boss.getX(), boss.getY() + 1.5, boss.getZ(), 1, 0, 0, 0, 0);
                        }
                    }
                }
        ));

        // ---------------------------------------------------------------- Phase 2: Elden Beast
        // 7. Triple golden slam: full ring -> outer band -> epicentre + expanding jumpable shockwaves.
        this.moveset.add(new BossAttackMove(
                "triple_golden_slam", "animation.radagon.triple_slam",
                14, 40, 24, 0.0, 14.0, 28.0f, true, 34,
                (boss, target) -> {
                    RadagonEntity r = (RadagonEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1) {
                        r.marked = boss.position();
                    }
                    if (r.marked == null) {
                        return;
                    }
                    Vec3 c = r.marked;
                    if (t < 12 && t % 2 == 1) {
                        boss.groundTelegraph(c, 6.0, ParticleTypes.WAX_ON);
                    }
                    if (t == 12) {
                        boss.playSound(SoundEvents.ANVIL_LAND, 2.0f, 0.8f);
                        r.blast(c, 6.0, 20.0f, 0.9, ParticleTypes.END_ROD, false);
                    }
                    if (t > 12 && t < 22 && t % 2 == 0) {
                        boss.groundTelegraph(c, 4.0, ParticleTypes.WAX_ON);
                        boss.groundTelegraph(c, 9.0, ParticleTypes.WAX_ON);
                    }
                    if (t == 22) {
                        boss.playSound(SoundEvents.ANVIL_LAND, 2.2f, 0.7f);
                        r.band(c, 4.0, 9.0, 24.0f, 1.2, false);
                        r.ringParticles(c, 4.0, 9.0, ParticleTypes.WAX_ON);
                    }
                    if (t > 22 && t < 32 && t % 2 == 1) {
                        boss.groundTelegraph(c, 2.5, ParticleTypes.END_ROD);
                    }
                    if (t == 32) {
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 2.5f, 0.6f);
                        r.blast(c, 2.5, 30.0f, 1.6, ParticleTypes.FLASH, false);
                        for (int i = 0; i < 5; i++) {
                            double rad = 4.0 + i * 2.5;
                            boss.schedule(2 + i * 2, () -> r.shockRing(c, rad, 1.2, 22.0f));
                        }
                    }
                    if (t == 38 && target != null && boss.getRandom().nextFloat() < 0.3f) {
                        boss.queueFollowUp("elden_stars");
                    }
                }
        ));

        // 8. Elden-light shockwave: warning ring, burst, then five expanding rings (jump them).
        this.moveset.add(new BossAttackMove(
                "elden_light_shockwave", "blinding_light",
                18, 34, 22, 0.0, 20.0, 20.0f, true, 24,
                (boss, target) -> {
                    RadagonEntity r = (RadagonEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1) {
                        r.marked = boss.position();
                        boss.playSound(SoundEvents.BEACON_ACTIVATE, 2.4f, 0.7f);
                    }
                    if (r.marked == null) {
                        return;
                    }
                    Vec3 c = r.marked;
                    if (t < 14 && t % 2 == 1) {
                        boss.groundTelegraph(c, 3.0, ParticleTypes.END_ROD);
                        boss.groundTelegraph(c, 5.0, ParticleTypes.WAX_ON);
                    }
                    if (t == 14) {
                        boss.playSound(SoundEvents.WARDEN_SONIC_BOOM, 2.0f, 1.4f);
                        r.blast(c, 3.0, 20.0f, 1.4, ParticleTypes.FLASH, true);
                    }
                    if (t >= 17 && t <= 29 && (t - 17) % 3 == 0) {
                        double rad = 5.0 + (t - 17);
                        r.shockRing(c, rad, 1.4, 16.0f);
                    }
                }
        ));

        // 9. Elden Stars: ten marked strikes rain around the player over ~3.5 seconds.
        this.moveset.add(new BossAttackMove(
                "elden_stars", "core_beam_phase_2",
                16, 10, 20, 0.0, 30.0, 16.0f, true, 22,
                (boss, target) -> {
                    RadagonEntity r = (RadagonEntity) boss;
                    if (boss.getStateTick() == 2 && target != null) {
                        boss.playSound(SoundEvents.BEACON_ACTIVATE, 2.4f, 1.8f);
                        for (int i = 0; i < 10; i++) {
                            final int idx = i;
                            boss.schedule(i * 6, () -> {
                                LivingEntity tg = boss.getTarget();
                                if (tg == null || !tg.isAlive()) {
                                    return;
                                }
                                Vec3 at = idx % 3 == 0 ? tg.position()
                                        : tg.position().add((boss.getRandom().nextDouble() - 0.5) * 8.0, 0,
                                        (boss.getRandom().nextDouble() - 0.5) * 8.0);
                                warn(boss, at, 2.4, ParticleTypes.END_ROD, 14);
                                boss.schedule(14, () -> r.starFall(at));
                            });
                        }
                    }
                }
        ));

        // 10. Sword-of-light rush: dash, sweep, dash, sweep, thrust; chains into slams.
        this.moveset.add(new BossAttackMove(
                "sword_of_light_rush", "sword_of_light_phase_2",
                12, 28, 18, 3.0, 14.0, 22.0f, true, 26,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if ((t == 1 || t == 10) && target != null) {
                        Vec3 dash = target.position().subtract(boss.position()).multiply(1, 0, 1);
                        if (dash.lengthSqr() > 1.0E-4) {
                            dash = dash.normalize();
                            boss.setDeltaMovement(dash.x * 1.4, 0.1, dash.z * 1.4);
                        }
                        boss.playSound(SoundEvents.TRIDENT_RIPTIDE_2, 1.6f, 1.2f);
                    }
                    if (t == 5 || t == 14) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.0f, 0.8f);
                        boss.performArcHitbox(5.5, 150.0, 22.0f, 0.6, ParticleTypes.WAX_ON);
                    }
                    if (t == 22) {
                        boss.playSound(SoundEvents.TRIDENT_THUNDER, 1.6f, 1.6f);
                        boss.performArcHitbox(6.5, 40.0, 26.0f, 1.4, ParticleTypes.END_ROD);
                    }
                    if (t == 25 && target != null) {
                        float roll = boss.getRandom().nextFloat();
                        if (roll < 0.4f) {
                            boss.queueFollowUp("triple_golden_slam");
                        } else if (roll < 0.7f) {
                            boss.queueFollowUp("golden_teleport_smash");
                        }
                    }
                }
        ));
    }

    // ------------------------------------------------------------------------------------------------ AI hooks

    @Override
    public void customServerAiStep() {
        super.customServerAiStep();
        if (this.counterCooldown > 0) {
            this.counterCooldown--;
        }
    }

    /** Healing at range is punished with the golden spear. */
    @Override
    protected BossAttackMove pickMove(double distSqr) {
        LivingEntity target = this.getTarget();
        if (target != null && target.isUsingItem() && distSqr >= 6.0 * 6.0 && distSqr <= 30.0 * 30.0) {
            for (BossAttackMove move : this.moveset) {
                if (move.id().equals("golden_spear")) {
                    return move;
                }
            }
        }
        return super.pickMove(distSqr);
    }

    /** Unflinching: struck in the open, he sometimes answers at once with a golden burst. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean open = this.getBossState() == BossState.APPROACH || this.getBossState() == BossState.IDLE;
        boolean counter = open && !this.level().isClientSide() && this.counterCooldown <= 0
                && source.getDirectEntity() instanceof Player p && this.distanceToSqr(p) < 25.0
                && this.getRandom().nextFloat() < 0.15f;
        boolean damaged = super.hurt(source, amount);
        if (counter && damaged && this.isAlive() && this.getBossState() == BossState.APPROACH) {
            this.counterCooldown = 100;
            this.forceMove("golden_retaliation");
        }
        return damaged;
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static Vec3 forward(EldenBossEntity boss) {
        Vec3 look = boss.getLookAngle().multiply(1, 0, 1);
        return look.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : look.normalize();
    }

    /** Repeats a ground warning ring every 3 ticks for {@code ticks} ticks. */
    private static void warn(EldenBossEntity boss, Vec3 at, double radius, ParticleOptions particle, int ticks) {
        for (int k = 0; k < ticks; k += 3) {
            boss.schedule(k, () -> boss.groundTelegraph(at, radius, particle));
        }
    }

    /** Visual-only lightning (no fire, no vanilla damage). */
    private static void holyLightning(EldenBossEntity boss, Vec3 at) {
        if (boss.level() instanceof ServerLevel sl) {
            LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(sl);
            if (bolt != null) {
                bolt.moveTo(at);
                bolt.setVisualOnly(true);
                sl.addFreshEntity(bolt);
            }
        }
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

    private void hit(LivingEntity e, Vec3 from, float damage, double knockback, boolean holy) {
        e.hurt(holy ? this.damageSources().indirectMagic(this, this) : this.damageSources().mobAttack(this), damage);
        Vec3 push = e.position().subtract(from).multiply(1, 0, 1);
        if (push.lengthSqr() > 1.0E-4 && knockback > 0) {
            push = push.normalize();
            e.push(push.x * knockback, 0.4, push.z * knockback);
        }
    }

    /** Circular blast at a point. */
    private void blast(Vec3 at, double radius, float damage, double knockback, ParticleOptions particle, boolean holy) {
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(particle, at.x, at.y + 0.4, at.z, 40, radius * 0.45, 0.4, radius * 0.45, 0.08);
        }
        for (LivingEntity e : this.victims(at, 0.0, radius, false)) {
            this.hit(e, at, damage, knockback, holy);
        }
    }

    /** Hits only the band between {@code inner} and {@code outer}. */
    private void band(Vec3 at, double inner, double outer, float damage, double knockback, boolean groundedOnly) {
        for (LivingEntity e : this.victims(at, inner, outer, groundedOnly)) {
            this.hit(e, at, damage, knockback, true);
        }
    }

    private void ringParticles(Vec3 c, double inner, double outer, ParticleOptions particle) {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        int points = (int) (outer * 8);
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            double rr = inner + (outer - inner) * this.random.nextDouble();
            sl.sendParticles(particle, c.x + Math.cos(a) * rr, c.y + 0.3, c.z + Math.sin(a) * rr, 1, 0.05, 0.3, 0.05, 0.05);
        }
    }

    /** An expanding golden shockwave ring at {@code radius}: grounded targets inside its width are hit. */
    private void shockRing(Vec3 c, double radius, double width, float damage) {
        this.groundTelegraph(c, radius, ParticleTypes.WAX_ON);
        this.groundTelegraph(c, radius, ParticleTypes.END_ROD);
        this.band(c, Math.max(0.0, radius - width), radius + width, damage, 0.9, true);
    }

    /** A holy lightning pillar on a marked spot. */
    private void pillar(Vec3 at, double radius, float damage) {
        if (this.level() instanceof ServerLevel sl) {
            for (int h = 0; h < 8; h++) {
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + h, at.z, 3, 0.25, 0.3, 0.25, 0.02);
            }
            sl.sendParticles(ParticleTypes.WAX_ON, at.x, at.y + 0.4, at.z, 20, radius * 0.4, 0.3, radius * 0.4, 0.05);
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.TRIDENT_THUNDER, SoundSource.HOSTILE, 1.2f, 1.4f);
        }
        for (LivingEntity e : this.victims(at, 0.0, radius, false)) {
            this.hit(e, at, damage, 0.4, true);
        }
    }

    /** An Elden Star landing on a marked spot. */
    private void starFall(Vec3 at) {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        for (int h = 0; h < 12; h++) {
            sl.sendParticles(ParticleTypes.END_ROD, at.x, at.y + h, at.z, 2, 0.1, 0.2, 0.1, 0.0);
        }
        sl.sendParticles(ParticleTypes.FLASH, at.x, at.y + 0.5, at.z, 1, 0, 0, 0, 0);
        sl.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.HOSTILE, 2.0f, 0.6f);
        for (LivingEntity e : this.victims(at, 0.0, 2.4, false)) {
            this.hit(e, at, 16.0f, 0.5, true);
        }
    }

    /** Golden spear: a real straight-flying projectile; holy lightning bursts where it lands. */
    private void launchSpear(Vec3 from, Vec3 dir, double speed, float damage) {
        if (!(this.level() instanceof ServerLevel level) || dir.lengthSqr() < 1.0E-6) {
            return;
        }
        final RadagonEntity owner = this;
        Vec3 velocity = dir.normalize().scale(speed);
        SmallFireball spear = new SmallFireball(level, owner, velocity.x, velocity.y, velocity.z) {
            @Override
            public void tick() {
                super.tick();
                if (this.level().isClientSide() || !this.isAlive()) {
                    return;
                }
                if (this.tickCount > 60) {
                    this.discard();
                    return;
                }
                this.hurtMarked = true; // keep the client in sync with the server-side flight path
                ((ServerLevel) this.level()).sendParticles(ParticleTypes.WAX_ON, getX(), getY(), getZ(), 3, 0.08, 0.08, 0.08, 0.0);
                ((ServerLevel) this.level()).sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY(), getZ(), 1, 0.05, 0.05, 0.05, 0.0);
            }

            @Override
            protected float getInertia() {
                return 1.0f;
            }

            @Override
            protected boolean shouldBurn() {
                return false;
            }

            @Override
            protected boolean canHitEntity(Entity entity) {
                return super.canHitEntity(entity) && entity != owner;
            }

            @Override
            protected void onHit(HitResult result) {
                if (this.level().isClientSide()) {
                    return;
                }
                if (result instanceof EntityHitResult ehr && ehr.getEntity() instanceof LivingEntity living) {
                    living.hurt(this.damageSources().indirectMagic(this, owner), damage);
                }
                Vec3 at = this.position();
                holyLightning(owner, at);
                owner.blast(at, 2.5, damage * 0.5f, 0.6, ParticleTypes.ELECTRIC_SPARK, true);
                this.discard();
            }

            @Override
            public boolean isPickable() {
                return false;
            }

            @Override
            public boolean hurt(DamageSource source, float amount) {
                return false;
            }

            @Override
            public boolean shouldBeSaved() {
                return false;
            }
        };
        spear.xPower = 0.0;
        spear.yPower = 0.0;
        spear.zPower = 0.0;
        spear.setPos(from.x, from.y, from.z);
        spear.setDeltaMovement(velocity);
        level.addFreshEntity(spear);
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        for (int i = 0; i < 5; i++) this.spawnAtLocation(ModItems.SOMBER_SMITHING_STONE.get());
    }
}
