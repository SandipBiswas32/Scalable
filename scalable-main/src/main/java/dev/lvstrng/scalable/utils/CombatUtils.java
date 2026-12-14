package dev.lvstrng.scalable.utils;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static dev.lvstrng.scalable.Scalable.mc;

/** Ported combat modules ke common helpers. */
public final class CombatUtils {
	public enum Priority {Nearest, FOV, HurtTick}

	public static boolean isValidTarget(LivingEntity e, boolean allEntities) {
		return e != null && e != mc.player && e.isAlive() && !e.isRemoved() && !e.isInvulnerable()
				&& (allEntities || e instanceof PlayerEntity);
	}

	public static LivingEntity crosshairTarget(boolean allEntities) {
		if (mc.crosshairTarget instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity e
				&& isValidTarget(e, allEntities))
			return e;
		return null;
	}

	/** Target ka shield humari taraf utha hua hai ya nahi. */
	public static boolean isShielding(LivingEntity e) {
		return e instanceof PlayerEntity p && p.isBlocking() && !WorldUtils.isShieldFacingAway(p);
	}

	public static float yawTo(Vec3d point) {
		Vec3d eyes = mc.player.getEyePos();
		return (float) MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(point.z - eyes.z, point.x - eyes.x)) - 90.0);
	}

	public static float pitchTo(Vec3d point) {
		Vec3d eyes = mc.player.getEyePos();
		double dx = point.x - eyes.x, dz = point.z - eyes.z;
		return (float) -Math.toDegrees(Math.atan2(point.y - eyes.y, Math.sqrt(dx * dx + dz * dz)));
	}

	public static float yawDiff(Vec3d point) {
		return Math.abs(MathHelper.wrapDegrees(yawTo(point) - mc.player.getYaw()));
	}

	public static float pitchDiff(Vec3d point) {
		return Math.abs(pitchTo(point) - mc.player.getPitch());
	}

	/** yawFov / pitchFov poore cone ki width hai. */
	public static LivingEntity findTarget(double range, Priority priority, double yawFov, double pitchFov,
										  boolean throughWalls, boolean allEntities) {
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;

		for (LivingEntity e : mc.world.getEntitiesByClass(LivingEntity.class,
				mc.player.getBoundingBox().expand(range), x -> isValidTarget(x, allEntities))) {
			double distance = mc.player.getEyePos().distanceTo(e.getEntityPos());
			Vec3d center = e.getBoundingBox().getCenter();

			if (distance > range || yawDiff(center) > yawFov / 2 || pitchDiff(center) > pitchFov / 2)
				continue;
			if (!throughWalls && !mc.player.canSee(e))
				continue;

			double score = switch (priority) {
				case Nearest -> distance;
				case FOV -> Math.hypot(yawDiff(center), pitchDiff(center));
				case HurtTick -> e.hurtTime * 1000 + distance;
			};

			if (score < bestScore) {
				bestScore = score;
				best = e;
			}
		}

		return best;
	}

	/**
	 * closest = hitbox ka sabse paas wala point, warna seedha centre.
	 * multipoint (0-100) = closest point hitbox ke kitne andar tak ja sakta hai.
	 */
	public static Vec3d aimPoint(LivingEntity e, boolean closest, double multipoint) {
		var box = e.getBoundingBox();
		Vec3d center = box.getCenter();
		if (!closest)
			return center;

		Vec3d eyes = mc.player.getEyePos();
		double scale = multipoint / 100.0;
		double halfX = box.getLengthX() / 2 * scale, halfY = box.getLengthY() / 2 * scale, halfZ = box.getLengthZ() / 2 * scale;

		return new Vec3d(
				MathHelper.clamp(eyes.x, center.x - halfX, center.x + halfX),
				MathHelper.clamp(eyes.y, center.y - halfY, center.y + halfY),
				MathHelper.clamp(eyes.z, center.z - halfZ, center.z + halfZ));
	}

	/** Har frame call hota hai. speed 0-10, seconds = pichle frame se time. snap = Blatant. */
	public static void aim(Vec3d point, double hSpeed, double vSpeed, boolean snap, double seconds) {
		float yawDelta = MathHelper.wrapDegrees(yawTo(point) - mc.player.getYaw());
		float pitchDelta = pitchTo(point) - mc.player.getPitch();

		if (!snap) {
			float maxYaw = (float) (hSpeed * 40.0 * seconds);
			float maxPitch = (float) (vSpeed * 40.0 * seconds);
			yawDelta = MathHelper.clamp(yawDelta, -maxYaw, maxYaw);
			pitchDelta = MathHelper.clamp(pitchDelta, -maxPitch, maxPitch);
		}

		mc.player.setYaw(mc.player.getYaw() + yawDelta);
		mc.player.setPitch(MathHelper.clamp(mc.player.getPitch() + pitchDelta, -90f, 90f));
	}

	public static int enchantLevel(ItemStack stack, RegistryKey<Enchantment> key) {
		for (RegistryEntry<Enchantment> entry : stack.getEnchantments().getEnchantments()) {
			if (entry.matchesKey(key))
				return stack.getEnchantments().getLevel(entry);
		}
		return 0;
	}

	public static int findHotbar(Item item) {
		for (int i = 0; i < 9; i++) {
			if (mc.player.getInventory().getStack(i).isOf(item))
				return i;
		}
		return -1;
	}

	public static boolean itemInList(Item item, String list) {
		String path = Registries.ITEM.getId(item).getPath();
		for (String entry : list.toLowerCase().split("[,;\\s]+")) {
			if (entry.startsWith("minecraft:"))
				entry = entry.substring(10);
			if (entry.equals(path))
				return true;
		}
		return false;
	}

	public static List<Integer> parseSlots(String text) {
		List<Integer> slots = new ArrayList<>();
		for (String part : text.split("[,;\\s]+")) {
			if (part.matches("[1-9]"))
				slots.add(Integer.parseInt(part) - 1);
		}
		return slots;
	}

	/** Khali list = sab allowed. */
	public static boolean heldItemAllowed(String items) {
		return items.isBlank() || itemInList(mc.player.getMainHandStack().getItem(), items);
	}

	public static boolean slotAllowed(String slots) {
		List<Integer> parsed = parseSlots(slots);
		return parsed.isEmpty() || parsed.contains(mc.player.getInventory().getSelectedSlot());
	}

	public static int sample(double min, double max) {
		int low = (int) Math.round(min), high = (int) Math.round(max);
		return high <= low ? low : ThreadLocalRandom.current().nextInt(low, high + 1);
	}
}
