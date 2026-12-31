package dev.lvstrng.scalable.module.modules.combat;

import dev.lvstrng.scalable.event.events.AttackListener;
import dev.lvstrng.scalable.event.events.PacketReceiveListener;
import dev.lvstrng.scalable.event.events.PacketSendListener;
import dev.lvstrng.scalable.event.events.TickListener;
import dev.lvstrng.scalable.imixin.IKeyBinding;
import dev.lvstrng.scalable.mixin.MinecraftClientAccessor;
import dev.lvstrng.scalable.module.Category;
import dev.lvstrng.scalable.module.Module;
import dev.lvstrng.scalable.module.setting.*;
import dev.lvstrng.scalable.utils.*;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.core.Direction;

/**
 * Echo 1.4.5 ka Trigger Bot (same settings, same timing logic).
 * Echo ke Targets module (friends / teams / antibot) Scalable mein nahi hai, isliye "Players Only" extra setting hai.
 */
public final class TBotEcho extends Module implements TickListener, AttackListener, PacketReceiveListener, PacketSendListener {
	public enum CritMode {pCrit, Normal, None}

	private final ModeSetting<CritMode> critMode = new ModeSetting<>(EncryptedString.of("Crit Mode"), CritMode.Normal, CritMode.class);
	private final BooleanSetting critOnlyOnSpace = new BooleanSetting(EncryptedString.of("Crit only on space"), false);
	private final BooleanSetting attackShields = new BooleanSetting(EncryptedString.of("Attack Shields"), true);
	private final BooleanSetting hurtTimeCheck = new BooleanSetting(EncryptedString.of("HurtTime Check"), true);
	private final BooleanSetting noSweepOrPickHits = new BooleanSetting(EncryptedString.of("No Sweep or Pick Hits"), false);
	private final MinMaxSetting cooldown = new MinMaxSetting(EncryptedString.of("Cooldown"), 0, 100, 1, 95, 100);
	private final MinMaxSetting critCooldown = new MinMaxSetting(EncryptedString.of("Crit Cooldown"), 0, 100, 1, 95, 100);
	private final MinMaxSetting maxCritAwait = new MinMaxSetting(EncryptedString.of("Max Crit Await"), 0, 5, 1, 0, 0)
			.setDescription(EncryptedString.of("Ticks to wait after you start falling before the crit hit"));
	private final MinMaxSetting critRange = new MinMaxSetting(EncryptedString.of("Crit Range"), 0, 6, 0.1, 0, 6);
	private final NumberSetting attackDistance = new NumberSetting(EncryptedString.of("Attack Distance"), 0, 6, 0, 0.01)
			.setDescription(EncryptedString.of("Only attack when the crosshair hit is within this distance, 0 = vanilla reach"));
	private final MinMaxSetting reactionDelay = new MinMaxSetting(EncryptedString.of("Reaction Delay"), 0, 10, 1, 0, 0)
			.setDescription(EncryptedString.of("Ticks on target before attacking"));
	private final MinMaxSetting attackDelay = new MinMaxSetting(EncryptedString.of("Attack Delay"), 0, 16, 1, 0, 0)
			.setDescription(EncryptedString.of("Ticks between attacks"));
	private final StringSetting itemWhitelist = new StringSetting(EncryptedString.of("Item Whitelist"), "");
	private final StringSetting hotbarWhitelist = new StringSetting(EncryptedString.of("Hotbar Whitelist"), "");
	private final BooleanSetting unblockShield = new BooleanSetting(EncryptedString.of("Unblock Shield"), false)
			.setDescription(EncryptedString.of("Lowers your shield a tick before the hit while you hold block"));
	private final NumberSetting unblockTime = new NumberSetting(EncryptedString.of("Unblock Time"), 1, 10, 1, 1)
			.setDescription(EncryptedString.of("Ticks the shield stays down before it comes back up"));
	private final BooleanSetting playersOnly = new BooleanSetting(EncryptedString.of("Players Only"), true)
			.setDescription(EncryptedString.of("Off: also hit mobs and other living entities"));

	// --- trigger state ---
	private boolean onTarget;
	private int targetSince, reactionRandom;
	private int lastAttackTick = -1, attackDelayRandom;
	private int unblockUntil = -1;
	private boolean unblockWasActive;
	private int fallStartTick = -1, critAwaitTicks, jumpHeldGroundTicks;
	private double requiredStrength = 0.9;

