package dev.lvstrng.scalable.module.modules.combat;

import dev.lvstrng.scalable.event.events.PacketSendListener;
import dev.lvstrng.scalable.event.events.TickListener;
import dev.lvstrng.scalable.module.Category;
import dev.lvstrng.scalable.module.Module;
import dev.lvstrng.scalable.utils.EncryptedString;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.phys.EntityHitResult;

/** Echo ke Crystal Optimizer ka port: hit kiya hua crystal client se turant hata deta hai. */
public final class CrystalOptimizer extends Module implements TickListener, PacketSendListener {
	private EndCrystal tracked;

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
		if (mc.player == null || !(event.packet instanceof ServerboundInteractPacket)
				|| !(mc.hitResult instanceof EntityHitResult hit)
				|| !(hit.getEntity() instanceof EndCrystal crystal))
			return;

		MobEffectInstance weakness = mc.player.getEffect(MobEffects.WEAKNESS);
		MobEffectInstance strength = mc.player.getEffect(MobEffects.STRENGTH);
		var held = mc.player.getMainHandItem();

		if (weakness == null || (strength != null && strength.getAmplifier() > weakness.getAmplifier())
				|| held.is(ItemTags.SWORDS) || held.is(ItemTags.PICKAXES))
			tracked = crystal;
	}

	@Override
	public void onTick() {
		if (tracked == null)
			return;

		if (!tracked.isRemoved()) {
			tracked.setRemoved(Entity.RemovalReason.KILLED);
			tracked.onClientRemoval();
		}
		tracked = null;
	}
}
