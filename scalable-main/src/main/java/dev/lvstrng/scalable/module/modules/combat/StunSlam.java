/*
 * Ported from ClickCrystals "stun-slam".
 * MIT License, Copyright (c) 2023 ImproperIssues
 * https://github.com/clickcrystals-development/ClickCrystals
 */
package dev.lvstrng.scalable.module.modules.combat;

import dev.lvstrng.scalable.event.events.PacketSendListener;
import dev.lvstrng.scalable.event.events.TickListener;
import dev.lvstrng.scalable.module.Category;
import dev.lvstrng.scalable.module.Module;
import dev.lvstrng.scalable.module.setting.BooleanSetting;
import dev.lvstrng.scalable.module.setting.NumberSetting;
import dev.lvstrng.scalable.utils.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Axe hit on a shield, then mace hit, then back to the axe. */
public final class StunSlam extends Module implements TickListener, PacketSendListener {
	private final BooleanSetting requireDensity = new BooleanSetting(EncryptedString.of("Require Density"), true)
			.setDescription(EncryptedString.of("Only use a mace with Density"));
	private final BooleanSetting onlyOnShield = new BooleanSetting(EncryptedString.of("Only On Shield"), true)
			.setDescription(EncryptedString.of("Only if the target is blocking with a shield"));
	private final NumberSetting swapDelay = new NumberSetting(EncryptedString.of("Swap Delay"), 1, 20, 2, 1)
			.setDescription(EncryptedString.of("Ticks from the axe hit to the mace swap"));
	private final NumberSetting hitDelay = new NumberSetting(EncryptedString.of("Hit Delay"), 0, 20, 1, 1)
			.setDescription(EncryptedString.of("Ticks from the swap to the mace hit"));
	private final BooleanSetting switchBack = new BooleanSetting(EncryptedString.of("Auto Switch Back"), true);
	private final NumberSetting switchBackDelay = new NumberSetting(EncryptedString.of("Swap Back Delay"), 0, 20, 2, 1);

	private final BooleanSetting aimCheck = new BooleanSetting(EncryptedString.of("Aim Check"), false)
			.setDescription(EncryptedString.of("On: mace hit only if the crosshair is still on the target. Off: in reach is enough"));
	private final BooleanSetting debug = new BooleanSetting(EncryptedString.of("Debug"), false)
			.setDescription(EncryptedString.of("Shows in chat what the combo is doing (only you see it)"));

	private enum Stage {IDLE, SWAP, HIT, BACK}

	private Stage stage = Stage.IDLE;
	private LivingEntity target;
	private int axeSlot, maceSlot, actAt;

	public StunSlam() {
		super(EncryptedString.of("Stun Slam"), EncryptedString.of("Axe breaks the shield, mace follows"), -1, Category.COMBAT);
		addSettings(requireDensity, onlyOnShield, swapDelay, hitDelay, switchBack, switchBackDelay, aimCheck, debug);
	}

	@Override
	public void onEnable() {
		reset();
		eventManager.add(TickListener.class, this);
		eventManager.add(PacketSendListener.class, this);
		super.onEnable();
	}

	@Override
	public void onDisable() {
		eventManager.remove(TickListener.class, this);
		eventManager.remove(PacketSendListener.class, this);
		if (mc.player != null && (stage == Stage.HIT || stage == Stage.BACK))
			restoreAxe();
		reset();
		super.onDisable();
	}

