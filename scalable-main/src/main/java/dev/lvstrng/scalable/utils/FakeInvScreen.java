package dev.lvstrng.scalable.utils;

import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;

public class FakeInvScreen extends InventoryScreen {
	public FakeInvScreen(Player player) {
		super(player);
	}

	@Override
	protected void slotClicked(Slot slot, int slotId, int button, ClickType actionType) {
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent click, boolean doubleClick) {
		return false;
	}
}
