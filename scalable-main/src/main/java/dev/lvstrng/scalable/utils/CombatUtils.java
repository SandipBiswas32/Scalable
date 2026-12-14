package dev.lvstrng.scalable.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import static dev.lvstrng.scalable.Scalable.mc;

/** Ported combat modules ke common helpers. */
public final class CombatUtils {
	public enum Priority {Nearest, FOV, HurtTick}

	public static boolean isValidTarget(LivingEntity e, boolean allEntities) {
		return e != null && e != mc.player && e.isAlive() && !e.isRemoved() && !e.isInvulnerable()
				&& (allEntities || e instanceof Player);
	}

	public static LivingEntity crosshairTarget(boolean allEntities) {
		if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity e
				&& isValidTarget(e, allEntities))
			return e;
		return null;
	}

	/** Target ka shield humari taraf utha hua hai ya nahi. */
	public static boolean isShielding(LivingEntity e) {
		return e instanceof Player p && p.isBlocking() && !WorldUtils.isShieldFacingAway(p);
	}

	public static float yawTo(Vec3 point) {
		Vec3 eyes = mc.player.getEyePosition();
		return (float) Mth.wrapDegrees(Math.toDegrees(Math.atan2(point.z - eyes.z, point.x - eyes.x)) - 90.0);
	}

	public static float pitchTo(Vec3 point) {
		Vec3 eyes = mc.player.getEyePosition();
		double dx = point.x - eyes.x, dz = point.z - eyes.z;
		return (float) -Math.toDegrees(Math.atan2(point.y - eyes.y, Math.sqrt(dx * dx + dz * dz)));
	}

	public static float yawDiff(Vec3 point) {
		return Math.abs(Mth.wrapDegrees(yawTo(point) - mc.player.getYRot()));
	}

	public static float pitchDiff(Vec3 point) {
		return Math.abs(pitchTo(point) - mc.player.getXRot());
	}

	/** yawFov / pitchFov poore cone ki width hai. */
	public static LivingEntity findTarget(double range, Priority priority, double yawFov, double pitchFov,
										  boolean throughWalls, boolean allEntities) {
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;

		for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class,
				mc.player.getBoundingBox().inflate(range), x -> isValidTarget(x, allEntities))) {
			double distance = mc.player.getEyePosition().distanceTo(e.position());
			Vec3 center = e.getBoundingBox().getCenter();

			if (distance > range || yawDiff(center) > yawFov / 2 || pitchDiff(center) > pitchFov / 2)
				continue;
			if (!throughWalls && !mc.player.hasLineOfSight(e))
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
	public static Vec3 aimPoint(LivingEntity e, boolean closest, double multipoint) {
		var box = e.getBoundingBox();
		Vec3 center = box.getCenter();
		if (!closest)
			return center;

		Vec3 eyes = mc.player.getEyePosition();
		double scale = multipoint / 100.0;
		double halfX = box.getXsize() / 2 * scale, halfY = box.getYsize() / 2 * scale, halfZ = box.getZsize() / 2 * scale;

		return new Vec3(
				Mth.clamp(eyes.x, center.x - halfX, center.x + halfX),
				Mth.clamp(eyes.y, center.y - halfY, center.y + halfY),
				Mth.clamp(eyes.z, center.z - halfZ, center.z + halfZ));
	}

	/** Har frame call hota hai. speed 0-10, seconds = pichle frame se time. snap = Blatant. */
	public static void aim(Vec3 point, double hSpeed, double vSpeed, boolean snap, double seconds) {
		float yawDelta = Mth.wrapDegrees(yawTo(point) - mc.player.getYRot());
		float pitchDelta = pitchTo(point) - mc.player.getXRot();

		if (!snap) {
			float maxYaw = (float) (hSpeed * 40.0 * seconds);
			float maxPitch = (float) (vSpeed * 40.0 * seconds);
			yawDelta = Mth.clamp(yawDelta, -maxYaw, maxYaw);
			pitchDelta = Mth.clamp(pitchDelta, -maxPitch, maxPitch);
		}

		mc.player.setYRot(mc.player.getYRot() + yawDelta);
		mc.player.setXRot(Mth.clamp(mc.player.getXRot() + pitchDelta, -90f, 90f));
	}

	public static int enchantLevel(ItemStack stack, ResourceKey<Enchantment> key) {
		for (Holder<Enchantment> entry : stack.getEnchantments().keySet()) {
			if (entry.is(key))
				return stack.getEnchantments().getLevel(entry);
		}
		return 0;
	}

	public static int findHotbar(Item item) {
		for (int i = 0; i < 9; i++) {
			if (mc.player.getInventory().getItem(i).is(item))
				return i;
		}
		return -1;
	}

	public static boolean itemInList(Item item, String list) {
		String path = BuiltInRegistries.ITEM.getKey(item).getPath();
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
		return items.isBlank() || itemInList(mc.player.getMainHandItem().getItem(), items);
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
