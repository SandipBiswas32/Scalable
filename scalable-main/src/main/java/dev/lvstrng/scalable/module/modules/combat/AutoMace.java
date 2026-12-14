package dev.lvstrng.scalable.module.modules.combat;

import dev.lvstrng.scalable.Scalable;
import dev.lvstrng.scalable.event.events.HudListener;
import dev.lvstrng.scalable.event.events.TickListener;
import dev.lvstrng.scalable.mixin.MinecraftClientAccessor;
import dev.lvstrng.scalable.module.Category;
import dev.lvstrng.scalable.module.Module;
import dev.lvstrng.scalable.module.setting.*;
import dev.lvstrng.scalable.utils.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Echo ke Auto Mace ka port. Elytra prediction yahan simple wala hai. */
public final class AutoMace extends Module implements TickListener, HudListener {
	public enum AimMath {Smooth, Blatant}

	public enum AimVector {Straight, Closest}

	public enum Timing {Normal, Late}

	private final NumberSetting fallDistance = new NumberSetting(EncryptedString.of("Fall Distance"), 0.5, 9, 1.5, 0.1);
	private final MinMaxSetting cps = new MinMaxSetting(EncryptedString.of("CPS"), 1, 20, 0.5, 6, 12);
	private final BooleanSetting workWithMaceSwap = new BooleanSetting(EncryptedString.of("Work With Mace Swap"), false);
	private final BooleanSetting allEntities = new BooleanSetting(EncryptedString.of("All Entities"), false);
	private final BooleanSetting autoAim = new BooleanSetting(EncryptedString.of("Auto Aim"), false);
	private final ModeSetting<AimMath> aimMath = new ModeSetting<>(EncryptedString.of("Aim Math"), AimMath.Smooth, AimMath.class);
	private final ModeSetting<AimVector> aimVector = new ModeSetting<>(EncryptedString.of("Aim Vector"), AimVector.Straight, AimVector.class);
	private final ModeSetting<CombatUtils.Priority> priority = new ModeSetting<>(EncryptedString.of("Target Priority"), CombatUtils.Priority.Nearest, CombatUtils.Priority.class);
	private final BooleanSetting throughWalls = new BooleanSetting(EncryptedString.of("Through Walls"), false);
	private final NumberSetting horizontalSpeed = new NumberSetting(EncryptedString.of("Horizontal Speed"), 0, 10, 2, 0.1);
	private final NumberSetting verticalSpeed = new NumberSetting(EncryptedString.of("Vertical Speed"), 0, 10, 2, 0.1);
	private final NumberSetting range = new NumberSetting(EncryptedString.of("Range"), 1, 50, 6, 0.1);
	private final NumberSetting yawFov = new NumberSetting(EncryptedString.of("Yaw FOV"), 0, 360, 90, 1);
	private final NumberSetting pitchFov = new NumberSetting(EncryptedString.of("Pitch FOV"), 0, 180, 90, 1);
	private final NumberSetting multipoint = new NumberSetting(EncryptedString.of("Multipoint"), 0, 100, 50, 1);
	private final BooleanSetting unequipElytra = new BooleanSetting(EncryptedString.of("Unequip Elytra"), false)
			.setDescription(EncryptedString.of("Chestplate (in hotbar) on when a target is below you"));
	private final ModeSetting<Timing> timing = new ModeSetting<>(EncryptedString.of("Unequip Timing"), Timing.Late, Timing.class);
	private final NumberSetting lateWindow = new NumberSetting(EncryptedString.of("Late Window"), 5, 12, 6, 1);
	private final BooleanSetting reEquipElytra = new BooleanSetting(EncryptedString.of("Re-Equip Elytra"), false);

	private final TimerUtils attackTimer = new TimerUtils();
	private double attackDelay;
	private long lastFrame;
	private int equipSlot = -1, originalSlot = -1, equipTicks;
	private boolean needReEquip, smashed;

	public AutoMace() {
		super(EncryptedString.of("Auto Mace"), EncryptedString.of("Automatically attacks while holding a mace"), -1, Category.COMBAT);
		addSettings(fallDistance, cps, workWithMaceSwap, allEntities, autoAim, aimMath, aimVector, priority, throughWalls,
				horizontalSpeed, verticalSpeed, range, yawFov, pitchFov, multipoint, unequipElytra, timing, lateWindow, reEquipElytra);
	}

	@Override
	public void onEnable() {
		equipSlot = -1;
		needReEquip = smashed = false;
		attackDelay = 0;
		lastFrame = System.nanoTime();
		eventManager.add(TickListener.class, this);
		eventManager.add(HudListener.class, this);
		super.onEnable();
	}

	@Override
	public void onDisable() {
		eventManager.remove(TickListener.class, this);
		eventManager.remove(HudListener.class, this);
		if (mc.player != null && equipSlot != -1)
			InventoryUtils.setInvSlot(originalSlot);
		equipSlot = -1;
		super.onDisable();
	}