	// --- attack cooldown / damage tracking (Echo AttackCooldownTracker + DamageTracker) ---
	private int lastSwingTick = -1;
	private final Map<Integer, Integer> attackTickById = new HashMap<>();
	private final Map<Integer, Integer> damageTickById = new HashMap<>();
	private final int[] recentDeltas = {Integer.MAX_VALUE, Integer.MAX_VALUE};
	private int deltaCount;
	private final Map<UUID, Integer> myHitTickByUuid = new HashMap<>();

	public TBotEcho() {
		super(EncryptedString.of("TBotEcho"), EncryptedString.of("Attacks when aiming at targets"), -1, Category.COMBAT);
		addSettings(critMode, critOnlyOnSpace, attackShields, hurtTimeCheck, noSweepOrPickHits, cooldown, critCooldown,
				maxCritAwait, critRange, attackDistance, reactionDelay, attackDelay, itemWhitelist, hotbarWhitelist,
				unblockShield, unblockTime, playersOnly);
	}

	@Override
	public void onEnable() {
		onTarget = false;
		lastAttackTick = -1;
		fallStartTick = -1;
		unblockUntil = -1;
		unblockWasActive = false;
		jumpHeldGroundTicks = 0;
		attackDelayRandom = 0;
		reactionRandom = 0;
		updateRequiredStrength();
		eventManager.add(TickListener.class, this);
		eventManager.add(AttackListener.class, this);
		eventManager.add(PacketReceiveListener.class, this);
		eventManager.add(PacketSendListener.class, this);
		super.onEnable();
	}

	@Override
	public void onDisable() {
		eventManager.remove(TickListener.class, this);
		eventManager.remove(AttackListener.class, this);
		eventManager.remove(PacketReceiveListener.class, this);
		eventManager.remove(PacketSendListener.class, this);
		endUnblock();
		super.onDisable();
	}

	// ------------------------------------------------------------------ main loop

	@Override
	public void onTick() {
		if (mc.player == null || mc.level == null || mc.gameMode == null)
			return;

		track();
		updateCritTimers();
		endUnblockIfDone();

		if (mc.gui.screen() != null)
			return;

		if (usingBlockingItem()) {
			if (!unblockShield.getValue() || !shouldAttack())
				return;
			unblockUntil = mc.player.tickCount + unblockTime.getValueInt();
			unblockWasActive = true;
			mc.options.keyUse.setDown(false);
			mc.gameMode.releaseUsingItem(mc.player);
		} else if (mc.player.isUsingItem() || !shouldAttack()) {
			return; // eating etc: vanilla mein bhi attack nahi chalta
		}

		attackDelayRandom = randomTicks(attackDelay);
		updateRequiredStrength();
		lastAttackTick = mc.player.tickCount;
		((MinecraftClientAccessor) mc).invokeStartAttack();
	}

	private boolean inUnblockWindow() {
		int left = unblockUntil - mc.player.tickCount;
		return left > 0 && left <= unblockTime.getValueInt();
	}

	private void endUnblockIfDone() {
		if (unblockWasActive && !inUnblockWindow() && !(unblockShield.getValue() && usingBlockingItem())) {
			endUnblock();
		} else if (unblockWasActive && inUnblockWindow()) {
			mc.options.keyUse.setDown(false);
		}
	}

	private void endUnblock() {
		if (unblockWasActive && mc.options != null) {
			((IKeyBinding) mc.options.keyUse).resetPressed();
		}
		unblockWasActive = false;
		unblockUntil = -1;
	}

	private boolean usingBlockingItem() {
		return mc.player.isUsingItem() && mc.player.getUseItem().has(DataComponents.BLOCKS_ATTACKS);
	}

	// ------------------------------------------------------------------ decision (Echo isNotEnabled)

