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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Rennala, Queen of the Full Moon (Raya Lucaria).
 * <ul>
 *   <li>Phase 1 (Lunar barrier): a moon-glass barrier cuts all damage to 30% until it takes 8 hits; when it shatters
 *   she is stance-broken (crit window) and the barrier re-forms after ~13 s. Moves: homing glintstone barrage
 *   (5 real, slow-steering bolts), great shard fan, lunar barrier wave (re-raises a broken barrier), glintstone
 *   crystal ring burst (inner blast, then outer ring), and a moonlight blink away when the player gets close.</li>
 *   <li>Phase 2 (Full Moon, second health bar): Comet Azur (marked line, then an explosion front marching down it
 *   plus a lingering beam), Rennala's Full Moon (slow huge homing moon with its blast radius drawn on the ground),
 *   glintstone stars (delayed strikes around the player), spirit summons (Vex stand-ins, max 3 alive).</li>
 * </ul>
 */
public class RennalaEntity extends EldenBossEntity {

    private static final String SPIRIT_TAG = "eldenring_rennala_spirit";
    private static final int MAX_SPIRITS = 3;
    private static final int BARRIER_MAX = 8;
    private static final int BARRIER_REFORM_TICKS = 260;

    private int barrierHits = BARRIER_MAX;
    private int barrierReform = 0;
    private int teleportCooldown = 0;
    /** Teleport destination / attack centre. */
    private Vec3 marked;
    /** Locked Comet Azur direction. */
    private Vec3 beamDir;