	/** Every attack sends this packet: your own click, Trigger Bot, Shield Breaker, etc. */
	@Override
	public void onPacketSend(PacketSendEvent event) {
		if (stage != Stage.IDLE || event.isCancelled() || mc.player == null || mc.screen != null
				|| !(event.packet instanceof ServerboundInteractPacket packet) || !isAttack(packet))
			return;

		if (!WorldUtils.isAxe(mc.player.getMainHandItem())
				|| !(mc.hitResult instanceof EntityHitResult hit)
				|| !(hit.getEntity() instanceof LivingEntity living) || !living.isAlive())
			return;

		if (onlyOnShield.getValue() && !CombatUtils.isShielding(living)) {
			log("skip: target shield se block nahi kar raha");
			return;
		}

		int mace = findMace();
		if (mace == -1) {
			log(requireDensity.getValue() ? "skip: hotbar mein Density wala mace nahi" : "skip: hotbar mein mace nahi");
			return;
		}

		target = living;
		axeSlot = mc.player.getInventory().getSelectedSlot();
		maceSlot = mace;
		actAt = mc.player.tickCount + swapDelay.getValueInt();
		stage = Stage.SWAP;
		log("1. axe hit pakda");
	}

	@Override
	public void onTick() {
		if (stage == Stage.IDLE)
			return;

		// respawn / world change: player.age starts again
		if (mc.player == null || !mc.player.isAlive() || actAt - mc.player.tickCount > 40) {
			reset();
			return;
		}

		if (mc.player.tickCount < actAt)
			return;

		if (stage == Stage.SWAP) {
			if (mc.screen != null || !target.isAlive()) {
				reset();
				return;
			}

			InventoryUtils.setInvSlot(maceSlot);
			log("2. mace pe swap");
			stage = Stage.HIT;
			actAt = mc.player.tickCount + hitDelay.getValueInt();

			if (hitDelay.getValueInt() > 0)
				return;
		}

		if (stage == Stage.HIT) {
			hitWithMace();

			if (!switchBack.getValue()) {
				reset();
				return;
			}

			stage = Stage.BACK;
			actAt = mc.player.tickCount + switchBackDelay.getValueInt();

			if (switchBackDelay.getValueInt() > 0)
				return;
		}

		restoreAxe();
		reset();
	}

	private void hitWithMace() {
		if (mc.screen != null || !target.isAlive() || target.isRemoved()) {
			log("3. hit cancel: menu khula ya target mar gaya");
			return;
		}

		if (!mc.player.getInventory().getItem(maceSlot).is(Items.MACE)) {
			log("3. hit cancel: mace slot se hat gaya");
			return;
		}

		if (aimCheck.getValue()) {
			if (!(mc.hitResult instanceof EntityHitResult hit) || hit.getEntity() != target) {
				log("3. hit cancel: crosshair target pe nahi");
				return;
			}
		} else {
			double reach = mc.player.entityInteractionRange();
			if (target.getBoundingBox().distanceToSqr(mc.player.getEyePosition()) > reach * reach) {
				log("3. hit cancel: target reach se bahar");
				return;
			}
		}

		// another module may have changed the slot in between
		InventoryUtils.setInvSlot(maceSlot);
		// direct hit, so no doAttack listener can cancel it
		WorldUtils.hitEntity(target, true);
		log("3. mace hit bheja");
	}

	private void log(String message) {
		if (debug.getValue() && mc.player != null)
			mc.player.displayClientMessage(Component.literal("[StunSlam] " + message), false);
	}

	private void restoreAxe() {
		// if you already scrolled to something else, leave it
		if (mc.player.getInventory().getSelectedSlot() == maceSlot)
			InventoryUtils.setInvSlot(axeSlot);
	}

	private void reset() {
		stage = Stage.IDLE;
		target = null;
	}

	private int findMace() {
		for (int i = 0; i < 9; i++) {
			ItemStack stack = mc.player.getInventory().getItem(i);
			if (stack.is(Items.MACE)
					&& (!requireDensity.getValue() || CombatUtils.enchantLevel(stack, Enchantments.DENSITY) > 0))
				return i;
		}
		return -1;
	}

	private static boolean isAttack(ServerboundInteractPacket packet) {
		boolean[] attack = {false};
		packet.dispatch(new ServerboundInteractPacket.Handler() {
			@Override
			public void onInteraction(InteractionHand hand) {
			}

			@Override
			public void onInteraction(InteractionHand hand, Vec3 pos) {
			}

			@Override
			public void onAttack() {
				attack[0] = true;
			}
		});
		return attack[0];
	}
}