	@Override
	public void onTick() {
		if (mc.player == null || mc.level == null || mc.gui.screen() != null || !mc.player.isAlive())
			return;

		if (equipSlot != -1) {
			finishEquip();
			return;
		}

		if (unequipElytra.getValue())
			handleElytra();

		if (equipSlot != -1 || !isSmashReady() || !attackTimer.hasReached(attackDelay))
			return;

		LivingEntity target = CombatUtils.crosshairTarget(allEntities.getValue());
		if (target == null || CombatUtils.isShielding(target) || !canUseMace(target))
			return;

		// doAttack se jaata hai, isliye Mace Swap isi click par mace le aata hai
		((MinecraftClientAccessor) mc).invokeStartAttack();
		smashed = true;

		double rate = cps.getRandomValue();
		attackDelay = rate <= 0 ? 0 : 1000.0 / rate;
		attackTimer.reset();
	}

	@Override
	public void onRenderHud(HudEvent event) {
		long now = System.nanoTime();
		double seconds = Math.min((now - lastFrame) / 1.0e9, 0.1);
		lastFrame = now;

		if (!autoAim.getValue() || mc.player == null || mc.level == null || mc.gui.screen() != null
				|| mc.player.isFallFlying() || mc.player.onGround() || mc.player.getDeltaMovement().y >= 0 || !isSmashReady())
			return;

		if (!mc.player.getMainHandItem().is(Items.MACE)
				&& !(workWithMaceSwap.getValue() && CombatUtils.findHotbar(Items.MACE) != -1))
			return;

		LivingEntity target = CombatUtils.findTarget(range.getValue(), priority.getMode(), yawFov.getValue(),
				pitchFov.getValue(), throughWalls.getValue(), allEntities.getValue());
		if (target != null)
			CombatUtils.aim(CombatUtils.aimPoint(target, aimVector.isMode(AimVector.Closest), multipoint.getValue()),
					horizontalSpeed.getValue(), verticalSpeed.getValue(), aimMath.isMode(AimMath.Blatant), seconds);
	}

	private boolean isSmashReady() {
		return !mc.player.isFallFlying() && !mc.player.onGround() && mc.player.fallDistance > fallDistance.getValue();
	}

	private boolean canUseMace(LivingEntity target) {
		if (mc.player.getMainHandItem().is(Items.MACE))
			return true;

		MaceSwap swap = Scalable.INSTANCE.getModuleManager().getModule(MaceSwap.class);
		return workWithMaceSwap.getValue() && swap != null && swap.isEnabled() && swap.canSwap(target);
	}

	// ---------------------------------------------------------------- elytra

	private void handleElytra() {
		boolean wearingElytra = mc.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);

		if (mc.player.isFallFlying() && wearingElytra) {
			int chestplate = findChestplate();
			if (chestplate != -1 && CombatUtils.findHotbar(Items.MACE) != -1 && canReachTarget()) {
				startEquip(chestplate);
				needReEquip = true;
				smashed = false;
			}
			return;
		}

		if (!needReEquip)
			return;

		if (wearingElytra) {
			needReEquip = false;
			return;
		}

		boolean landed = mc.player.onGround() || mc.player.isInWater() || mc.player.onClimbable();
		boolean bounced = smashed && mc.player.getDeltaMovement().y > 0;

		if (reEquipElytra.getValue() && (landed || bounced)) {
			int elytra = CombatUtils.findHotbar(Items.ELYTRA);
			if (elytra != -1)
				startEquip(elytra);
			needReEquip = false;
		}
	}

	private boolean canReachTarget() {
		double speed = -mc.player.getDeltaMovement().y;
		if (speed <= 0)
			return false;

		for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class,
				mc.player.getBoundingBox().inflate(range.getValue(), 60, range.getValue()),
				x -> CombatUtils.isValidTarget(x, allEntities.getValue()))) {
			double gap = mc.player.getY() - e.getBoundingBox().maxY;
			double horizontal = Math.hypot(e.getX() - mc.player.getX(), e.getZ() - mc.player.getZ());

			// smash ke liye girne ki jagah chahiye
			if (horizontal > range.getValue() || gap < Math.max(1.5, fallDistance.getValue()) + 1)
				continue;

			if (timing.isMode(Timing.Normal) || gap / speed <= lateWindow.getValue())
				return true;
		}
		return false;
	}

	private int findChestplate() {
		for (int i = 0; i < 9; i++) {
			ItemStack stack = mc.player.getInventory().getItem(i);
			if (BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().endsWith("_chestplate"))
				return i;
		}
		return -1;
	}

	private void startEquip(int slot) {
		originalSlot = mc.player.getInventory().getSelectedSlot();
		equipSlot = slot;
		equipTicks = 0;
		InventoryUtils.setInvSlot(slot);
	}

	private void finishEquip() {
		equipTicks++;
		if (equipTicks == 1)
			mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
		else if (equipTicks >= 3) {
			InventoryUtils.setInvSlot(originalSlot);
			equipSlot = -1;
		}
	}
}
