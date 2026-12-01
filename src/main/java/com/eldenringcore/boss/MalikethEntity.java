package com.eldenringcore.boss;

import com.eldenringcore.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.BlockParticleOption;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Maliketh, the Black Blade (side boss on the floating island).
 * <ul>
 *   <li>Phase 1 (Beast Clergyman): beast claw (close swipe + a telegraphed line of rock eruptions), beast rocks
 *   (real rock projectiles thrown in arcs), gravity swing (pulls you in, ring, slam), acrobatic slash (leap +
 *   dash, 2 hits), dash slash (fast gap closer and combo link, also his counter when hit), wall leap (springs
 *   away, hovers, ring locks on you, dives).</li>
 *   <li>Phase 2 (Black Blade, below 50% HP): beast moves are dropped; Destined Death slashes leave lingering
 *   death clouds (Wither) and wither the struck; black blade triple combo; Destined Death burst (big ring, then
 *   a second outer ring wave); death blades (real wither-tipped blade projectiles in fans). The acrobatic slash
 *   gains a third hit and every hit carries Destined Death.</li>
 * </ul>
 */
public class MalikethEntity extends EldenBossEntity {

    private static final DustParticleOptions DEATH = new DustParticleOptions(new Vector3f(0.28f, 0.0f, 0.06f), 1.7f);
    private static final DustParticleOptions ROCK = new DustParticleOptions(new Vector3f(0.55f, 0.5f, 0.42f), 1.5f);
    private static final BlockParticleOption RUBBLE = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBBLED_DEEPSLATE.defaultBlockState());
    /** Beast Clergyman moves, dropped once the Black Blade awakens. */
    private static final Set<String> PHASE_ONE_ONLY = Set.of("beast_claw", "beast_rocks", "gravity_swing");
    private static final int BURST_COOLDOWN = 260;

    /** Landing spot of the current dive / burst centre. */
    private Vec3 marked;
    private int lastBurstTick = -100000;

    public MalikethEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level,
                Component.literal("Beast Clergyman").withStyle(ChatFormatting.GRAY, ChatFormatting.BOLD),
                BossEvent.BossBarColor.YELLOW);
        this.maxPoise = 110.0f;
        this.currentPoise = 110.0f;
        this.xpReward = 1800;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 1200.0)
                .add(Attributes.MOVEMENT_SPEED, 0.40)
                .add(Attributes.ATTACK_DAMAGE, 24.0)
                .add(Attributes.ARMOR, 12.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.85)
                .add(Attributes.FOLLOW_RANGE, 56.0);
    }

    @Override
    protected String getVictoryBannerText() {
        return "LEGEND FELLED";
    }

    @Override
    protected void initMoveset() {
        // ---------------------------------------------------------------- Phase 1: Beast Clergyman
        // 1. Beast claw: close claw swipe, then a marked line of rock eruptions rips toward the player.
        this.moveset.add(new BossAttackMove(
                "beast_claw", "animation.maliketh.beast_claw",
                10, 18, 14, 0.0, 12.0, 18.0f, false, 26,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1) {
                        boss.playSound(SoundEvents.RAVAGER_ROAR, 1.5f, 1.2f);
                    }
                    if (t == 2) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.8f, 0.8f);
                        slash(4.8, 120.0, 18.0f, 0.8, ParticleTypes.CAMPFIRE_COSY_SMOKE);
                        Vec3 dir = target != null ? flatDir(boss.position(), target.position())
                                : boss.getLookAngle().multiply(1, 0, 1).normalize();
                        Vec3 origin = boss.position();
                        for (int i = 0; i < 5; i++) {
                            Vec3 at = origin.add(dir.scale(2.5 + i * 2.2));
                            int delay = 10 + i * 2;
                            warn(at, 1.7, ROCK, delay);
                            boss.schedule(delay, () -> rockEruption(at, 1.9, 15.0f));
                        }
                    }
                    if (t == 15 && target != null && boss.getRandom().nextFloat() < 0.35f) {
                        boss.queueFollowUp(boss.distanceToSqr(target) > 6.0 * 6.0 ? "beast_rocks" : "dash_slash");
                    }
                }
        ));

        // 2. Beast rocks: three real rocks hurled in arcs (sidestep them).
        this.moveset.add(new BossAttackMove(
                "beast_rocks", "ripple_fang_1",
                12, 16, 14, 5.0, 22.0, 12.0f, false, 20,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (target != null && (t == 3 || t == 8 || t == 13)) {
                        boss.playSound(SoundEvents.SNOWBALL_THROW, 1.6f, 0.4f);
                        throwRock(target, t == 8 ? 0.0 : (t == 3 ? -8.0 : 8.0));
                    }
                }
        ));

        // 3. Gravity swing: drags the player in, a ring warns, then the greatsword slams.
        this.moveset.add(new BossAttackMove(
                "gravity_swing", "blades_reach_1",
                12, 16, 18, 0.0, 9.0, 22.0f, false, 18,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1) {
                        boss.playSound(SoundEvents.EVOKER_PREPARE_ATTACK, 1.6f, 0.6f);
                    }
                    if (t < 12 && t % 2 == 0) {
                        boss.groundTelegraph(boss.position(), 5.0, ParticleTypes.REVERSE_PORTAL);
                    }
                    if (t >= 1 && t <= 10) {
                        gravityPull(10.0, 0.07);
                    }
                    if (t == 12) {
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 1.7f, 0.7f);
                        boss.performAoeHitbox(5.0, 22.0f, 1.3, ParticleTypes.REVERSE_PORTAL);
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(RUBBLE, boss.getX(), boss.getY() + 0.3, boss.getZ(), 50, 2.5, 0.2, 2.5, 0.2);
                        }
                    }
                }
        ));

        // ---------------------------------------------------------------- Both phases
        // 4. Acrobatic slash: leap slash, dash, second slash (Black Blade adds a third with death clouds).
        this.moveset.add(new BossAttackMove(
                "acrobatic_slash", "animation.maliketh.acrobatic_slash",
                12, 28, 16, 3.0, 16.0, 20.0f, false, 22,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1 && target != null) {
                        Vec3 leap = flatDir(boss.position(), target.position());
                        boss.setDeltaMovement(leap.x * 1.4, 0.7, leap.z * 1.4);
                        boss.playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.5f, 1.4f);
                    }
                    if (t == 9) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.0f, 0.6f);
                        slash(6.0, 150.0, 20.0f, 0.9, ParticleTypes.SMOKE);
                    }
                    if (t == 13) {
                        dashAt(boss, target, 1.6);
                    }
                    if (t == 17) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.0f, 0.8f);
                        slash(5.5, 140.0, 18.0f, 0.7, ParticleTypes.SMOKE);
                    }
                    if (boss.isPhaseTwo()) {
                        if (t == 21) {
                            dashAt(boss, target, 1.2);
                        }
                        if (t == 25) {
                            boss.playSound(SoundEvents.WITHER_HURT, 1.8f, 0.6f);
                            slash(6.0, 170.0, 22.0f, 1.0, DEATH);
                            cloudsInFront(boss.getLookAngle(), new double[]{-40.0, 0.0, 40.0}, 3.2);
                        }
                    }
                    if (t == 26 && boss.getRandom().nextFloat() < 0.35f) {
                        boss.queueFollowUp(boss.isPhaseTwo() ? "destined_death_slash" : "dash_slash");
                    }
                }
        ));

        // 5. Dash slash: blink-fast lunge cut; links combos and is his counter when struck.
        this.moveset.add(new BossAttackMove(
                "dash_slash", "reaping_slash_1",
                8, 8, 12, 0.0, 12.0, 16.0f, false, 14,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1) {
                        dashAt(boss, target, 1.8);
                        boss.playSound(SoundEvents.TRIDENT_RIPTIDE_1, 1.6f, 1.3f);
                    }
                    if (t == 4) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.8f, 1.1f);
                        slash(5.0, 120.0, 16.0f, 0.6, boss.isPhaseTwo() ? DEATH : ParticleTypes.SWEEP_ATTACK);
                    }
                    if (t == 6 && boss.getRandom().nextFloat() < 0.3f) {
                        boss.queueFollowUp(boss.isPhaseTwo() ? "black_blade_triple" : "beast_claw");
                    }
                }
        ));

        // 6. Wall leap: springs away (onto the wall / ledge), hovers, a ring locks on the player, he dives.
        this.moveset.add(new BossAttackMove(
                "wall_leap", "darkness_rise_1",
                10, 32, 18, 0.0, 14.0, 22.0f, false, 16,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1) {
                        Vec3 away = target != null ? flatDir(target.position(), boss.position())
                                : boss.getLookAngle().multiply(-1, 0, -1).normalize();
                        boss.setDeltaMovement(away.x * 1.1, 1.05, away.z * 1.1);
                        boss.playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.8f, 1.2f);
                    }
                    if (t == 10 && target != null) {
                        this.marked = target.position();
                    }
                    if (t >= 10 && t < 22) {
                        boss.setDeltaMovement(0, 0.07, 0);   // clings / hangs in the air
                    }
                    if (this.marked != null && t >= 10 && t < 26 && t % 2 == 0) {
                        boss.groundTelegraph(this.marked, 3.8, boss.isPhaseTwo() ? DEATH : ROCK);
                    }
                    if (t == 22 && this.marked != null) {
                        Vec3 d = this.marked.subtract(boss.position());
                        boss.setDeltaMovement(d.x * 0.3, -1.2, d.z * 0.3);
                        boss.playSound(SoundEvents.PHANTOM_SWOOP, 2.0f, 0.8f);
                    }
                    if (t == 26 && this.marked != null) {
                        Vec3 at = this.marked;
                        boss.teleportTo(at.x, at.y, at.z);
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 1.6f, 0.9f);
                        boss.performAoeHitbox(3.8, 22.0f, 1.0, boss.isPhaseTwo() ? DEATH : ParticleTypes.CAMPFIRE_COSY_SMOKE);
                        applyDestinedDeath(boss, 3.8);
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(RUBBLE, at.x, at.y + 0.3, at.z, 40, 1.8, 0.2, 1.8, 0.2);
                        }
                        if (boss.isPhaseTwo()) {
                            for (int i = 0; i < 4; i++) {
                                double a = Math.PI * 0.5 * i;
                                deathCloud(at.add(Math.cos(a) * 3.0, 0, Math.sin(a) * 3.0), 1.6f, 80);
                            }
                        }
                    }
                }
        ));

        // ---------------------------------------------------------------- Phase 2: Black Blade
        // 7. Destined Death slash: two wide cuts that leave lingering death clouds in their arc.
        this.moveset.add(new BossAttackMove(
                "destined_death_slash", "animation.maliketh.destined_death",
                14, 22, 18, 0.0, 9.0, 20.0f, true, 24,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 3) {
                        boss.playSound(SoundEvents.WITHER_HURT, 2.0f, 0.5f);
                        slash(7.0, 160.0, 20.0f, 0.8, DEATH);
                        cloudsInFront(boss.getLookAngle(), new double[]{-45.0, 0.0, 45.0}, 3.5);
                    }
                    if (t == 11) {
                        boss.playSound(SoundEvents.WITHER_HURT, 2.0f, 0.65f);
                        slash(6.5, 160.0, 18.0f, 0.8, DEATH);
                        cloudsInFront(boss.getLookAngle(), new double[]{-25.0, 25.0}, 5.0);
                    }
                    if (t == 18 && boss.getRandom().nextFloat() < 0.4f) {
                        boss.queueFollowUp(this.tickCount - this.lastBurstTick >= BURST_COOLDOWN
                                ? "destined_burst" : "black_blade_triple");
                    }
                }
        ));

        // 8. Black blade triple: three dashing slashes, the last a full sweep that sows death clouds.
        this.moveset.add(new BossAttackMove(
                "black_blade_triple", "trinity_2",
                12, 34, 22, 0.0, 14.0, 24.0f, true, 20,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1 || t == 12 || t == 23) {
                        dashAt(boss, target, t == 23 ? 1.3 : 1.5);
                    }
                    if (t == 4 || t == 15) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.0f, t == 4 ? 0.7f : 0.9f);
                        slash(5.5, 140.0, 17.0f, 0.6, DEATH);
                    }
                    if (t == 27) {
                        boss.playSound(SoundEvents.WITHER_HURT, 2.0f, 0.5f);
                        slash(7.0, 180.0, 24.0f, 1.1, DEATH);
                        Vec3 fwd = boss.getLookAngle().multiply(1, 0, 1).normalize();
                        for (int i = 1; i <= 3; i++) {
                            deathCloud(boss.position().add(fwd.scale(i * 2.0)), 1.5f, 70);
                        }
                    }
                }
        ));

        // 9. Destined Death burst: leaps, a big ring warns, death bursts out; then an outer ring wave.
        this.moveset.add(new BossAttackMove(
                "destined_burst", "engulf_2",
                16, 34, 28, 0.0, 10.0, 26.0f, true, 14,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1) {
                        this.lastBurstTick = this.tickCount;
                        this.marked = boss.position();
                        boss.setDeltaMovement(0, 0.8, 0);
                        boss.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 2.0f, 0.7f);
                    }
                    if (this.marked == null) {
                        return;
                    }
                    if (t < 18 && t % 2 == 0) {
                        boss.groundTelegraph(this.marked, 9.0, DEATH);
                        boss.groundTelegraph(this.marked, 4.5, ParticleTypes.SMOKE);
                    }
                    if (t == 18) {
                        boss.teleportTo(this.marked.x, this.marked.y, this.marked.z);
                        deathBurst(this.marked, 0.0, 9.0, 26.0f);
                        for (int i = 0; i < 6; i++) {
                            double a = Math.PI * 2 * i / 6;
                            deathCloud(this.marked.add(Math.cos(a) * 5.5, 0, Math.sin(a) * 5.5), 1.8f, 90);
                        }
                    }
                    if (t >= 18 && t < 30 && t % 2 == 0) {
                        boss.groundTelegraph(this.marked, 13.0, DEATH);   // second wave: step back inside
                    }
                    if (t == 30) {
                        deathBurst(this.marked, 8.5, 13.5, 18.0f);
                    }
                }
        ));

        // 10. Death blades: two fans of real wither-tipped blade projectiles.
        this.moveset.add(new BossAttackMove(
                "death_blades", "blades_reach_2",
                12, 16, 16, 6.0, 24.0, 9.0f, true, 16,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (target != null && (t == 3 || t == 10)) {
                        boss.playSound(SoundEvents.WITHER_SHOOT, 1.6f, 1.2f);
                        double base = t == 3 ? 0.0 : 6.0;
                        for (int i = -1; i <= 1; i++) {
                            shootDeathBlade(target, base + i * 12.0);
                        }
                    }
                }
        ));
    }

    // ------------------------------------------------------------------ move selection

    /** Drops beast moves in phase 2, keeps the burst on cooldown and punishes healing with a dash. */
    @Override
    protected BossAttackMove pickMove(double distSqr) {
        LivingEntity target = this.getTarget();
        if (target != null && target.isUsingItem() && distSqr >= 3.0 * 3.0 && distSqr <= 14.0 * 14.0) {
            BossAttackMove move = findMove(this.isPhaseTwo() ? "black_blade_triple" : "dash_slash");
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
            if (this.isPhaseTwo() && PHASE_ONE_ONLY.contains(move.id())) {
                continue;
            }
            if (move.id().equals("destined_burst") && this.tickCount - this.lastBurstTick < BURST_COOLDOWN) {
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

    /** Aggressive: some hits taken while he is closing in make him hop back and dash straight in. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean wasOpen = this.getBossState() == BossState.APPROACH;
        boolean result = super.hurt(source, amount);
        if (result && wasOpen && !this.level().isClientSide() && this.isAlive()
                && this.getBossState() == BossState.APPROACH
                && source.getDirectEntity() instanceof Player attacker
                && this.random.nextFloat() < (this.isPhaseTwo() ? 0.22f : 0.14f)) {
            Vec3 away = flatDir(attacker.position(), this.position());
            this.setDeltaMovement(away.x * 1.0, 0.45, away.z * 1.0);
            this.playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.4f, 1.6f);
            this.forceMove("dash_slash");
        }
        return result;
    }

    /** His own death clouds never wither him. */
    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        return effect.getEffect() != MobEffects.WITHER && super.canBeAffected(effect);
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

    private static void dashAt(EldenBossEntity boss, LivingEntity target, double speed) {
        Vec3 dir = target != null ? flatDir(boss.position(), target.position())
                : boss.getLookAngle().multiply(1, 0, 1).normalize();
        boss.setDeltaMovement(dir.x * speed, 0.1, dir.z * speed);
    }

    /** Cone hit; in phase 2 everything in the cone also suffers Destined Death (Wither). */
    private void slash(double reach, double arc, float damage, double knockback, ParticleOptions particle) {
        this.performArcHitbox(reach, arc, damage, knockback, particle);
        if (!this.isPhaseTwo()) {
            return;
        }
        Vec3 forward = this.getLookAngle().multiply(1, 0, 1).normalize();
        double minDot = Math.cos(Math.toRadians(arc * 0.5));
        AABB box = this.getBoundingBox().inflate(reach, 1.5, reach);
        for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, box, this::isVictim)) {
            Vec3 to = e.position().subtract(this.position()).multiply(1, 0, 1);
            double dist = to.length();
            if (dist <= reach && dist > 0.001 && forward.dot(to.normalize()) >= minDot) {
                e.addEffect(new MobEffectInstance(MobEffects.WITHER, 100, 1), this);
            }
        }
    }

    private static void applyDestinedDeath(EldenBossEntity boss, double radius) {
        if (!boss.isPhaseTwo()) return;
        AABB box = boss.getBoundingBox().inflate(radius, 3.0, radius);
        for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, box, ent -> ent != boss && ent.isAlive())) {
            e.addEffect(new MobEffectInstance(MobEffects.WITHER, 120, 2));
        }
    }

    /** Warning ring for {@code ticks} ticks (redrawn every 2 ticks). */
    private void warn(Vec3 at, double radius, ParticleOptions particle, int ticks) {
        for (int k = 0; k < ticks; k += 2) {
            this.schedule(k, () -> this.groundTelegraph(at, radius, particle));
        }
    }

    /** A lingering Destined Death cloud (Wither) that the player must stay out of. */
    private void deathCloud(Vec3 at, float radius, int duration) {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        AreaEffectCloud cloud = new AreaEffectCloud(sl, at.x, at.y, at.z);
        cloud.setOwner(this);
        cloud.setRadius(radius);
        cloud.setDuration(duration);
        cloud.setWaitTime(6);
        cloud.setRadiusPerTick(-radius / (duration * 2.0f));
        cloud.setParticle(DEATH);
        cloud.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 1));
        sl.addFreshEntity(cloud);
    }

    /** Clouds placed along the slash arc in front of him. */
    private void cloudsInFront(Vec3 look, double[] yawOffsets, double distance) {
        Vec3 fwd = look.multiply(1, 0, 1).normalize();
        for (double yaw : yawOffsets) {
            deathCloud(this.position().add(rotateY(fwd, yaw).scale(distance)), 1.6f, 80);
        }
    }

    /** Ring band burst between {@code inner} and {@code outer} blocks from {@code centre}. */
    private void deathBurst(Vec3 centre, double inner, double outer, float damage) {
        if (!(this.level() instanceof ServerLevel sl) || !this.isAlive()) {
            return;
        }
        sl.playSound(null, centre.x, centre.y, centre.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 2.0f, 0.6f);
        int points = (int) (outer * 6);
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            double r = (inner + outer) * 0.5;
            sl.sendParticles(DEATH, centre.x + Math.cos(a) * r, centre.y + 0.6, centre.z + Math.sin(a) * r,
                    3, (outer - inner) * 0.2, 0.4, (outer - inner) * 0.2, 0.02);
        }
        sl.sendParticles(ParticleTypes.SONIC_BOOM, centre.x, centre.y + 1.0, centre.z, 1, 0, 0, 0, 0);
        AABB box = new AABB(centre, centre).inflate(outer, 3.0, outer);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, this::isVictim)) {
            Vec3 to = e.position().subtract(centre).multiply(1, 0, 1);
            double dist = to.length();
            if (dist < inner || dist > outer) {
                continue;
            }
            if (e.hurt(this.damageSources().mobAttack(this), damage)) {
                Vec3 push = dist > 0.001 ? to.normalize() : Vec3.ZERO;
                e.push(push.x * 1.1, 0.5, push.z * 1.1);
                e.hurtMarked = true;
            }
            e.addEffect(new MobEffectInstance(MobEffects.WITHER, 120, 2), this);
        }
    }

    /** A rock spike bursting from the ground (beast claw line). */
    private void rockEruption(Vec3 at, double radius, float damage) {
        if (!(this.level() instanceof ServerLevel sl) || !this.isAlive()) {
            return;
        }
        sl.playSound(null, at.x, at.y, at.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.0f, 0.6f);
        sl.sendParticles(RUBBLE, at.x, at.y + 0.5, at.z, 30, radius * 0.4, 0.6, radius * 0.4, 0.15);
        sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 0.3, at.z, 4, radius * 0.3, 0.2, radius * 0.3, 0.01);
        AABB box = new AABB(at, at).inflate(radius, 2.0, radius);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, this::isVictim)) {
            if (e.position().subtract(at).multiply(1, 0, 1).lengthSqr() > radius * radius) {
                continue;
            }
            if (e.hurt(this.damageSources().mobAttack(this), damage)) {
                e.push(0, 0.65, 0);
                e.hurtMarked = true;
            }
        }
    }

    /** Pulls nearby players toward him (gravity magic). */
    private void gravityPull(double radius, double strength) {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        AABB box = this.getBoundingBox().inflate(radius, 3.0, radius);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, this::isVictim)) {
            Vec3 to = this.position().subtract(e.position()).multiply(1, 0, 1);
            double dist = to.length();
            if (dist > radius || dist < 2.0) {
                continue;
            }
            Vec3 pull = to.normalize().scale(strength);
            e.setDeltaMovement(e.getDeltaMovement().add(pull.x, 0, pull.z));
            e.hurtMarked = true;
            sl.sendParticles(ParticleTypes.REVERSE_PORTAL, e.getX(), e.getY() + 1.0, e.getZ(), 2, 0.3, 0.4, 0.3, 0.02);
        }
    }

    /** A real rock thrown in an arc (snowball physics, renders as a deepslate chunk). */
    private void throwRock(LivingEntity target, double yawOffsetDeg) {
        Snowball rock = new Snowball(this.level(), this) {
            @Override
            public void tick() {
                super.tick();
                if (!this.level().isClientSide && this.level() instanceof ServerLevel sl) {
                    if (this.tickCount % 2 == 0) {
                        sl.sendParticles(ROCK, this.getX(), this.getY(), this.getZ(), 1, 0.05, 0.05, 0.05, 0);
                    }
                    if (this.tickCount > 100) {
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
                if (victim == owner || (victim instanceof Player p && (p.isCreative() || p.isSpectator()))) {
                    return;
                }
                if (victim.hurt(this.damageSources().thrown(this, owner), 12.0f)) {
                    Vec3 v = this.getDeltaMovement().multiply(1, 0, 1);
                    Vec3 push = v.lengthSqr() > 1.0E-4 ? v.normalize() : Vec3.ZERO;
                    victim.push(push.x * 0.6, 0.3, push.z * 0.6);
                    victim.hurtMarked = true;
                }
            }

            @Override
            protected void onHitBlock(BlockHitResult hit) {
                super.onHitBlock(hit);
                if (this.level() instanceof ServerLevel sl) {
                    sl.sendParticles(RUBBLE, this.getX(), this.getY(), this.getZ(), 14, 0.3, 0.3, 0.3, 0.1);
                }
            }
        };
        rock.setItem(new ItemStack(Items.COBBLED_DEEPSLATE));
        Vec3 flat = flatDir(this.position(), target.position());
        double out = this.getBbWidth() * 0.5 + 0.6;
        rock.setPos(this.getX() + flat.x * out, this.getEyeY() - 0.1, this.getZ() + flat.z * out);
        Vec3 to = new Vec3(target.getX() - rock.getX(), 0, target.getZ() - rock.getZ());
        Vec3 aim = rotateY(to, yawOffsetDeg);
        double dist = aim.length();
        double dy = target.getY(0.33) - rock.getY();
        rock.shoot(aim.x, dy + dist * 0.18, aim.z, 1.15f, 2.0f);
        this.level().addFreshEntity(rock);
    }

    /** A real black blade projectile: wither-tipped arrow with a dark trail, gone on impact. */
    private void shootDeathBlade(LivingEntity target, double yawOffsetDeg) {
        Arrow blade = new Arrow(this.level(), this) {
            @Override
            public void tick() {
                super.tick();
                if (!this.level().isClientSide && this.level() instanceof ServerLevel sl) {
                    sl.sendParticles(DEATH, this.getX(), this.getY(), this.getZ(), 2, 0.05, 0.05, 0.05, 0);
                    if (this.inGround || this.tickCount > 100) {
                        this.discard();
                    }
                }
            }

            @Override
            protected void onHitBlock(BlockHitResult hit) {
                super.onHitBlock(hit);
                if (this.level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.SMOKE, this.getX(), this.getY(), this.getZ(), 8, 0.2, 0.2, 0.2, 0.02);
                }
                this.discard();
            }
        };
        blade.setBaseDamage(5.0);
        blade.pickup = AbstractArrow.Pickup.DISALLOWED;
        blade.addEffect(new MobEffectInstance(MobEffects.WITHER, 80, 1));
        Vec3 flat = flatDir(this.position(), target.position());
        double out = this.getBbWidth() * 0.5 + 0.6;
        blade.setPos(this.getX() + flat.x * out, this.getEyeY() - 0.1, this.getZ() + flat.z * out);
        Vec3 to = new Vec3(target.getX() - blade.getX(), 0, target.getZ() - blade.getZ());
        Vec3 aim = rotateY(to, yawOffsetDeg);
        double dist = aim.length();
        double dy = target.getY(0.5) - blade.getY();
        blade.shoot(aim.x, dy + dist * 0.06, aim.z, 1.8f, 1.0f);
        this.level().addFreshEntity(blade);
    }

    @Override
    protected net.minecraft.core.particles.ParticleOptions getPhaseTwoAuraParticle() {
        return ParticleTypes.CRIMSON_SPORE;
    }

    @Override
    protected void onPhaseTwoStart() {
        super.onPhaseTwoStart();
        this.bossEvent.setName(Component.literal("Maliketh, the Black Blade").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD));
        if (this.level() instanceof ServerLevel sl) {
            Component quote = Component.literal("Maliketh: \"O, Death. Become my blade once more.\"")
                    .withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD);
            for (ServerPlayer p : sl.getPlayers(pl -> pl.distanceToSqr(this) <= 56.0 * 56.0)) {
                p.sendSystemMessage(quote);
            }
            sl.sendParticles(DEATH, getX(), getY() + 1.5, getZ(), 80, 3.0, 1.5, 3.0, 0.08);
        }
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        for (int i = 0; i < 3; i++) this.spawnAtLocation(ModItems.SOMBER_SMITHING_STONE.get());
    }
}