    public RennalaEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level,
                Component.literal("Rennala, Queen of the Full Moon").withStyle(ChatFormatting.AQUA),
                BossEvent.BossBarColor.BLUE);
        this.maxPoise = 90.0f;
        this.currentPoise = 90.0f;
        this.xpReward = 650;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 700.0)
                .add(Attributes.MOVEMENT_SPEED, 0.27)
                .add(Attributes.ATTACK_DAMAGE, 14.0)
                .add(Attributes.ARMOR, 8.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.75)
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    @Override
    protected boolean usesSecondHealthBar() {
        return true; // Authentic: Phase 1 Sweetings Shield -> Phase 2 Full Moon Arena
    }

    @Override
    protected net.minecraft.core.particles.ParticleOptions getPhaseTwoAuraParticle() {
        return ParticleTypes.SOUL_FIRE_FLAME;
    }

    @Override
    protected String getVictoryBannerText() {
        return "LEGEND FELLED";
    }

    @Override
    protected void initMoveset() {
        // ---------------------------------------------------------------- Both phases
        // 1. Glintstone barrage: five slow-homing bolts from alternating sides; may chain.
        this.moveset.add(new BossAttackMove(
                "glintstone_barrage", "animation.rennala.glintstone_barrage",
                14, 30, 18, 4.0, 28.0, 10.0f, false, 30,
                (boss, target) -> {
                    RennalaEntity r = (RennalaEntity) boss;
                    int t = boss.getStateTick();
                    if (target != null && (t == 2 || t == 7 || t == 12 || t == 17 || t == 22)) {
                        boss.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.6f, 1.2f + t * 0.015f);
                        double side = ((t / 5) % 2 == 0) ? 1.3 : -1.3;
                        Vec3 from = boss.getEyePosition().add(rightOf(boss).scale(side)).add(0, 0.6, 0);
                        Vec3 dir = aimAt(target).subtract(from);
                        boolean p2 = boss.isPhaseTwo();
                        r.launchGlint(from, dir, p2 ? 0.7 : 0.55, 0.07, p2 ? 10.0f : 8.0f, 0.0, ParticleTypes.END_ROD, 70, false);
                    }
                    if (t == 26 && target != null) {
                        float roll = boss.getRandom().nextFloat();
                        if (boss.isPhaseTwo() && roll < 0.25f) {
                            boss.queueFollowUp("comet_azur");
                        } else if (roll < 0.45f) {
                            boss.queueFollowUp(boss.distanceToSqr(target) < 36.0 ? "crystal_burst" : "great_shard_fan");
                        }
                    }
                }
        ));

        // 2. Great glintstone shard fan: a fast, non-homing fan (3 shards, 5 + a staggered second fan in phase 2).
        this.moveset.add(new BossAttackMove(
                "great_shard_fan", "summon_fireball",
                16, 12, 20, 5.0, 26.0, 12.0f, false, 20,
                (boss, target) -> {
                    RennalaEntity r = (RennalaEntity) boss;
                    int t = boss.getStateTick();
                    if (target == null) {
                        return;
                    }
                    if (t == 3 || (t == 9 && boss.isPhaseTwo())) {
                        boss.playSound(SoundEvents.ILLUSIONER_CAST_SPELL, 1.6f, 1.4f);
                        Vec3 from = boss.getEyePosition().add(0, 0.4, 0);
                        Vec3 base = aimAt(target).subtract(from);
                        int count = boss.isPhaseTwo() ? 5 : 3;
                        double offset = t == 9 ? 7.0 : 0.0;
                        for (int i = 0; i < count; i++) {
                            double deg = (i - (count - 1) / 2.0) * 14.0 + offset;
                            r.launchGlint(from, base.yRot((float) Math.toRadians(deg)), 0.85, 0.0, 12.0f, 0.0,
                                    ParticleTypes.END_ROD, 50, false);
                        }
                    }
                }
        ));

        // 3. Glintstone crystal ring burst: inner blast (ring warning), then an outer crystal ring.
        //    Step out for the first, step back in for the second.
        this.moveset.add(new BossAttackMove(
                "crystal_burst", "rage_mode",
                10, 30, 22, 0.0, 10.0, 14.0f, false, 22,
                (boss, target) -> {
                    RennalaEntity r = (RennalaEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1) {
                        r.marked = boss.position();
                        boss.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 2.0f, 0.8f);
                    }
                    if (r.marked == null) {
                        return;
                    }
                    if (t < 14 && t % 2 == 1) {
                        boss.groundTelegraph(r.marked, 4.5, ParticleTypes.END_ROD);
                    }
                    if (t == 14) {
                        boss.playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 2.2f, 0.9f);
                        r.crystalRing(r.marked, 0.0, 4.5, 14.0f);
                    }
                    if (t > 14 && t < 26 && t % 2 == 0) {
                        boss.groundTelegraph(r.marked, 5.0, ParticleTypes.ENCHANT);
                        boss.groundTelegraph(r.marked, 9.5, ParticleTypes.END_ROD);
                    }
                    if (t == 26) {
                        boss.playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 2.4f, 0.7f);
                        r.crystalRing(r.marked, 5.0, 9.5, 12.0f);
                    }
                    if (t == 28 && boss.getRandom().nextFloat() < 0.4f) {
                        boss.queueFollowUp("moonlight_teleport");
                    }
                }
        ));

        // 4. Moonlight blink (weight 0): picked by pickMove when the player gets close. A ring marks where she
        //    will reappear, a light shove on arrival, then usually a barrage (or Comet Azur in phase 2).
        this.moveset.add(new BossAttackMove(
                "moonlight_teleport", "teleport",
                4, 16, 8, 0.0, 48.0, 0.0f, false, 0,
                (boss, target) -> {
                    RennalaEntity r = (RennalaEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1) {
                        r.teleportCooldown = 120;
                        r.marked = r.findBlinkSpot(target);
                        boss.playSound(SoundEvents.ILLUSIONER_PREPARE_MIRROR, 1.6f, 1.2f);
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.END_ROD, boss.getX(), boss.getY() + 1.2, boss.getZ(), 30, 0.5, 1.0, 0.5, 0.05);
                        }
                    }
                    if (r.marked == null) {
                        return;
                    }
                    if (t <= 9 && t % 2 == 1) {
                        boss.groundTelegraph(r.marked, 1.6, ParticleTypes.SOUL_FIRE_FLAME);
                    }
                    if (t == 9) {
                        Vec3 m = r.marked;
                        if (boss.randomTeleport(m.x, m.y, m.z, true)) {
                            boss.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.6f, 1.3f);
                            boss.performAoeHitbox(2.5, 4.0f, 1.0, ParticleTypes.END_ROD);
                        }
                    }
                    if (t == 12 && target != null) {
                        float roll = boss.getRandom().nextFloat();
                        if (boss.isPhaseTwo() && roll < 0.4f) {
                            boss.queueFollowUp("comet_azur");
                        } else if (roll < 0.7f) {
                            boss.queueFollowUp("glintstone_barrage");
                        }
                    }
                }
        ));

        // ---------------------------------------------------------------- Phase 1 only (filtered in pickMove)
        // 5. Lunar barrier: warning ring, then a knockback wave; re-raises half of a broken barrier.
        this.moveset.add(new BossAttackMove(
                "lunar_barrier", "animation.rennala.lunar_barrier",
                8, 16, 18, 0.0, 6.0, 13.0f, false, 25,
                (boss, target) -> {
                    RennalaEntity r = (RennalaEntity) boss;
                    int t = boss.getStateTick();
                    if (t < 13 && t % 2 == 1) {
                        boss.groundTelegraph(boss.position(), 6.0, ParticleTypes.ENCHANT);
                    }
                    if (t == 13) {
                        boss.playSound(SoundEvents.BEACON_DEACTIVATE, 1.8f, 1.4f);
                        boss.performAoeHitbox(6.0, 13.0f, 1.8, ParticleTypes.END_ROD);
                        if (r.barrierHits < BARRIER_MAX / 2) {
                            r.barrierHits = BARRIER_MAX / 2;
                            r.barrierReform = 0;
                            boss.playSound(SoundEvents.BEACON_ACTIVATE, 1.6f, 1.6f);
                        }
                    }
                }
        ));

        // ---------------------------------------------------------------- Phase 2: Full Moon
        // 6. Comet Azur: the beam line is marked on the ground, then an explosion front marches down it
        //    (sidestep) while the beam itself keeps burning the line behind the front.
        this.moveset.add(new BossAttackMove(
                "comet_azur", "animation.rennala.comet_azur",
                20, 40, 26, 4.0, 30.0, 12.0f, true, 26,
                (boss, target) -> {
                    RennalaEntity r = (RennalaEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1) {
                        Vec3 look = boss.getLookAngle().multiply(1, 0, 1);
                        Vec3 d = target != null ? target.position().subtract(boss.position()).multiply(1, 0, 1) : look;
                        if (d.lengthSqr() < 1.0E-4) {
                            d = look.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : look;
                        }
                        r.beamDir = d.normalize();
                        r.marked = boss.position();
                        boss.playSound(SoundEvents.BEACON_POWER_SELECT, 2.0f, 0.6f);
                    }
                    if (r.beamDir == null || r.marked == null) {
                        return;
                    }
                    if (t <= 14 && t % 3 == 1) {
                        for (double s = 2.0; s <= 26.0; s += 2.5) {
                            boss.groundTelegraph(r.marked.add(r.beamDir.scale(s)), 1.2, ParticleTypes.SOUL_FIRE_FLAME);
                        }
                    }
                    if (t >= 15 && t <= 39) {
                        double reach = 2.0 + (t - 15);
                        r.azurFront(r.marked.add(r.beamDir.scale(reach)));
                        if (t % 2 == 1) {
                            r.azurBeam(reach, t % 6 == 1);
                        }
                        if (t % 4 == 3) {
                            boss.playSound(SoundEvents.BEACON_AMBIENT, 2.0f, 1.8f);
                        }
                    }
                    if (t == 39 && target != null && boss.getRandom().nextFloat() < 0.25f) {
                        boss.queueFollowUp("full_moon_orb");
                    }
                }
        ));

        // 7. Rennala's Full Moon: a slow, huge, gently homing moon; its blast radius is drawn on the ground under
        //    it the whole way. Detonates on contact or when it expires.
        this.moveset.add(new BossAttackMove(
                "full_moon_orb", "animation.rennala.full_moon",
                24, 12, 26, 3.0, 24.0, 26.0f, true, 20,
                (boss, target) -> {
                    RennalaEntity r = (RennalaEntity) boss;
                    if (boss.getStateTick() == 2 && target != null) {
                        boss.playSound(SoundEvents.BEACON_ACTIVATE, 2.2f, 0.5f);
                        Vec3 from = boss.getEyePosition().add(0, 1.6, 0);
                        r.launchGlint(from, aimAt(target).subtract(from), 0.3, 0.04, 26.0f, 5.0, ParticleTypes.END_ROD, 120, true);
                    }
                }
        ));

        // 8. Glintstone stars: six delayed strikes around the player, each marked by a ring 13 ticks before.
        this.moveset.add(new BossAttackMove(
                "glintstone_stars", "summon_missiles",
                14, 12, 22, 0.0, 30.0, 14.0f, true, 20,
                (boss, target) -> {
                    RennalaEntity r = (RennalaEntity) boss;
                    if (boss.getStateTick() == 2 && target != null) {
                        boss.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 2.0f, 1.5f);
                        for (int i = 0; i < 6; i++) {
                            final int idx = i;
                            boss.schedule(i * 7, () -> {
                                LivingEntity tg = boss.getTarget();
                                if (tg == null || !tg.isAlive()) {
                                    return;
                                }
                                Vec3 at = idx % 2 == 0 ? tg.position()
                                        : tg.position().add((boss.getRandom().nextDouble() - 0.5) * 6.0, 0,
                                        (boss.getRandom().nextDouble() - 0.5) * 6.0);
                                warn(boss, at, 2.6, ParticleTypes.END_ROD, 13);
                                boss.schedule(13, () -> r.starStrike(at));
                            });
                        }
                    }
                }
        ));

        // 9. Spirit summon: up to two spirits (Vex stand-ins), never more than three alive.
        //    At the cap she casts two glint bolts instead.
        this.moveset.add(new BossAttackMove(
                "spirit_summon", "animation.rennala.summon",
                18, 8, 24, 4.0, 28.0, 0.0f, true, 18,
                (boss, target) -> {
                    RennalaEntity r = (RennalaEntity) boss;
                    if (boss.getStateTick() == 3 && target != null && boss.level() instanceof ServerLevel sl) {
                        int free = MAX_SPIRITS - r.countSpirits();
                        if (free <= 0) {
                            for (int i = -1; i <= 1; i += 2) {
                                Vec3 from = boss.getEyePosition().add(rightOf(boss).scale(i * 1.4)).add(0, 0.5, 0);
                                r.launchGlint(from, aimAt(target).subtract(from), 0.6, 0.06, 10.0f, 0.0, ParticleTypes.END_ROD, 70, false);
                            }
                            return;
                        }
                        boss.playSound(SoundEvents.EVOKER_PREPARE_SUMMON, 1.6f, 1.2f);
                        for (int i = 0; i < Math.min(2, free); i++) {
                            Vex spirit = EntityType.VEX.create(sl);
                            if (spirit == null) {
                                continue;
                            }
                            double side = i == 0 ? 2.5 : -2.5;
                            Vec3 at = boss.position().add(rightOf(boss).scale(side)).add(0, 1.0, 0);
                            spirit.moveTo(at.x, at.y, at.z, boss.getYRot(), 0.0f);
                            spirit.finalizeSpawn(sl, sl.getCurrentDifficultyAt(spirit.blockPosition()), MobSpawnType.MOB_SUMMONED, null, null);
                            spirit.setOwner(boss);
                            spirit.setLimitedLife(20 * 30);
                            spirit.setTarget(target);
                            spirit.addTag(SPIRIT_TAG);
                            spirit.setCustomName(Component.literal("Spirit of Raya Lucaria").withStyle(ChatFormatting.AQUA));
                            sl.addFreshEntity(spirit);
                            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y, at.z, 20, 0.4, 0.6, 0.4, 0.03);
                        }
                    }
                }
        ));
    }

    // ------------------------------------------------------------------------------------------------ AI hooks

    @Override
    public void customServerAiStep() {
        super.customServerAiStep();
        if (this.teleportCooldown > 0) {
            this.teleportCooldown--;
        }
        if (!this.isPhaseTwo()) {
            if (this.barrierHits <= 0 && --this.barrierReform <= 0) {
                this.barrierHits = BARRIER_MAX;
                this.playSound(SoundEvents.BEACON_ACTIVATE, 1.8f, 1.5f);
            }
            if (this.barrierHits > 0 && this.tickCount % 6 == 0 && this.level() instanceof ServerLevel sl) {
                for (int i = 0; i < 6; i++) {
                    double a = this.random.nextDouble() * Math.PI * 2;
                    double b = (this.random.nextDouble() - 0.5) * Math.PI;
                    double rad = 1.9;
                    sl.sendParticles(ParticleTypes.ENCHANT,
                            getX() + Math.cos(a) * Math.cos(b) * rad,
                            getY() + 1.3 + Math.sin(b) * rad,
                            getZ() + Math.sin(a) * Math.cos(b) * rad, 1, 0, 0, 0, 0);
                }
            }
        }
    }

    /** Blinks away when the player crowds her; drops the barrier wave in phase 2 and the summon at the spirit cap. */
    @Override
    protected BossAttackMove pickMove(double distSqr) {
        LivingEntity target = this.getTarget();
        if (target != null && this.teleportCooldown <= 0 && distSqr < 4.0 * 4.0) {
            BossAttackMove blink = this.findMove("moonlight_teleport");
            if (blink != null) {
                return blink;
            }
        }
        return this.weightedPick(distSqr, m -> {
            if (this.isPhaseTwo() && m.id().equals("lunar_barrier")) {
                return false;
            }
            return !(m.id().equals("spirit_summon") && this.countSpirits() >= MAX_SPIRITS);
        });
    }

    /** Phase 1 lunar barrier: 30% damage taken until 8 hits break it, which stance-breaks her. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!this.level().isClientSide() && !this.isPhaseTwo() && this.barrierHits > 0
                && this.getBossState() != BossState.PHASE_TRANSITION) {
            float reduced = amount * 0.3f;
            if (source.getEntity() instanceof LivingEntity && this.invulnerableTime <= 10) {
                this.barrierHits--;
                this.playSound(SoundEvents.AMETHYST_BLOCK_HIT, 1.6f, 1.2f);
                if (this.level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 1.3, getZ(), 8, 0.8, 0.8, 0.8, 0.05);
                }
                if (this.barrierHits <= 0) {
                    this.barrierReform = BARRIER_REFORM_TICKS;
                    this.playSound(SoundEvents.GLASS_BREAK, 2.2f, 0.6f);
                    if (this.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 1.3, getZ(), 60, 1.2, 1.2, 1.2, 0.2);
                    }
                    boolean damaged = super.hurt(source, reduced);
                    this.applyPoiseDamage(this.maxPoise * 2.0f); // barrier break = stance break (crit window)
                    return damaged;
                }
            }
            return super.hurt(source, reduced);
        }
        return super.hurt(source, amount);
    }

    @Override
    public void die(DamageSource cause) {
        super.die(cause);
        if (this.level() instanceof ServerLevel sl) {
            for (Vex spirit : sl.getEntitiesOfClass(Vex.class, this.getBoundingBox().inflate(64.0),
                    v -> v.getTags().contains(SPIRIT_TAG))) {
                spirit.discard();
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private BossAttackMove findMove(String id) {
        for (BossAttackMove move : this.moveset) {
            if (move.id().equals(id)) {
                return move;
            }
        }
        return null;
    }

    private BossAttackMove weightedPick(double distSqr, Predicate<BossAttackMove> allowed) {
        List<BossAttackMove> valid = new ArrayList<>();
        int total = 0;
        for (BossAttackMove move : this.moveset) {
            if (move.weight() > 0 && move.canUse(this, distSqr) && allowed.test(move)) {
                valid.add(move);
                total += move.weight();
            }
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

    private int countSpirits() {
        return this.level().getEntitiesOfClass(Vex.class, this.getBoundingBox().inflate(48.0),
                v -> v.isAlive() && v.getTags().contains(SPIRIT_TAG)).size();
    }

    /** A free spot 10-14 blocks from the target with standing room and ground below, or null. */
    private Vec3 findBlinkSpot(LivingEntity target) {
        Vec3 base = target != null ? target.position() : this.position();
        for (int i = 0; i < 10; i++) {
            double a = this.random.nextDouble() * Math.PI * 2;
            double d = 10.0 + this.random.nextDouble() * 4.0;
            Vec3 c = new Vec3(base.x + Math.cos(a) * d, base.y, base.z + Math.sin(a) * d);
            AABB box = this.getBoundingBox().move(c.subtract(this.position()));
            if (this.level().noCollision(this, box) && !this.level().noCollision(this, box.move(0, -1.0, 0))) {
                return c;
            }
        }
        return null;
    }

    private static Vec3 rightOf(EldenBossEntity boss) {
        Vec3 look = boss.getLookAngle().multiply(1, 0, 1);
        if (look.lengthSqr() < 1.0E-4) {
            return new Vec3(1, 0, 0);
        }
        look = look.normalize();
        return new Vec3(-look.z, 0, look.x);
    }

    private static Vec3 aimAt(LivingEntity target) {
        return target.position().add(0, target.getBbHeight() * 0.6, 0);
    }

    /** Repeats a ground warning ring every 3 ticks for {@code ticks} ticks. */
    private static void warn(EldenBossEntity boss, Vec3 at, double radius, ParticleOptions particle, int ticks) {
        for (int k = 0; k < ticks; k += 3) {
            boss.schedule(k, () -> boss.groundTelegraph(at, radius, particle));
        }
    }

    private List<LivingEntity> victims(Vec3 at, double inner, double outer) {
        AABB box = new AABB(at, at).inflate(outer, 3.0, outer);
        return this.level().getEntitiesOfClass(LivingEntity.class, box, e -> {
            if (e == this || !e.isAlive() || e.getTags().contains(SPIRIT_TAG)) {
                return false;
            }
            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) {
                return false;
            }
            double d = Math.sqrt(e.position().subtract(at).horizontalDistanceSqr());
            return d >= inner && d <= outer;
        });
    }

    /** A real, dodgeable glintstone projectile (gently homing when {@code homing > 0}). */
    private void launchGlint(Vec3 from, Vec3 dir, double speed, double homing, float damage, double blastRadius,
                             ParticleOptions trail, int life, boolean moon) {
        if (!(this.level() instanceof ServerLevel level) || dir.lengthSqr() < 1.0E-6) {
            return;
        }
        final RennalaEntity owner = this;
        Vec3 velocity = dir.normalize().scale(speed);
        DragonFireball bolt = new DragonFireball(level, owner, velocity.x, velocity.y, velocity.z) {
            @Override
            public void tick() {
                super.tick();
                if (this.level().isClientSide() || !this.isAlive()) {
                    return;
                }
                if (this.tickCount > life) {
                    owner.glintImpact(this.position(), damage, blastRadius, moon);
                    this.discard();
                    return;
                }
                LivingEntity tg = owner.getTarget();
                if (homing > 0 && tg != null && tg.isAlive()) {
                    Vec3 want = aimAt(tg).subtract(this.position()).normalize();
                    Vec3 cur = this.getDeltaMovement().normalize();
                    this.setDeltaMovement(cur.scale(1.0 - homing).add(want.scale(homing)).normalize().scale(speed));
                }
                this.hurtMarked = true; // keep the client in sync with the server-side flight path
                ServerLevel sl = (ServerLevel) this.level();
                if (moon) {
                    sl.sendParticles(ParticleTypes.END_ROD, getX(), getY(), getZ(), 6, 0.7, 0.7, 0.7, 0.01);
                    sl.sendParticles(ParticleTypes.ENCHANT, getX(), getY(), getZ(), 6, 0.9, 0.9, 0.9, 0.2);
                    if (this.tickCount % 4 == 0) {
                        double groundY = tg != null ? tg.getY() : getY() - 2.0;
                        owner.groundTelegraph(new Vec3(getX(), groundY, getZ()), blastRadius, ParticleTypes.ENCHANT);
                    }
                } else {
                    sl.sendParticles(trail, getX(), getY(), getZ(), 2, 0.05, 0.05, 0.05, 0.0);
                }
            }

            @Override
            protected float getInertia() {
                return 1.0f;
            }

            @Override
            protected boolean canHitEntity(Entity entity) {
                return super.canHitEntity(entity) && entity != owner && !entity.getTags().contains(SPIRIT_TAG);
            }

            @Override
            protected void onHit(HitResult result) {
                if (this.level().isClientSide()) {
                    return;
                }
                if (result instanceof EntityHitResult ehr && ehr.getEntity() instanceof LivingEntity living) {
                    living.hurt(this.damageSources().indirectMagic(this, owner), damage);
                }
                owner.glintImpact(this.position(), damage * 0.6f, blastRadius, moon);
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
        bolt.xPower = 0.0;
        bolt.yPower = 0.0;
        bolt.zPower = 0.0;
        bolt.setPos(from.x, from.y, from.z);
        bolt.setDeltaMovement(velocity);
        level.addFreshEntity(bolt);
    }

    private void glintImpact(Vec3 at, float damage, double radius, boolean moon) {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        if (radius <= 0.0 || damage <= 0.0f) {
            sl.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 10, 0.2, 0.2, 0.2, 0.08);
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE, 1.2f, 1.6f);
            return;
        }
        sl.playSound(null, at.x, at.y, at.z, moon ? SoundEvents.GENERIC_EXPLODE : SoundEvents.AMETHYST_CLUSTER_BREAK,
                SoundSource.HOSTILE, 2.2f, moon ? 0.6f : 1.4f);
        sl.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, moon ? 140 : 30, radius * 0.45, 1.0, radius * 0.45, 0.12);
        if (moon) {
            sl.sendParticles(ParticleTypes.FLASH, at.x, at.y, at.z, 2, 0.0, 0.0, 0.0, 0.0);
        }
        for (LivingEntity e : this.victims(at, 0.0, radius)) {
            e.hurt(this.damageSources().indirectMagic(this, this), damage);
            Vec3 push = e.position().subtract(at).multiply(1, 0, 1);
            if (push.lengthSqr() > 1.0E-4) {
                push = push.normalize();
                e.push(push.x * 0.9, 0.35, push.z * 0.9);
            }
            if (moon) {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 1));
                e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 120, 0));
            }
        }
    }

    /** Crystal burst: hits everything between {@code inner} and {@code outer} blocks from the centre. */
    private void crystalRing(Vec3 centre, double inner, double outer, float damage) {
        if (this.level() instanceof ServerLevel sl) {
            int points = (int) (outer * 6);
            for (int i = 0; i < points; i++) {
                double a = Math.PI * 2 * i / points;
                double rr = inner + (outer - inner) * this.random.nextDouble();
                sl.sendParticles(ParticleTypes.END_ROD, centre.x + Math.cos(a) * rr, centre.y + 0.3, centre.z + Math.sin(a) * rr,
                        2, 0.05, 0.6, 0.05, 0.08);
            }
        }
        for (LivingEntity e : this.victims(centre, inner, outer)) {
            e.hurt(this.damageSources().indirectMagic(this, this), damage);
            Vec3 push = e.position().subtract(centre).multiply(1, 0, 1);
            if (push.lengthSqr() > 1.0E-4) {
                push = push.normalize();
                e.push(push.x * 0.7, 0.5, push.z * 0.7);
            }
        }
    }

    /** One step of the Comet Azur explosion front. */
    private void azurFront(Vec3 at) {
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.8, at.z, 1, 0.0, 0.0, 0.0, 0.0);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y + 0.8, at.z, 14, 0.6, 0.6, 0.6, 0.04);
        }
        for (LivingEntity e : this.victims(at, 0.0, 2.2)) {
            e.hurt(this.damageSources().indirectMagic(this, this), 12.0f);
        }
    }

    /** The sustained beam behind the front (lighter damage, only every few ticks). */
    private void azurBeam(double reach, boolean damage) {
        if (!(this.level() instanceof ServerLevel sl) || this.beamDir == null || this.marked == null) {
            return;
        }
        Vec3 eye = this.marked.add(0, this.getEyeHeight() * 0.8, 0);
        for (double s = 1.5; s <= reach; s += 1.2) {
            Vec3 p = eye.add(this.beamDir.scale(s));
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.x, p.y, p.z, 2, 0.25, 0.25, 0.25, 0.01);
            if (damage) {
                AABB box = new AABB(p.x - 1.0, p.y - 2.0, p.z - 1.0, p.x + 1.0, p.y + 1.0, p.z + 1.0);
                for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box,
                        ent -> ent != this && ent.isAlive() && !ent.getTags().contains(SPIRIT_TAG)
                                && !(ent instanceof Player pl && (pl.isCreative() || pl.isSpectator())))) {
                    e.hurt(this.damageSources().indirectMagic(this, this), 5.0f);
                }
            }
        }
    }

    /** A glintstone star landing on a previously marked spot. */
    private void starStrike(Vec3 at) {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        for (int h = 0; h < 10; h++) {
            sl.sendParticles(ParticleTypes.END_ROD, at.x, at.y + h, at.z, 2, 0.1, 0.2, 0.1, 0.0);
        }
        sl.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 0.3, at.z, 30, 1.2, 0.2, 1.2, 0.1);
        sl.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.HOSTILE, 2.0f, 0.8f);
        for (LivingEntity e : this.victims(at, 0.0, 2.6)) {
            e.hurt(this.damageSources().indirectMagic(this, this), 14.0f);
        }
    }

    @Override
    protected void onPhaseTwoStart() {
        super.onPhaseTwoStart();
        this.barrierHits = 0;
        this.barrierReform = 0;
        this.bossEvent.setColor(BossEvent.BossBarColor.BLUE);
        if (this.level() instanceof ServerLevel serverLevel) {
            Component quote = Component.literal("Ranni: \"Upon my name as Ranni the Witch. Mother's rich slumber shall not be disturbed by thee.\"")
                    .withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC);
            for (ServerPlayer p : serverLevel.getPlayers(pl -> pl.distanceToSqr(this) <= 56.0 * 56.0)) {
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
