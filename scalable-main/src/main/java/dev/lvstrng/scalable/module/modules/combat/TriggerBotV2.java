package dev.lvstrng.scalable.module.modules.combat;

import dev.lvstrng.scalable.event.events.TickListener;
import dev.lvstrng.scalable.mixin.MinecraftClientAccessor;
import dev.lvstrng.scalable.module.Category;
import dev.lvstrng.scalable.module.Module;
import dev.lvstrng.scalable.module.setting.*;
import dev.lvstrng.scalable.utils.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.tag.ItemTags;

/** Echo ke Trigger Bot ka port. */
public final class TriggerBotV2 extends Module implements TickListener {
	public enum CritMode {pCrit, Normal, None}

	private final ModeSetting<CritMode> critMode = new ModeSetting<>(EncryptedString.of("Crit Mode"), CritMode.pCrit, CritMode.class);
	private final BooleanSetting critOnSpace = new BooleanSetting(EncryptedString.of("Crit only on space"), false);
	private final MinMaxSetting critRange = new MinMaxSetting(EncryptedString.of("Crit Range"), 0, 6, 0.1, 0, 6);
	private final MinMaxSetting cooldown = new MinMaxSetting(EncryptedString.of("Cooldown"), 0, 100, 1, 90, 95);
	private final MinMaxSetting critCooldown = new MinMaxSetting(EncryptedString.of("Crit Cooldown"), 0, 100, 1, 90, 100);
	private final MinMaxSetting reactionDelay = new MinMaxSetting(EncryptedString.of("Reaction Delay"), 0, 500, 1, 0, 0);
	private final MinMaxSetting attackDelay = new MinMaxSetting(EncryptedString.of("Attack Delay"), 0, 800, 1, 0, 0);
	private final NumberSetting attackDistance = new NumberSetting(EncryptedString.of("Attack Distance"), 0, 6, 0, 0.01)
			.setDescription(EncryptedString.of("0 = vanilla reach"));
	private final BooleanSetting attackShields = new BooleanSetting(EncryptedString.of("Attack Shields"), true);
	private final BooleanSetting hurtTimeCheck = new BooleanSetting(EncryptedString.of("HurtTime Check"), true);
	private final BooleanSetting noSweep = new BooleanSetting(EncryptedString.of("No Sweep Hits"), false);
	private final BooleanSetting allEntities = new BooleanSetting(EncryptedString.of("All Entities"), false);
	private final StringSetting itemWhitelist = new StringSetting(EncryptedString.of("Item Whitelist"), "");
	private final StringSetting hotbarWhitelist = new StringSetting(EncryptedString.of("Hotbar Whitelist"), "");

	private final TimerUtils reactionTimer = new TimerUtils();
	private final TimerUtils attackTimer = new TimerUtils();
	private LivingEntity lastTarget;
	private int reactionSample, attackSample, cooldownSample, critCooldownSample;

	public TriggerBotV2() {
		super(EncryptedString.of("Trigger Bot V2"), EncryptedString.of("Attacks when aiming at targets"), -1, Category.COMBAT);
		addSettings(critMode, critOnSpace, critRange, cooldown, critCooldown, reactionDelay, attackDelay, attackDistance,
				attackShields, hurtTimeCheck, noSweep, allEntities, itemWhitelist, hotbarWhitelist);
	}

	@Override
	public void onEnable() {
		lastTarget = null;
		attackSample = 0;
		sampleCooldowns();
		eventManager.add(TickListener.class, this);
		super.onEnable();
	}

	@Override
	public void onDisable() {
		eventManager.remove(TickListener.class, this);
		super.onDisable();
	}

	@Override
	public void onTick() {
		if (mc.player == null || mc.world == null || mc.currentScreen != null || mc.player.isUsingItem())
			return;

		if (!CombatUtils.heldItemAllowed(itemWhitelist.getValue()) || !CombatUtils.slotAllowed(hotbarWhitelist.getValue()))
			return;

		LivingEntity target = CombatUtils.crosshairTarget(allEntities.getValue());
		if (target == null) {
			lastTarget = null;
			return;
		}

		double distance = mc.player.getEyePos().distanceTo(mc.crosshairTarget.getPos());
		if (attackDistance.getValue() > 0 && distance > attackDistance.getValue())
			return;

		if (target != lastTarget) {
			lastTarget = target;
			reactionTimer.reset();
			reactionSample = CombatUtils.sample(reactionDelay.getMinValue(), reactionDelay.getMaxValue());
		}

		if ((hurtTimeCheck.getValue() && target.hurtTime > 0) || (!attackShields.getValue() && CombatUtils.isShielding(target)))
			return;

		boolean critical = isCritical();
		int needed = critical && !critMode.isMode(CritMode.None) ? critCooldownSample : cooldownSample;
		if (mc.player.getAttackCooldownProgress(0.5f) * 100 < needed)
			return;

		if (!reactionTimer.hasReached(reactionSample) || !attackTimer.hasReached(attackSample))
			return;

		if (!allowsTiming(critical, distance) || (noSweep.getValue() && wouldSweep()))
			return;

		((MinecraftClientAccessor) mc).invokeDoAttack();
		attackTimer.reset();
		attackSample = CombatUtils.sample(attackDelay.getMinValue(), attackDelay.getMaxValue());
		sampleCooldowns();
	}

	private void sampleCooldowns() {
		cooldownSample = CombatUtils.sample(cooldown.getMinValue(), cooldown.getMaxValue());
		critCooldownSample = CombatUtils.sample(critCooldown.getMinValue(), critCooldown.getMaxValue());
	}

	private boolean isCritical() {
		return !mc.player.isOnGround() && !mc.player.hasVehicle() && !mc.player.isClimbing() && !mc.player.isTouchingWater()
				&& !mc.player.hasStatusEffect(StatusEffects.BLINDNESS) && !mc.player.isGliding() && mc.player.fallDistance > 0;
	}

	private boolean allowsTiming(boolean critical, double distance) {
		if (critMode.isMode(CritMode.None) || distance < critRange.getMinValue() || distance > critRange.getMaxValue())
			return true;

		if (critOnSpace.getValue() && mc.options.jumpKey.isPressed() && mc.player.isOnGround())
			return false;

		if (critical && !(critMode.isMode(CritMode.pCrit) && mc.player.isSprinting()))
			return true;

		// crit possible hi nahi: normal hit chalne do
		return mc.player.isOnGround() || mc.player.isGliding() || mc.player.isTouchingWater() || mc.player.isClimbing()
				|| (critOnSpace.getValue() && !mc.options.jumpKey.isPressed());
	}

	private boolean wouldSweep() {
		return mc.player.isOnGround() && !mc.player.isSprinting() && mc.player.getMainHandStack().isIn(ItemTags.SWORDS)
				&& mc.player.getAttackCooldownProgress(0.5f) > 0.9f;
	}
}
