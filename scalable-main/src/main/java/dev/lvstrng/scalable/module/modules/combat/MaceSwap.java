package dev.lvstrng.scalable.module.modules.combat;

import dev.lvstrng.scalable.event.events.AttackListener;
import dev.lvstrng.scalable.event.events.TickListener;
import dev.lvstrng.scalable.module.Category;
import dev.lvstrng.scalable.module.Module;
import dev.lvstrng.scalable.module.setting.*;
import dev.lvstrng.scalable.utils.*;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

/** Echo ke Mace Swap ka port. */
public final class MaceSwap extends Module implements TickListener, AttackListener {
	public enum ReturnTo {Original, Slot, Item}

	private final MinMaxSetting delay = new MinMaxSetting(EncryptedString.of("Delay"), 0, 20, 1, 1, 1)
			.setDescription(EncryptedString.of("Ticks before swapping back"));
	private final BooleanSetting breach = new BooleanSetting(EncryptedString.of("Breach"), true);
	private final MinMaxSetting breachFall = new MinMaxSetting(EncryptedString.of("Breach Fall"), 0, 20, 0.5, 1.5, 7);
	private final BooleanSetting windBurst = new BooleanSetting(EncryptedString.of("Wind Burst"), true);
	private final MinMaxSetting windBurstFall = new MinMaxSetting(EncryptedString.of("Wind Burst Fall"), 0, 20, 0.5, 1.5, 20);
	private final BooleanSetting density = new BooleanSetting(EncryptedString.of("Density"), true);
	private final MinMaxSetting densityFall = new MinMaxSetting(EncryptedString.of("Density Fall"), 0, 20, 0.5, 1.5, 20);
	private final BooleanSetting fallback = new BooleanSetting(EncryptedString.of("Fallback"), false)
			.setDescription(EncryptedString.of("Use any mace if no entry above matches"));
	private final ModeSetting<ReturnTo> returnTo = new ModeSetting<>(EncryptedString.of("Return To"), ReturnTo.Original, ReturnTo.class);
	private final StringSetting returnSlots = new StringSetting(EncryptedString.of("Return Slots"), "");
	private final StringSetting returnItems = new StringSetting(EncryptedString.of("Return Items"), "");
	private final StringSetting itemWhitelist = new StringSetting(EncryptedString.of("Item Whitelist"), "");
	private final StringSetting hotbarWhitelist = new StringSetting(EncryptedString.of("Hotbar Whitelist"), "");

	private int previousSlot = -1, returnClock;

	public MaceSwap() {
		super(EncryptedString.of("Mace Swap"), EncryptedString.of("Swaps to mace for attacks"), -1, Category.COMBAT);
		addSettings(delay, breach, breachFall, windBurst, windBurstFall, density, densityFall, fallback,
				returnTo, returnSlots, returnItems, itemWhitelist, hotbarWhitelist);
	}

	@Override
	public void onEnable() {
		previousSlot = -1;
		eventManager.add(TickListener.class, this);
		eventManager.add(AttackListener.class, this);
		super.onEnable();
	}

	@Override
	public void onDisable() {
		eventManager.remove(TickListener.class, this);
		eventManager.remove(AttackListener.class, this);
		if (mc.player != null)
			swapBack();
		super.onDisable();
	}

	@Override
	public void onTick() {
		if (mc.player == null)
			return;

		if (previousSlot != -1 && returnClock-- <= 0)
			swapBack();
	}

	@Override
	public void onAttack(AttackEvent event) {
		if (event.isCancelled() || mc.player == null || mc.gui.screen() != null)
			return;

		LivingEntity target = CombatUtils.crosshairTarget(true);
		if (target != null && canSwap(target))
			swapTo(findMace());
	}

	/** Auto Mace bhi yahi poochta hai. */
	public boolean canSwap(LivingEntity target) {
		if (previousSlot != -1 || CombatUtils.isShielding(target)
				|| !CombatUtils.heldItemAllowed(itemWhitelist.getValue())
				|| !CombatUtils.slotAllowed(hotbarWhitelist.getValue()))
			return false;

		int slot = findMace();
		return slot != -1 && slot != mc.player.getInventory().getSelectedSlot();
	}

	private boolean swapTo(int slot) {
		if (slot == -1 || slot == mc.player.getInventory().getSelectedSlot())
			return false;

		previousSlot = mc.player.getInventory().getSelectedSlot();
		returnClock = CombatUtils.sample(delay.getMinValue(), delay.getMaxValue());
		InventoryUtils.setInvSlot(slot);
		return true;
	}

	private void swapBack() {
		if (previousSlot == -1)
			return;

		int slot = previousSlot;
		if (returnTo.isMode(ReturnTo.Slot)) {
			List<Integer> slots = CombatUtils.parseSlots(returnSlots.getValue());
			if (!slots.isEmpty())
				slot = slots.get(ThreadLocalRandom.current().nextInt(slots.size()));
		} else if (returnTo.isMode(ReturnTo.Item)) {
			for (int i = 0; i < 9; i++) {
				if (CombatUtils.itemInList(mc.player.getInventory().getItem(i).getItem(), returnItems.getValue())) {
					slot = i;
					break;
				}
			}
		}

		previousSlot = -1;
		InventoryUtils.setInvSlot(slot);
	}

	/** Priority: Breach, Wind Burst, Density, Fallback (Echo ka default order). */
	private int findMace() {
		double fall = mc.player.fallDistance;
		int slot = -1;

		if (breach.getValue() && inRange(fall, breachFall))
			slot = bestMace(Enchantments.BREACH);
		if (slot == -1 && windBurst.getValue() && inRange(fall, windBurstFall))
			slot = bestMace(Enchantments.WIND_BURST);
		if (slot == -1 && density.getValue() && inRange(fall, densityFall))
			slot = bestMace(Enchantments.DENSITY);
		if (slot == -1 && fallback.getValue())
			slot = CombatUtils.findHotbar(Items.MACE);

		return slot;
	}

	private static boolean inRange(double value, MinMaxSetting range) {
		return value >= range.getMinValue() && value <= range.getMaxValue();
	}

	private int bestMace(ResourceKey<Enchantment> enchantment) {
		int best = -1, bestLevel = 0;
		for (int i = 0; i < 9; i++) {
			ItemStack stack = mc.player.getInventory().getItem(i);
			if (!stack.is(Items.MACE))
				continue;

			int level = CombatUtils.enchantLevel(stack, enchantment);
			if (level > bestLevel) {
				best = i;
				bestLevel = level;
			}
		}
		return best;
	}
}
