package com.eldenringcore.boss;

import com.eldenringcore.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Wave 1 Boss (Limgrave main boss): Margit, the Fell Omen
 * <ul>
 *   <li>Phase 1: delayed cane overhead slam (bait early rolls), golden dagger double slash that chains into the
 *   tail sweep (close) or the cane slam, tail sweep that can chain into a backstep + dagger throw, golden
 *   dagger throw (2-3 real fast daggers), cane thrust gap closer. Healing in front of him gets punished by
 *   the backstep + golden daggers.</li>
 *   <li>Phase 2 (&lt; 60% HP): golden hammer leap (ring on the landing spot), holy sword 3-hit combo that
 *   chains into the hammer, golden glintblades (five daggers hang in the air, then fire one by one).</li>
 * </ul>
 */
public class MargitEntity extends EldenBossEntity {

    /** Landing spot of the hammer leap. */
    private Vec3 marked;

    public MargitEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level,
                Component.literal("Margit, the Fell Omen").withStyle(ChatFormatting.GOLD),
                BossEvent.BossBarColor.YELLOW);
        this.maxPoise = 120.0f;
        this.currentPoise = 120.0f;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 450.0)
                .add(Attributes.MOVEMENT_SPEED, 0.30)
                .add(Attributes.ATTACK_DAMAGE, 14.0)
                .add(Attributes.ARMOR, 10.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.85)
                .add(Attributes.FOLLOW_RANGE, 40.0);
    }

    @Override
    protected float getPhaseTwoThreshold() {
        return 0.6f; // Authentic Elden Ring: Margit pulls out the Golden Hammer at 60% HP
    }

    @Override
    protected net.minecraft.core.particles.ParticleOptions getPhaseTwoAuraParticle() {
        return ParticleTypes.WAX_ON;
    }

    @Override
    protected String getVictoryBannerText() {
        return "GREAT ENEMY FELLED";
    }

    @Override
    protected void initMoveset() {
        // ---------------------------------------------------------------- Phase 1
        // 1. Signature delayed cane overhead slam (24 ticks = 1.2s delay to bait early rolls);
        //    sometimes follows up with the dagger slash.
        this.moveset.add(new BossAttackMove(
                "delayed_cane_slam", "animation.margit.delayed_slam",
                24, 8, 18, 0.0, 4.5, 16.0f, false, 32,
                (boss, target) -> {
                    if (boss.getStateTick() == 2) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_STRONG, 1.6f, 0.6f);
                        boss.performArcHitbox(4.8, 90.0, 16.0f, 0.8, ParticleTypes.CRIT);
                    }
                    if (boss.getStateTick() == 7 && boss.getRandom().nextFloat() < 0.3f) {
                        boss.queueFollowUp("golden_dagger_slash");
                    }
                }
        ));

        // 2. Quick golden dagger double slash; chains into the tail sweep (hugging) or the delayed cane slam.
        this.moveset.add(new BossAttackMove(
                "golden_dagger_slash", "animation.margit.dagger_combo",
                8, 12, 12, 0.0, 3.5, 9.0f, false, 30,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 2 || t == 8) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.4f, 1.3f);
                        boss.performArcHitbox(3.8, 120.0, 9.0f, 0.3, ParticleTypes.WAX_ON);
                    }
                    if (t == 11 && target != null && boss.getRandom().nextFloat() < 0.5f) {
                        boss.queueFollowUp(boss.distanceToSqr(target) < 2.5 * 2.5 ? "tail_sweep" : "delayed_cane_slam");
                    }
                }
        ));

        // 3. Tail sweep (360 close-range punish for players hugging him); can chain into the backstep + daggers.
        this.moveset.add(new BossAttackMove(
                "tail_sweep", "animation.margit.tail_sweep",
                10, 6, 14, 0.0, 3.2, 11.0f, false, 20,
                (boss, target) -> {
                    if (boss.getStateTick() == 2) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.4f, 0.8f);
                        boss.performAoeHitbox(3.6, 11.0f, 0.9, ParticleTypes.SWEEP_ATTACK);
                    }
                    if (boss.getStateTick() == 5 && boss.getRandom().nextFloat() < 0.4f) {
                        boss.queueFollowUp("backstep_daggers");
                    }
                }
        ));

        // 4. Golden dagger throw: three fast glowing daggers (real projectiles, strafe or roll through them).
        this.moveset.add(new BossAttackMove(
                "golden_dagger_throw", "animation.margit.throw_dagger",
                12, 12, 16, 6.0, 24.0, 8.0f, false, 25,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (target != null && (t == 2 || t == 6 || t == 10)) {
                        boss.playSound(SoundEvents.TRIDENT_THROW, 1.4f, 1.5f);
                        Vec3 from = boss.position().add(0, 2.0, 0);
                        Vec3 aim = new Vec3(target.getX(), target.getY(0.5), target.getZ());
                        if (t == 10) {
                            // The last dagger leads the target's movement.
                            aim = aim.add(target.getDeltaMovement().multiply(8, 0, 8));
                        }
                        throwDagger(boss, from, aim, 2.6f, 8.0f, 0.5f);
                    }
                }
        ));

        // 5. Cane thrust: running lunge that closes the gap on a retreating player.
        this.moveset.add(new BossAttackMove(
                "cane_thrust", "thrust_run",
                12, 10, 16, 4.0, 11.0, 13.0f, false, 18,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1 && target != null) {
                        Vec3 dash = target.position().subtract(boss.position()).multiply(1, 0, 1).normalize();
                        boss.setDeltaMovement(dash.x * 1.4, 0.05, dash.z * 1.4);
                        boss.playSound(SoundEvents.TRIDENT_RIPTIDE_2, 1.3f, 1.3f);
                    }
                    if (t == 5) {
                        boss.performArcHitbox(4.8, 60.0, 13.0f, 0.9, ParticleTypes.CRIT);
                    }
                    if (t == 9 && target != null && boss.distanceToSqr(target) < 3.5 * 3.5
                            && boss.getRandom().nextFloat() < 0.4f) {
                        boss.queueFollowUp("golden_dagger_slash");
                    }
                }
        ));

        // 6. Backstep + golden daggers: hops away and throws two daggers. Heal punish (see pickMove) and
        //    tail sweep follow-up only (weight 0).
        this.moveset.add(new BossAttackMove(
                "backstep_daggers", "backstep_block",
                4, 14, 14, 0.0, 22.0, 8.0f, false, 0,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 1 && target != null && boss.distanceToSqr(target) < 8.0 * 8.0) {
                        Vec3 away = boss.position().subtract(target.position()).multiply(1, 0, 1).normalize();
                        boss.setDeltaMovement(away.x * 1.1, 0.4, away.z * 1.1);
                        boss.playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.0f, 1.5f);
                    }
                    if (target != null && (t == 7 || t == 11)) {
                        boss.playSound(SoundEvents.TRIDENT_THROW, 1.4f, 1.6f);
                        Vec3 from = boss.position().add(0, 2.0, 0);
                        Vec3 aim = new Vec3(target.getX(), target.getY(0.5), target.getZ());
                        throwDagger(boss, from, aim, 2.8f, 9.0f, 0.3f);
                    }
                }
        ));

        // ---------------------------------------------------------------- Phase 2
        // 7. Golden hammer leap: jumps at the player; a ring marks the landing spot, then the hammer crashes.
        this.moveset.add(new BossAttackMove(
                "golden_hammer_leap", "animation.margit.hammer_leap",
                16, 18, 24, 0.0, 16.0, 22.0f, true, 32,
                (boss, target) -> {
                    MargitEntity m = (MargitEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1 && target != null) {
                        m.marked = target.position();
                        Vec3 leap = m.marked.subtract(boss.position()).multiply(1, 0, 1);
                        boss.setDeltaMovement(leap.x * 0.11, 0.9, leap.z * 0.11);
                        boss.playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.5f, 0.9f);
                    }
                    if (m.marked != null && t < 13 && t % 2 == 0) {
                        boss.groundTelegraph(m.marked, 5.0, ParticleTypes.WAX_ON);
                    }
                    if (t == 13 && m.marked != null) {
                        boss.teleportTo(m.marked.x, m.marked.y, m.marked.z);
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 1.8f, 0.7f);
                        boss.performAoeHitbox(5.0, 22.0f, 1.2, ParticleTypes.FLAME);
                        if (boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.END_ROD, m.marked.x, m.marked.y + 0.5, m.marked.z, 40, 2.5, 0.4, 2.5, 0.1);
                        }
                        m.marked = null;
                    }
                }
        ));

        // 8. Holy sword 3-hit combo: steps in with each swing; chains into the hammer leap.
        this.moveset.add(new BossAttackMove(
                "holy_sword_combo", "animation.margit.holy_sword_combo",
                12, 20, 20, 0.0, 5.2, 13.0f, true, 30,
                (boss, target) -> {
                    int tick = boss.getStateTick();
                    if (tick == 2 || tick == 9 || tick == 17) {
                        if (target != null) {
                            Vec3 step = target.position().subtract(boss.position()).multiply(1, 0, 1).normalize();
                            boss.setDeltaMovement(step.x * 0.45, 0.0, step.z * 0.45);
                        }
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.6f, tick == 17 ? 0.7f : 1.1f);
                        boss.performArcHitbox(5.2, 135.0, tick == 17 ? 17.0f : 12.0f, tick == 17 ? 0.9 : 0.4, ParticleTypes.END_ROD);
                    }
                    if (tick == 19 && boss.getRandom().nextFloat() < 0.5f) {
                        boss.queueFollowUp("golden_hammer_leap");
                    }
                }
        ));

        // 9. Golden glintblades: five daggers appear in an arc above him (telegraph), then fire one by one.
        this.moveset.add(new BossAttackMove(
                "golden_glintblades", "battle_cry",
                10, 26, 20, 4.0, 26.0, 9.0f, true, 24,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    Vec3 fwd = boss.getLookAngle().multiply(1, 0, 1).normalize();
                    Vec3 right = fwd.cross(new Vec3(0, 1, 0));
                    if (t == 1) {
                        boss.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 2.0f, 1.2f);
                    }
                    for (int i = 0; i < 5; i++) {
                        int fireTick = 12 + i * 3;
                        Vec3 slot = boss.position().add(0, 3.2 + Math.abs(i - 2) * -0.3, 0).add(right.scale((i - 2) * 1.0));
                        if (t < fireTick && t % 2 == 0 && boss.level() instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.END_ROD, slot.x, slot.y, slot.z, 2, 0.05, 0.05, 0.05, 0.0);
                        }
                        if (t == fireTick && target != null) {
                            boss.playSound(SoundEvents.TRIDENT_THROW, 1.3f, 1.7f);
                            Vec3 aim = new Vec3(target.getX(), target.getY(0.5), target.getZ());
                            throwDagger(boss, slot, aim, 2.5f, 9.0f, 1.0f);
                        }
                    }
                }
        ));
    }

    /** A fast, straight golden dagger (real arrow entity, no gravity); removed after 40 ticks. */
    private static void throwDagger(EldenBossEntity boss, Vec3 from, Vec3 aim, float velocity, float damage, float inaccuracy) {
        Arrow dagger = new Arrow(boss.level(), boss);
        dagger.setPos(from.x, from.y, from.z);
        dagger.shoot(aim.x - from.x, aim.y - from.y, aim.z - from.z, velocity, inaccuracy);
        dagger.setBaseDamage(Math.max(0.5, damage / velocity));
        dagger.setNoGravity(true);
        dagger.setCritArrow(true);
        dagger.pickup = AbstractArrow.Pickup.DISALLOWED;
        boss.level().addFreshEntity(dagger);
        boss.schedule(40, () -> {
            if (dagger.isAlive()) {
                dagger.discard();
            }
        });
    }

    /** Punishes healing: a target drinking or eating within dagger range gets the backstep + daggers. */
    @Override
    protected BossAttackMove pickMove(double distSqr) {
        LivingEntity target = this.getTarget();
        if (target != null && target.isUsingItem() && distSqr <= 22.0 * 22.0) {
            UseAnim anim = target.getUseItem().getUseAnimation();
            if (anim == UseAnim.DRINK || anim == UseAnim.EAT) {
                for (BossAttackMove move : this.moveset) {
                    if (move.id().equals("backstep_daggers")) {
                        return move;
                    }
                }
            }
        }
        return super.pickMove(distSqr);
    }

    /** His own daggers never hurt (or stagger) him. */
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
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 2.0, getZ(), 50, 1.5, 1.5, 1.5, 0.08);
            Component quote = Component.literal("Margit: \"Well, thou art of passing skill. Warrior blood must truly run in thy veins, Tarnished.\"")
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC);
            for (ServerPlayer player : serverLevel.getPlayers(p -> p.distanceToSqr(this) <= 48.0 * 48.0)) {
                player.sendSystemMessage(quote);
            }
        }
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        this.spawnAtLocation(ModItems.SOMBER_SMITHING_STONE.get());
        this.spawnAtLocation(ModItems.SMITHING_STONE.get());
    }
}