	private boolean shouldAttack() {
		if (!CombatUtils.heldItemAllowed(itemWhitelist.getValue()) || !CombatUtils.slotAllowed(hotbarWhitelist.getValue())) {
			onTarget = false;
			return false;
		}

		float distanceLimit = (float) attackDistance.getValue();
		EntityHitResult hit = entityHit(distanceLimit);
		if (hit == null || !(hit.getEntity() instanceof LivingEntity target)) {
			onTarget = false;
			return false;
		}

		double distance = mc.player.getEyePosition().distanceToSqr(hit.getLocation());
		if (distanceLimit > 0 && distance > (double) distanceLimit * distanceLimit) {
			onTarget = false;
			return false;
		}

		if (!validTarget(target)) {
			onTarget = false;
			return false;
		}

		if (!onTarget) {
			onTarget = true;
			targetSince = mc.player.tickCount;
			reactionRandom = randomTicks(reactionDelay);
		}

		if (hurtTimeCheck.getValue() && hurtTicksLeft(target) > 0)
			return false;

		if (target.isDeadOrDying() || !target.isAlive())
			return false;

		if (target instanceof Player player && !attackShields.getValue() && CombatUtils.isShielding(player))
			return false;

		if (!strengthReady(target))
			return false;

		if (mc.player.tickCount - targetSince < reactionRandom)
			return false;

		int sinceAttack = mc.player.tickCount - lastAttackTick;
		if (lastAttackTick >= 0 && sinceAttack >= 0 && sinceAttack < Math.max(1, attackDelayRandom))
			return false;

		if (!critTimingOk(distance))
			return false;

		return !noSweepOrPickHits.getValue() || (!scaledSpeedHigh() && !scaledDeltaLow());
	}

	private boolean validTarget(LivingEntity e) {
		if (e == mc.player || !e.isAlive() || e.isRemoved() || e.isDeadOrDying() || e.isSpectator())
			return false;
		return !playersOnly.getValue() || e instanceof Player;
	}

	private EntityHitResult entityHit(float distance) {
		if (distance == 0.0F)
			return mc.hitResult instanceof EntityHitResult e ? e : null;

		if (mc.hitResult instanceof EntityHitResult e) {
			if (!(e.getEntity() instanceof LivingEntity))
				return null;
			return mc.player.getEyePosition().distanceToSqr(e.getLocation()) <= (double) distance * distance ? e : null;
		}
		if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK)
			return null;

		Vec3 eyes = mc.player.getEyePosition();
		Vec3 end = eyes.add(mc.player.getViewVector(1.0F).scale(distance));
		BlockHitResult clip = mc.level.clip(new ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
		Vec3 location = clip.getType() == HitResult.Type.MISS ? end : clip.getLocation();
		return ProjectileUtil.getEntityHitResult(mc.player, eyes, location,
				mc.player.getBoundingBox().expandTowards(location.subtract(eyes)).inflate(1.0),
				e -> e instanceof LivingEntity && EntitySelector.CAN_BE_PICKED.test(e), (double) distance * distance);
	}

	// ------------------------------------------------------------------ crit timing

	private boolean falling() {
		Player p = mc.player;
		return !p.onGround() && !p.isPassenger() && !p.onClimbable() && !p.isInWater() && !p.hasEffect(MobEffects.BLINDNESS)
				&& !p.isFallFlying() && p.fallDistance > 0.0;
	}

	private boolean groundish() {
		Player p = mc.player;
		return p.onGround() || p.isFallFlying() || p.isInWater() || p.onClimbable() || inCobweb() || inBerryBush();
	}

	private boolean inCobweb() {
		return touching(Blocks.COBWEB);
	}

	private boolean inBerryBush() {
		return touching(Blocks.SWEET_BERRY_BUSH);
	}

