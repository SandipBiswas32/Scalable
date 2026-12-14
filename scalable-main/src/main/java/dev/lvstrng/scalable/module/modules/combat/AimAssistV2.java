package dev.lvstrng.scalable.module.modules.combat;

import dev.lvstrng.scalable.event.events.HudListener;
import dev.lvstrng.scalable.module.Category;
import dev.lvstrng.scalable.module.Module;
import dev.lvstrng.scalable.module.setting.*;
import dev.lvstrng.scalable.utils.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;

import java.util.concurrent.ThreadLocalRandom;

/** Echo ke Aim Assist ka port. */
public final class AimAssistV2 extends Module implements HudListener {
	public enum AimMath {Smooth, Natural, Blatant}

	public enum AimVector {Straight, Closest}

	public enum FovMode {Single, Split}

	private final ModeSetting<AimMath> aimMath = new ModeSetting<>(EncryptedString.of("Aim Math"), AimMath.Smooth, AimMath.class);
	private final ModeSetting<AimVector> aimVector = new ModeSetting<>(EncryptedString.of("Aim Vector"), AimVector.Straight, AimVector.class);
	private final ModeSetting<CombatUtils.Priority> priority = new ModeSetting<>(EncryptedString.of("Target Priority"), CombatUtils.Priority.Nearest, CombatUtils.Priority.class);
	private final BooleanSetting random = new BooleanSetting(EncryptedString.of("Random"), false);
	private final BooleanSetting throughWalls = new BooleanSetting(EncryptedString.of("Through Walls"), false);
	private final NumberSetting horizontalSpeed = new NumberSetting(EncryptedString.of("Horizontal Speed"), 0, 10, 5, 0.1);
	private final NumberSetting verticalSpeed = new NumberSetting(EncryptedString.of("Vertical Speed"), 0, 10, 2, 0.1);
	private final BooleanSetting onClick = new BooleanSetting(EncryptedString.of("On Click"), false);
	private final NumberSetting range = new NumberSetting(EncryptedString.of("Range"), 1, 50, 6, 0.1);
	private final ModeSetting<FovMode> fovMode = new ModeSetting<>(EncryptedString.of("FOV Mode"), FovMode.Single, FovMode.class);
	private final NumberSetting fov = new NumberSetting(EncryptedString.of("FOV"), 0, 360, 90, 1);
	private final NumberSetting yawFov = new NumberSetting(EncryptedString.of("Yaw FOV"), 0, 360, 90, 1);
	private final NumberSetting pitchFov = new NumberSetting(EncryptedString.of("Pitch FOV"), 0, 180, 90, 1);
	private final NumberSetting multipoint = new NumberSetting(EncryptedString.of("Multipoint"), 0, 100, 50, 1);
	private final BooleanSetting allEntities = new BooleanSetting(EncryptedString.of("All Entities"), false);
	private final StringSetting itemWhitelist = new StringSetting(EncryptedString.of("Item Whitelist"), "");
	private final StringSetting hotbarWhitelist = new StringSetting(EncryptedString.of("Hotbar Whitelist"), "");

	private final TimerUtils randomTimer = new TimerUtils();
	private Vec3d offset = Vec3d.ZERO;
	private long lastFrame;

	public AimAssistV2() {
		super(EncryptedString.of("Aim Assist V2"), EncryptedString.of("Automatically aims at targets"), -1, Category.COMBAT);
		addSettings(aimMath, aimVector, priority, random, throughWalls, horizontalSpeed, verticalSpeed, onClick, range,
				fovMode, fov, yawFov, pitchFov, multipoint, allEntities, itemWhitelist, hotbarWhitelist);
	}

	@Override
	public void onEnable() {
		lastFrame = System.nanoTime();
		offset = Vec3d.ZERO;
		eventManager.add(HudListener.class, this);
		super.onEnable();
	}

	@Override
	public void onDisable() {
		eventManager.remove(HudListener.class, this);
		super.onDisable();
	}

	@Override
	public void onRenderHud(HudEvent event) {
		long now = System.nanoTime();
		double seconds = Math.min((now - lastFrame) / 1.0e9, 0.1);
		lastFrame = now;

		if (mc.player == null || mc.world == null || mc.currentScreen != null)
			return;

		if (!CombatUtils.heldItemAllowed(itemWhitelist.getValue()) || !CombatUtils.slotAllowed(hotbarWhitelist.getValue()))
			return;

		if (onClick.getValue() && !mc.options.attackKey.isPressed())
			return;

		boolean split = fovMode.isMode(FovMode.Split);
		LivingEntity target = CombatUtils.findTarget(range.getValue(), priority.getMode(),
				split ? yawFov.getValue() : fov.getValue(), split ? pitchFov.getValue() : fov.getValue(),
				throughWalls.getValue(), allEntities.getValue());
		if (target == null)
			return;

		if (random.getValue() && randomTimer.hasReached(250)) {
			ThreadLocalRandom rng = ThreadLocalRandom.current();
			offset = new Vec3d(rng.nextDouble(-0.15, 0.15), rng.nextDouble(-0.25, 0.25), rng.nextDouble(-0.15, 0.15));
			randomTimer.reset();
		}

		Vec3d point = CombatUtils.aimPoint(target, aimVector.isMode(AimVector.Closest), multipoint.getValue());
		if (random.getValue())
			point = point.add(offset);

		// Natural: target se jitna door utna tez, paas aate hi dheema
		double scale = 1;
		if (aimMath.isMode(AimMath.Natural))
			scale = Math.min(1.5, 0.25 + Math.hypot(CombatUtils.yawDiff(point), CombatUtils.pitchDiff(point)) / 45.0);

		CombatUtils.aim(point, horizontalSpeed.getValue() * scale, verticalSpeed.getValue() * scale,
				aimMath.isMode(AimMath.Blatant), seconds);
	}
}
