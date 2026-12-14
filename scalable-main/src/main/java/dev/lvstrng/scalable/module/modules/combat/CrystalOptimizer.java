package dev.lvstrng.scalable.module.modules.combat;

import dev.lvstrng.scalable.event.events.PacketSendListener;
import dev.lvstrng.scalable.event.events.TickListener;
import dev.lvstrng.scalable.module.Category;
import dev.lvstrng.scalable.module.Module;
import dev.lvstrng.scalable.utils.EncryptedString;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.hit.EntityHitResult;

/** Echo ke Crystal Optimizer ka port: hit kiya hua crystal client se turant hata deta hai. */
public final class CrystalOptimizer extends Module implements TickListener, PacketSendListener {
	private EndCrystalEntity tracked;

	public CrystalOptimizer() {
		super(EncryptedString.of("Crystal Optimizer"), EncryptedString.of("Optimizes crystal speeds"), -1, Category.COMBAT);
	}

	@Override
	public void onEnable() {
		tracked = null;
		eventManager.add(TickListener.class, this);
		eventManager.add(PacketSendListener.class, this);
		super.onEnable();
	}

	@Override
	public void onDisable() {
		eventManager.remove(TickListener.class, this);
		eventManager.remove(PacketSendListener.class, this);
		tracked = null;
		super.onDisable();
	}

	@Override
	public void onPacketSend(PacketSendEvent event) {
		if (mc.player == null || !(event.packet instanceof PlayerInteractEntityC2SPacket)
				|| !(mc.crosshairTarget instanceof EntityHitResult hit)
				|| !(hit.getEntity() instanceof EndCrystalEntity crystal))
			return;

		StatusEffectInstance weakness = mc.player.getStatusEffect(StatusEffects.WEAKNESS);
		StatusEffectInstance strength = mc.player.getStatusEffect(StatusEffects.STRENGTH);
		var held = mc.player.getMainHandStack();

		if (weakness == null || (strength != null && strength.getAmplifier() > weakness.getAmplifier())
				|| held.isIn(ItemTags.SWORDS) || held.isIn(ItemTags.PICKAXES))
			tracked = crystal;
	}

	@Override
	public void onTick() {
		if (tracked == null)
			return;

		if (!tracked.isRemoved()) {
			tracked.setRemoved(Entity.RemovalReason.KILLED);
			tracked.onRemoved();
		}
		tracked = null;
	}
}
