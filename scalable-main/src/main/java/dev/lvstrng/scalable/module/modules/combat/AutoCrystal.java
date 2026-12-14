package dev.lvstrng.scalable.module.modules.combat;

import dev.lvstrng.scalable.event.events.ItemUseListener;
import dev.lvstrng.scalable.event.events.TickListener;
import dev.lvstrng.scalable.module.Category;
import dev.lvstrng.scalable.module.Module;
import dev.lvstrng.scalable.module.setting.*;
import dev.lvstrng.scalable.utils.*;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Echo ke Auto Crystal ka port. Right click (use) daba ke rakho. */
public final class AutoCrystal extends Module implements TickListener, ItemUseListener {
	public enum ReturnTo {Original, Slot, Item}

	private final MinMaxSetting placeDelay = new MinMaxSetting(EncryptedString.of("Place Delay"), 0, 20, 1, 1, 1);
	private final MinMaxSetting breakDelay = new MinMaxSetting(EncryptedString.of("Break Delay"), 0, 20, 1, 1, 1);
	private final NumberSetting failChance = new NumberSetting(EncryptedString.of("Fail Chance"), 0, 100, 0, 1);
	private final BooleanSetting stopOnKill = new BooleanSetting(EncryptedString.of("Stop on kill"), false);
	private final BooleanSetting placeObsidian = new BooleanSetting(EncryptedString.of("Place Obsidian"), false)
			.setDescription(EncryptedString.of("Places obsidian first, then crystals"));
	private final MinMaxSetting switchDelay = new MinMaxSetting(EncryptedString.of("Switch Delay"), 0, 10, 1, 1, 1);
	private final MinMaxSetting obsidianDelay = new MinMaxSetting(EncryptedString.of("Place Obsidian Delay"), 0, 10, 1, 1, 1);
	private final BooleanSetting switchBack = new BooleanSetting(EncryptedString.of("Switch Back"), true);
	private final ModeSetting<ReturnTo> returnTo = new ModeSetting<>(EncryptedString.of("Return To"), ReturnTo.Original, ReturnTo.class);
	private final StringSetting returnSlots = new StringSetting(EncryptedString.of("Return Slots"), "");
	private final StringSetting returnItems = new StringSetting(EncryptedString.of("Return Items"), "");
	private final StringSetting itemWhitelist = new StringSetting(EncryptedString.of("Item Whitelist"), "end_crystal")
			.setDescription(EncryptedString.of("Held items that start the obsidian sequence"));
	private final StringSetting hotbarWhitelist = new StringSetting(EncryptedString.of("Hotbar Whitelist"), "");

	private enum Stage {NONE, OBSIDIAN, CRYSTAL}

	private Stage stage = Stage.NONE;
	private int placeWait, breakWait, stageWait, originalSlot = -1;

	public AutoCrystal() {
		super(EncryptedString.of("Auto Crystal"), EncryptedString.of("Automatically places and detonates crystals"), -1, Category.COMBAT);
		addSettings(placeDelay, breakDelay, failChance, stopOnKill, placeObsidian, switchDelay, obsidianDelay, switchBack,
				returnTo, returnSlots, returnItems, itemWhitelist, hotbarWhitelist);
	}

	@Override
	public void onEnable() {
		stage = Stage.NONE;
		originalSlot = -1;
		placeWait = breakWait = stageWait = 0;
		eventManager.add(TickListener.class, this);
		eventManager.add(ItemUseListener.class, this);
		super.onEnable();
	}

	@Override
	public void onDisable() {
		eventManager.remove(TickListener.class, this);
		eventManager.remove(ItemUseListener.class, this);
		if (mc.player != null)
			finishSequence();
		super.onDisable();
	}

