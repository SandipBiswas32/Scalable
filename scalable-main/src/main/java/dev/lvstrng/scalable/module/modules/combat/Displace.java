package dev.lvstrng.scalable.module.modules.combat;

import dev.lvstrng.scalable.event.events.AttackListener;
import dev.lvstrng.scalable.event.events.TickListener;
import dev.lvstrng.scalable.module.Category;
import dev.lvstrng.scalable.module.Module;
import dev.lvstrng.scalable.module.setting.*;
import dev.lvstrng.scalable.utils.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Echo ke Displace ka port: hit se theek pehle server ko alag yaw bhejta hai taaki knockback
 * us taraf jaaye, agle tick asli rotation wapas. (Echo hit ko ek tick delay karta tha.)
 */
public final class Displace extends Module implements TickListener, AttackListener {
	public enum Direction {Left, Right, Back}

	private final ModeSetting<Direction> direction = new ModeSetting<>(EncryptedString.of("Direction"), Direction.Back, Direction.class);
	private final NumberSetting yawOffset = new NumberSetting(EncryptedString.of("Yaw Offset"), 0, 180, 90, 5);
	private final BooleanSetting dynamic = new BooleanSetting(EncryptedString.of("Dynamic"), false)
			.setDescription(EncryptedString.of("Knock toward nearby fire, lava or a drop, else use Direction"));
	private final BooleanSetting knockbackEnchant = new BooleanSetting(EncryptedString.of("Knockback Enchant"), true);

	private boolean restore;

	public Displace() {
		super(EncryptedString.of("Displace"), EncryptedString.of("Redirects the knockback of your hits"), -1, Category.COMBAT);
		addSettings(direction, yawOffset, dynamic, knockbackEnchant);
	}

	@Override
	public void onEnable() {
		restore = false;
		eventManager.add(TickListener.class, this);
		eventManager.add(AttackListener.class, this);
		super.onEnable();
	}

	@Override
	public void onDisable() {
		eventManager.remove(TickListener.class, this);
		eventManager.remove(AttackListener.class, this);
		if (restore && mc.player != null)
			sendLook(mc.player.getYRot());
		restore = false;
		super.onDisable();
	}

	@Override
	public void onTick() {
		if (restore && mc.player != null) {
			sendLook(mc.player.getYRot());
			restore = false;
		}
	}

	@Override
	public void onAttack(AttackEvent event) {
		if (event.isCancelled() || mc.player == null || mc.gui.screen() != null)
			return;

		LivingEntity target = CombatUtils.crosshairTarget(true);
		if (target == null || CombatUtils.isShielding(target) || mc.player.getAttackStrengthScale(0.5f) <= 0.9f
				|| target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) >= 1.0)
			return;

		boolean knockback = mc.player.isSprinting() || (knockbackEnchant.getValue()
				&& CombatUtils.enchantLevel(mc.player.getMainHandItem(), Enchantments.KNOCKBACK) > 0);
		if (!knockback)
			return;

		sendLook(knockbackYaw(target));
		restore = true;
	}

	private void sendLook(float yaw) {
		mc.getConnection().send(new ServerboundMovePlayerPacket.Rot(
				yaw, mc.player.getXRot(), mc.player.onGround(), mc.player.horizontalCollision));
	}

	private float knockbackYaw(LivingEntity target) {
		if (dynamic.getValue()) {
			BlockPos origin = target.blockPosition();
			BlockPos hazard = BlockPos.findClosestMatch(origin, 4, 2, pos -> isHazard(pos, origin.getY())).orElse(null);

			if (hazard != null) {
				Vec3 destination = Vec3.atCenterOf(hazard);
				double x = destination.x - target.getX(), z = destination.z - target.getZ();
				if (x * x + z * z > 0.01)
					return (float) Mth.wrapDegrees(Math.toDegrees(Math.atan2(z, x)) - 90.0);
			}
		}

		float yaw = mc.player.getYRot();
		return Mth.wrapDegrees(switch (direction.getMode()) {
			case Left -> yaw - yawOffset.getValueFloat();
			case Right -> yaw + yawOffset.getValueFloat();
			case Back -> yaw + 180f;
		});
	}

	private boolean isHazard(BlockPos pos, int targetY) {
		return mc.level.getBlockState(pos).is(BlockTags.FIRE)
				|| mc.level.getFluidState(pos).is(FluidTags.LAVA)
				|| targetY - mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > 5;
	}
}