	private boolean touching(net.minecraft.world.level.block.Block block) {
		AABB box = mc.player.getBoundingBox().deflate(0.001);
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			if (mc.level.getBlockState(pos).is(block))
				return true;
		}
		return false;
	}

	private void updateCritTimers() {
		// Echo onGround(): fall start + jump-held-on-ground counter
		if (!falling()) {
			fallStartTick = -1;
		} else if (fallStartTick < 0 || fallStartTick > mc.player.tickCount) {
			fallStartTick = mc.player.tickCount;
			critAwaitTicks = Math.round((float) maxCritAwait.getRandomValue());
		}
		jumpHeldGroundTicks = mc.player.onGround() && mc.options.keyJump.isDown() ? jumpHeldGroundTicks + 1 : 0;
	}

	private boolean awaitElapsed(int landingIn) {
		return fallStartTick >= 0 && (mc.player.tickCount - fallStartTick >= critAwaitTicks || landingIn > 0);
	}

	private boolean critTimingOk(double distanceSq) {
		float min = (float) critRange.getMinValue(), max = (float) critRange.getMaxValue();
		if (distanceSq < (double) min * min || distanceSq > (double) max * max)
			return true;

		boolean notJumpBlocked = !critOnlyOnSpace.getValue() || !mc.options.keyJump.isDown() || !mc.player.onGround();
		if (critMode.getMode() == CritMode.None)
			return notJumpBlocked;

		int landingIn = ticksUntilLanding();
		boolean landsNextTick = landingIn == 1;
		boolean notSprintingCrit = critMode.getMode() != CritMode.pCrit || !mc.player.isSprinting();
		boolean waiting = notSprintingCrit && falling() && !landsNextTick && awaitElapsed(landingIn);
		return waiting ? notJumpBlocked : critPossible(landsNextTick, notSprintingCrit);
	}

	private boolean critPossible(boolean landsNextTick, boolean notSprintingCrit) {
		if (notSprintingCrit && jumpingFromGround(landsNextTick))
			return false;
		return groundish() || landsNextTick
				|| (critOnlyOnSpace.getValue() && !mc.options.keyJump.isDown() && !mc.player.onGround());
	}

	private boolean jumpingFromGround(boolean landsNextTick) {
		if (!mc.options.keyJump.isDown() || jumpHeldGroundTicks > 1)
			return false;
		if (mc.player.onGround() || landsNextTick) {
			return !mc.player.isInWater() && !mc.player.isInLava() && !mc.player.onClimbable() && !mc.player.isFallFlying()
					&& !inCobweb() && !inBerryBush();
		}
		return false;
	}

	/** Echo calculateCount(): kitne tick mein zameen / paani / seedhi par pahunchega (1 ya 2), warna -1. */
	private int ticksUntilLanding() {
		Player p = mc.player;
		if (p.onGround())
			return -1;
		try {
			Vec3 motion = p.getDeltaMovement();
			AABB box = p.getBoundingBox();
			double vy = motion.y;
			for (int i = 1; i <= 2; i++) {
				vy = (vy - 0.08) * 0.98;
				box = box.move(motion.x, 0.0, motion.z);
				double dy = Shapes.collide(Direction.Axis.Y, box,
						mc.level.getBlockCollisions(p, box.expandTowards(0.0, vy, 0.0)), vy);
				box = box.move(0.0, dy, 0.0);
				if (dy != vy && vy < 0.0)
					return i;
				if (!mc.level.getFluidState(BlockPos.containing(box.getCenter())).isEmpty())
					return i;
				if (p.onClimbable())
					return i;
				motion = new Vec3(motion.x * 0.91, vy, motion.z * 0.91);
			}
		} catch (Throwable ignored) {
		}
		return -1;
	}

	private boolean scaledSpeedHigh() {
		Player p = mc.player;
		if (strength(0.5F) <= 0.9F || p.isSprinting() || !p.onGround() || !p.getMainHandItem().is(ItemTags.SWORDS))
			return false;
		double dx = p.getX() - p.xo, dz = p.getZ() - p.zo;
		return dx * dx + dz * dz < Mth.square(p.getSpeed() * 2.5);
	}

	private boolean scaledDeltaLow() {
		if (strength(0.5F) > 0.9F)
			return false;
		double dx = mc.player.getX() - mc.player.xo, dz = mc.player.getZ() - mc.player.zo;
		return dx * dx + dz * dz <= 1.0E-5;
	}

	// ------------------------------------------------------------------ cooldown + ping compensation

	private void updateRequiredStrength() {
		var range = falling() && critMode.getMode() != CritMode.None ? critCooldown : cooldown;
		requiredStrength = range.getRandomValue() / 100.0;
	}

	private int attackStrengthTicker() {
		int ticker = ((dev.lvstrng.scalable.mixin.LivingEntityAccessor) mc.player).getAttackStrengthTicker();
		if (lastSwingTick >= 0 && lastSwingTick <= mc.player.tickCount)
			ticker = Math.min(ticker, mc.player.tickCount - lastSwingTick);
		return ticker;
	}

	private float strength(float extraTicks) {
		return Mth.clamp((attackStrengthTicker() + extraTicks) / mc.player.getCurrentItemAttackStrengthDelay(), 0.0F, 1.0F);
	}

	private boolean strengthReady(LivingEntity target) {
		return strength(0.5F - pingExtraTicks(target)) + 1.0E-4F >= requiredStrength;
	}

	private int pingTicks() {
		if (deltaCount > 0) {
			int min = Integer.MAX_VALUE;
			for (int d : recentDeltas)
				min = Math.min(min, d);
			if (min != Integer.MAX_VALUE)
				return min;
		}
		return Math.round(latency() / 50.0F);
	}

	private int latency() {
		if (mc.getConnection() == null || mc.player == null)
			return 0;
		var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
		return info == null ? 0 : Math.max(0, info.getLatency());
	}

	private int pingExtraTicks(LivingEntity target) {
		Integer attacked = attackTickById.get(target.getId());
		Integer damaged = damageTickById.get(target.getId());
		return attacked != null && damaged != null && damaged >= attacked
				? Math.max(0, damaged - attacked - pingTicks() - 1) : 0;
	}

	/** Echo DamageTracker.findLivingEntity: kitne tick abhi hurt-time baaki hai. */
	private int hurtTicksLeft(LivingEntity target) {
		Integer hitTick = myHitTickByUuid.get(target.getUUID());
		int left = hitTick == null ? 0 : 10 - (mc.player.tickCount - hitTick);
		DamageSource last = target.getLastDamageSource();
		if (last != null) {
			boolean environment = last.getEntity() != mc.player
					&& (last.is(DamageTypeTags.IS_FIRE)
					|| last.getEntity() == null && !last.is(DamageTypeTags.IS_FALL) && !last.is(DamageTypeTags.IS_EXPLOSION));
			boolean ownHit = last.getEntity() == mc.player && last.getDirectEntity() == mc.player;
			if (!environment && !ownHit)
				left = Math.max(left, target.hurtTime - Math.round(latency() / 50.0F));
		}
		return Math.max(left, 0);
	}

	private void track() {
		// sirf purane entries saaf karne ke liye
		if (mc.player.tickCount % 200 == 0) {
			attackTickById.keySet().removeIf(id -> mc.level.getEntity(id) == null);
			damageTickById.keySet().removeIf(id -> mc.level.getEntity(id) == null);
			myHitTickByUuid.entrySet().removeIf(e -> mc.player.tickCount - e.getValue() > 400);
		}
	}

	private static int randomTicks(MinMaxSetting setting) {
		return Math.max(0, Math.round((float) setting.getRandomValue()));
	}

	// ------------------------------------------------------------------ events

	@Override
	public void onAttack(AttackEvent event) {
		if (mc.player == null)
			return;
		int now = mc.player.tickCount;
		if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity target) {
			attackTickById.put(target.getId(), now);
			myHitTickByUuid.put(target.getUUID(), now);
		}
	}

	@Override
	public void onPacketSend(PacketSendEvent event) {
		if (mc.player != null && event.packet instanceof ServerboundSwingPacket)
			lastSwingTick = mc.player.tickCount;
	}

	@Override
	public void onPacketReceive(PacketReceiveEvent event) {
		Packet<?> packet = event.packet;
		if (packet instanceof ClientboundPlayerPositionPacket || packet instanceof ClientboundRespawnPacket) {
			onTarget = false;
		}
		if (packet instanceof ClientboundLoginPacket || packet instanceof ClientboundRespawnPacket) {
			attackTickById.clear();
			damageTickById.clear();
			myHitTickByUuid.clear();
			lastSwingTick = -1;
			deltaCount = 0;
			recentDeltas[0] = recentDeltas[1] = Integer.MAX_VALUE;
		}
		if (mc.player != null && packet instanceof ClientboundDamageEventPacket damage
				&& damage.sourceCauseId() == mc.player.getId() && damage.sourceDirectId() == mc.player.getId()
				&& (damage.sourceType().is(DamageTypes.PLAYER_ATTACK) || damage.sourceType().is(DamageTypes.MACE_SMASH)
				|| damage.sourceType().is(DamageTypes.SPEAR))) {
			Integer attacked = attackTickById.get(damage.entityId());
			if (attacked != null) {
				int now = mc.player.tickCount;
				damageTickById.put(damage.entityId(), now);
				recentDeltas[deltaCount % 2] = now - attacked;
				deltaCount++;
			}
		}
	}
}