	@Override
	public void onTick() {
		if (mc.player == null || mc.world == null || mc.currentScreen != null)
			return;

		if (placeWait > 0) placeWait--;
		if (breakWait > 0) breakWait--;
		if (stageWait > 0) stageWait--;

		if (!mc.options.useKey.isPressed()) {
			finishSequence();
			return;
		}

		if (stopOnKill.getValue() && WorldUtils.isDeadBodyNearby())
			return;

		if (mc.crosshairTarget instanceof EntityHitResult hit && hit.getEntity() instanceof EndCrystalEntity crystal) {
			if (breakWait == 0 && holdsCrystal() && !crystal.isRemoved()) {
				if (!fails())
					WorldUtils.hitEntity(crystal, true);
				breakWait = CombatUtils.sample(breakDelay.getMinValue(), breakDelay.getMaxValue());
			}
			return;
		}

		if (!(mc.crosshairTarget instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK)
			return;

		BlockPos pos = hit.getBlockPos();
		BlockState state = mc.world.getBlockState(pos);
		if (state.isOf(Blocks.RESPAWN_ANCHOR))
			return;

		if (stage == Stage.OBSIDIAN)
			placeObsidianStage(hit, state);
		else if (isBase(state))
			placeCrystal(hit, pos);
		else if (stage == Stage.NONE)
			tryStartSequence(hit, state);
	}

	private void tryStartSequence(BlockHitResult hit, BlockState state) {
		if (!placeObsidian.getValue() || state.isAir()
				|| !CombatUtils.heldItemAllowed(itemWhitelist.getValue())
				|| !CombatUtils.slotAllowed(hotbarWhitelist.getValue())
				|| CombatUtils.findHotbar(Items.END_CRYSTAL) == -1 || CombatUtils.findHotbar(Items.OBSIDIAN) == -1)
			return;

		BlockPos placement = state.isReplaceable() ? hit.getBlockPos() : hit.getBlockPos().offset(hit.getSide());
		if (!mc.world.getBlockState(placement).isReplaceable())
			return;

		originalSlot = mc.player.getInventory().getSelectedSlot();
		stage = Stage.OBSIDIAN;
		stageWait = CombatUtils.sample(switchDelay.getMinValue(), switchDelay.getMaxValue());
	}

	private void placeObsidianStage(BlockHitResult hit, BlockState state) {
		if (stageWait > 0)
			return;

		if (isBase(state)) {
			int crystal = CombatUtils.findHotbar(Items.END_CRYSTAL);
			if (crystal != -1)
				InventoryUtils.setInvSlot(crystal);
			stage = Stage.CRYSTAL;
			placeWait = CombatUtils.sample(switchDelay.getMinValue(), switchDelay.getMaxValue());
			return;
		}

		int obsidian = CombatUtils.findHotbar(Items.OBSIDIAN);
		if (obsidian == -1)
			return;

		if (mc.player.getInventory().getSelectedSlot() != obsidian)
			InventoryUtils.setInvSlot(obsidian);
		else
			WorldUtils.placeBlock(hit, true);

		stageWait = CombatUtils.sample(obsidianDelay.getMinValue(), obsidianDelay.getMaxValue());
	}

	private void placeCrystal(BlockHitResult hit, BlockPos pos) {
		if (placeWait > 0 || !holdsCrystal() || !CrystalUtils.canPlaceCrystalClient(pos))
			return;

		if (!fails()) {
			Hand hand = mc.player.getMainHandStack().isOf(Items.END_CRYSTAL) ? Hand.MAIN_HAND : Hand.OFF_HAND;
			if (mc.interactionManager.interactBlock(mc.player, hand, hit).isAccepted())
				mc.player.swingHand(hand);
		}
		placeWait = CombatUtils.sample(placeDelay.getMinValue(), placeDelay.getMaxValue());
	}

	private void finishSequence() {
		if (stage != Stage.NONE && switchBack.getValue()) {
			int slot = originalSlot;

			if (returnTo.isMode(ReturnTo.Slot)) {
				List<Integer> slots = CombatUtils.parseSlots(returnSlots.getValue());
				if (!slots.isEmpty())
					slot = slots.get(ThreadLocalRandom.current().nextInt(slots.size()));
			} else if (returnTo.isMode(ReturnTo.Item)) {
				for (int i = 0; i < 9; i++) {
					if (CombatUtils.itemInList(mc.player.getInventory().getStack(i).getItem(), returnItems.getValue())) {
						slot = i;
						break;
					}
				}
			}

			if (slot != -1)
				InventoryUtils.setInvSlot(slot);
		}

		stage = Stage.NONE;
		originalSlot = -1;
	}

	/** Vanilla right click ko roko jab module khud place kar raha ho (double place na ho). */
	@Override
	public void onItemUse(ItemUseEvent event) {
		if (mc.player == null || mc.world == null)
			return;

		if (stage == Stage.OBSIDIAN || (holdsCrystal() && mc.crosshairTarget instanceof BlockHitResult hit
				&& hit.getType() == HitResult.Type.BLOCK && isBase(mc.world.getBlockState(hit.getBlockPos()))))
			event.cancel();
	}

	private boolean holdsCrystal() {
		return mc.player.getMainHandStack().isOf(Items.END_CRYSTAL) || mc.player.getOffHandStack().isOf(Items.END_CRYSTAL);
	}

	private boolean fails() {
		return ThreadLocalRandom.current().nextDouble() * 100.0 < failChance.getValue();
	}

	private static boolean isBase(BlockState state) {
		return state.isOf(Blocks.OBSIDIAN) || state.isOf(Blocks.BEDROCK);
	}
}
