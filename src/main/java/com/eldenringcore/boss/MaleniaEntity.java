package com.eldenringcore.boss;

import com.eldenringcore.combat.StatusBuildupManager;
import com.eldenringcore.combat.StatusEffectType;
import com.eldenringcore.registry.ModItems;
import net.minecraft.ChatFormatting;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Malenia, Blade of Miquella / Goddess of Rot.
 * <ul>
 *   <li>Phase 1 (Blade of Miquella): triple slash that chains into a thrust flurry or the lunge, lunge thrust
 *   (also punishes healing), Waterfowl Dance (three dashing flurries), piercing flurry, rot kick that chains
 *   into the lunge, aerial plunge with a ground ring on the landing spot, and deflect + counter on some
 *   melee hits while she is not attacking. Every hit heals her (lifesteal).</li>
 *   <li>Phase 2 (Goddess of Rot, second health bar): Scarlet Aeonia with a warning ring, then two more
 *   blooms near the player, each leaving a lingering rot cloud; rot bombs (real lingering poison flasks
 *   thrown in arcs, outrun them); rotting Waterfowl Dance stacking Scarlet Rot.</li>
 * </ul>
 */
public class MaleniaEntity extends EldenBossEntity {

    /** Last marked landing spot (plunge / aeonia) and queued bloom spots. */
    private Vec3 marked;
    private final List<Vec3> pendingBlooms = new ArrayList<>();

    public MaleniaEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level,
                Component.literal("Malenia, Blade of Miquella").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                BossEvent.BossBarColor.RED);
        this.maxPoise = 80.0f; // Authentic: lower poise like Elden Ring, but lethal speed & lifesteal
        this.currentPoise = 80.0f;
        this.xpReward = 2000;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 1400.0)
                .add(Attributes.MOVEMENT_SPEED, 0.38)
                .add(Attributes.ATTACK_DAMAGE, 22.0)
                .add(Attributes.ARMOR, 12.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8)
                .add(Attributes.FOLLOW_RANGE, 52.0);
    }

    @Override
    protected boolean usesSecondHealthBar() {
        return true; // Authentic Elden Ring: Phase 1 dies -> transforms into Goddess of Rot!
    }

    @Override
    protected float getPhaseTwoStartHpRatio() {
        return 0.8f; // Authentic Elden Ring: Goddess of Rot begins Phase 2 at 80% HP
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
        // ---------------------------------------------------------------- Phase 1: Blade of Miquella
        // 1. Rapid triple slash; 40% chains into a thrust flurry (close) or the lunge (target backing off).
        this.moveset.add(new BossAttackMove(
                "rapid_triple_slash", "animation.malenia.triple_slash",
                10, 14, 12, 0.0, 4.8, 14.0f, false, 35,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t == 2 || t == 7 || t == 12) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.7f, 1.4f);
                        boss.performArcHitbox(5.0, 130.0, 14.0f, 0.35, ParticleTypes.SWEEP_ATTACK);
                        applyLifestealAndRot(boss, 5.0, 22.0f);
                    }
                    if (t == 13 && target != null && boss.getRandom().nextFloat() < 0.4f) {
                        boss.queueFollowUp(boss.distanceToSqr(target) > 16.0 ? "lunge_thrust" : "piercing_flurry");
                    }
                }
        ));

        // 2. High-speed lunge thrust (gap closer; also the heal punish, see pickMove).
        this.moveset.add(new BossAttackMove(
                "lunge_thrust", "animation.malenia.lunge_thrust",
                14, 8, 16, 3.5, 16.0, 24.0f, false, 30,
                (boss, target) -> {
                    if (boss.getStateTick() == 1 && target != null) {
                        Vec3 dash = target.position().subtract(boss.position()).multiply(1, 0, 1).normalize();
                        boss.setDeltaMovement(dash.x * 1.9, 0.08, dash.z * 1.9);
                        boss.playSound(SoundEvents.TRIDENT_RIPTIDE_3, 1.6f, 1.5f);
                    }
                    if (boss.getStateTick() == 5) {
                        boss.performArcHitbox(5.2, 70.0, 24.0f, 1.0, ParticleTypes.CRIT);
                        applyLifestealAndRot(boss, 5.2, 35.0f);
                    }
                }
        ));

        // 3. WATERFOWL DANCE: leaps, then three dashing slash flurries.
        this.moveset.add(new BossAttackMove(
                "waterfowl_dance", "animation.malenia.waterfowl_dance",
                24, 30, 26, 0.0, 16.0, 12.0f, false, 22,
                (boss, target) -> waterfowl(boss, target, false)
        ));

        // 4. Piercing flurry: five fast narrow thrusts.
        this.moveset.add(new BossAttackMove(
                "piercing_flurry", "decimate_1",
                8, 18, 14, 0.0, 4.2, 8.0f, false, 25,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (t % 3 == 1 && t <= 13) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.3f, 1.8f);
                        boss.performArcHitbox(4.6, 40.0, 8.0f, 0.1, ParticleTypes.CRIT);
                        applyLifestealAndRot(boss, 4.6, 10.0f);
                    }
                }
        ));

        // 5. Rot kick: shoves the player away, usually followed by the lunge.
        this.moveset.add(new BossAttackMove(
                "rot_kick", "dawnbreaker_1",
                6, 6, 10, 0.0, 3.0, 9.0f, false, 18,
                (boss, target) -> {
                    if (boss.getStateTick() == 2) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.5f, 0.9f);
                        boss.performArcHitbox(3.4, 90.0, 9.0f, 1.6, ParticleTypes.SWEEP_ATTACK);
                    }
                    if (boss.getStateTick() == 5 && boss.getRandom().nextFloat() < 0.7f) {
                        boss.queueFollowUp("lunge_thrust");
                    }
                }
        ));

        // 6. Aerial plunge: leaps towards the target; a ring marks the landing spot before the slam.
        this.moveset.add(new BossAttackMove(
                "aerial_plunge", "flames_reach_1",
                16, 20, 20, 5.0, 14.0, 20.0f, false, 18,
                (boss, target) -> {
                    MaleniaEntity m = (MaleniaEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1 && target != null) {
                        m.marked = target.position();
                        Vec3 leap = m.marked.subtract(boss.position()).multiply(1, 0, 1);
                        boss.setDeltaMovement(leap.x * 0.11, 1.0, leap.z * 0.11);
                        boss.playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.6f, 1.5f);
                    }
                    if (m.marked != null && t < 16 && t % 2 == 0) {
                        boss.groundTelegraph(m.marked, 3.5, ParticleTypes.CRIT);
                    }
                    if (t == 16 && m.marked != null) {
                        boss.teleportTo(m.marked.x, m.marked.y, m.marked.z);
                        boss.playSound(SoundEvents.GENERIC_EXPLODE, 1.4f, 1.3f);
                        boss.performAoeHitbox(3.8, 20.0f, 1.0, ParticleTypes.SWEEP_ATTACK);
                        applyLifestealAndRot(boss, 3.8, 20.0f);
                    }
                }
        ));

        // 7. Deflect counter: only started by hurt() when she parries a melee hit (weight 0).
        this.moveset.add(new BossAttackMove(
                "deflect_counter", "flames_edge_1",
                3, 6, 10, 0.0, 5.0, 16.0f, false, 0,
                (boss, target) -> {
                    if (boss.getStateTick() == 1) {
                        boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.8f, 1.7f);
                        boss.performArcHitbox(4.6, 140.0, 16.0f, 0.6, ParticleTypes.SWEEP_ATTACK);
                        applyLifestealAndRot(boss, 4.6, 20.0f);
                    }
                }
        ));

        // ---------------------------------------------------------------- Phase 2: Goddess of Rot
        // 8. SCARLET AEONIA: ring at the landing spot, the bloom, then two more blooms near the player.
        this.moveset.add(new BossAttackMove(
                "scarlet_aeonia", "animation.malenia.scarlet_aeonia",
                22, 18, 28, 3.0, 18.0, 30.0f, true, 34,
                (boss, target) -> {
                    MaleniaEntity m = (MaleniaEntity) boss;
                    int t = boss.getStateTick();
                    if (t == 1 && target != null) {
                        m.marked = target.position();
                        Vec3 leap = target.position().subtract(boss.position()).normalize();
                        boss.setDeltaMovement(leap.x * 1.2, 1.1, leap.z * 1.2);
                    }
                    if (m.marked != null && t < 14 && t % 2 == 0) {
                        boss.groundTelegraph(m.marked, 9.5, ParticleTypes.CRIMSON_SPORE);
                    }
                    if (t == 14) {
                        m.bloom(boss.position(), 9.5, 30.0f, 100.0f);
                        for (int wave = 1; wave <= 2; wave++) {
                            int delay = wave * 30;
                            boss.schedule(delay - 15, () -> {
                                LivingEntity tg = boss.getTarget();
                                if (tg != null && boss.isAlive()) {
                                    Vec3 at = tg.position().add((boss.getRandom().nextDouble() - 0.5) * 6, 0,
                                            (boss.getRandom().nextDouble() - 0.5) * 6);
                                    m.pendingBlooms.add(at);
                                    for (int k = 0; k < 15; k += 3) {
                                        boss.schedule(k, () -> boss.groundTelegraph(at, 6.0, ParticleTypes.CRIMSON_SPORE));
                                    }
                                }
                            });
                            boss.schedule(delay, () -> {
                                if (!m.pendingBlooms.isEmpty() && boss.isAlive()) {
                                    m.bloom(m.pendingBlooms.remove(0), 6.0, 18.0f, 60.0f);
                                }
                            });
                        }
                    }
                }
        ));

        // 9. Rot bombs: three lingering poison flasks thrown in real arcs around the target.
        this.moveset.add(new BossAttackMove(
                "rot_bombs", "air_combustion_2",
                14, 12, 18, 5.0, 20.0, 0.0f, true, 24,
                (boss, target) -> {
                    int t = boss.getStateTick();
                    if (target != null && (t == 2 || t == 6 || t == 10)) {
                        boss.playSound(SoundEvents.WITCH_THROW, 1.4f, 0.7f);
                        ItemStack flask = PotionUtils.setPotion(new ItemStack(Items.LINGERING_POTION), Potions.STRONG_POISON);
                        ThrownPotion bomb = new ThrownPotion(boss.level(), boss);
                        bomb.setItem(flask);
                        Vec3 aim = target.position().add((boss.getRandom().nextDouble() - 0.5) * 5, 0,
                                (boss.getRandom().nextDouble() - 0.5) * 5);
                        double dx = aim.x - boss.getX();
                        double dz = aim.z - boss.getZ();
                        double dist = Math.sqrt(dx * dx + dz * dz);
                        bomb.setPos(boss.getX(), boss.getEyeY(), boss.getZ());
                        bomb.shoot(dx, aim.y - boss.getEyeY() + dist * 0.3, dz, 0.85f, 4.0f);
                        boss.level().addFreshEntity(bomb);
                    }
                }
        ));

        // 10. Rotting waterfowl: the same three flurries, every hit stacking Scarlet Rot.
        this.moveset.add(new BossAttackMove(
                "rot_waterfowl", "animation.malenia.waterfowl_dance",
                22, 30, 24, 0.0, 16.0, 13.0f, true, 22,
                (boss, target) -> waterfowl(boss, target, true)
        ));
    }

    private static void waterfowl(EldenBossEntity boss, LivingEntity target, boolean rot) {
        int t = boss.getStateTick();
        if (t == 1) {
            boss.setDeltaMovement(0, 0.9, 0);
            boss.playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.8f, 1.4f);
        }
        if ((t == 6 || t == 15 || t == 24) && target != null) {
            Vec3 dash = target.position().subtract(boss.position()).multiply(1, 0, 1).normalize();
            boss.setDeltaMovement(dash.x * 1.6, 0.15, dash.z * 1.6);
        }
        if (t == 8 || t == 11 || t == 17 || t == 20 || t == 26 || t == 29) {
            boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.0f, 1.6f);
            boss.performAoeHitbox(5.0, rot ? 13.0f : 12.0f, 0.2, rot ? ParticleTypes.CRIMSON_SPORE : ParticleTypes.SWEEP_ATTACK);
            applyLifestealAndRot(boss, 5.0, 18.0f);
            if (rot) {
                AABB box = boss.getBoundingBox().inflate(5.0, 2.0, 5.0);
                for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, box, ent -> ent != boss && ent.isAlive())) {
                    StatusBuildupManager.addBuildup(e, boss, StatusEffectType.SCARLET_ROT, 12.0f);
                }
            }
        }
    }

    /** A scarlet rot bloom: blast, rot build-up and a lingering cloud of rot spores. */
    private void bloom(Vec3 at, double radius, float damage, float rot) {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        sl.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2.0f, 0.6f);
        sl.sendParticles(ParticleTypes.CRIMSON_SPORE, at.x, at.y + 1, at.z, 120, radius * 0.5, 1.5, radius * 0.5, 0.1);
        AABB box = new AABB(at, at).inflate(radius, 3.0, radius);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, ent -> ent != this && ent.isAlive())) {
            e.hurt(this.damageSources().mobAttack(this), damage);
            StatusBuildupManager.addBuildup(e, this, StatusEffectType.SCARLET_ROT, rot);
        }
        AreaEffectCloud cloud = new AreaEffectCloud(sl, at.x, at.y, at.z);
        cloud.setOwner(this);
        cloud.setRadius((float) radius * 0.6f);
        cloud.setDuration(120);
        cloud.setRadiusPerTick(-0.01f);
        cloud.setParticle(ParticleTypes.CRIMSON_SPORE);
        cloud.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 1));
        sl.addFreshEntity(cloud);
    }

    private static void applyLifestealAndRot(EldenBossEntity boss, double radius, float healAmount) {
        AABB box = boss.getBoundingBox().inflate(radius, 2.0, radius);
        boolean hitAny = false;
        for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, box, ent -> ent != boss && ent.isAlive())) {
            hitAny = true;
            if (boss.isPhaseTwo()) {
                StatusBuildupManager.addBuildup(e, boss, StatusEffectType.SCARLET_ROT, 35.0f);
            }
        }
        if (hitAny) {
            boss.heal(healAmount);
        }
    }

    /** Punishes healing: a target drinking or eating at mid range gets the lunge. */
    @Override
    protected BossAttackMove pickMove(double distSqr) {
        LivingEntity target = this.getTarget();
        if (target != null && target.isUsingItem() && distSqr >= 3.5 * 3.5 && distSqr <= 16.0 * 16.0) {
            for (BossAttackMove move : this.moveset) {
                if (move.id().equals("lunge_thrust")) {
                    return move;
                }
            }
        }
        return super.pickMove(distSqr);
    }

    /** Deflects some melee hits while she is not attacking, and answers with a quick counter. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean open = this.getBossState() == BossState.APPROACH || this.getBossState() == BossState.IDLE;
        if (open && !this.level().isClientSide() && source.getDirectEntity() instanceof Player
                && this.getRandom().nextFloat() < 0.18f) {
            this.playSound(SoundEvents.SHIELD_BLOCK, 1.5f, 1.3f);
            if (this.level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 1.5, getZ(), 12, 0.4, 0.4, 0.4, 0.2);
            }
            this.forceMove("deflect_counter");
            return false;
        }
        return super.hurt(source, amount);
    }

    @Override
    protected void onPhaseTwoStart() {
        super.onPhaseTwoStart();
        this.bossEvent.setName(Component.literal("Malenia, Goddess of Rot").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD));
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.CRIMSON_SPORE, getX(), getY() + 2.0, getZ(), 90, 4.0, 2.0, 4.0, 0.12);
            Component quote = Component.literal("Malenia: \"Wait. The scarlet bloom flowers once more. You will witness true horror. Now, rot!\"")
                    .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC);
            for (ServerPlayer p : sl.getPlayers(pl -> pl.distanceToSqr(this) <= 56.0 * 56.0)) {
                p.sendSystemMessage(quote);
            }
        }
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        this.spawnAtLocation(ModItems.HAND_OF_MALENIA.get());
        for (int i = 0; i < 3; i++) this.spawnAtLocation(ModItems.SOMBER_SMITHING_STONE.get());
    }
}
