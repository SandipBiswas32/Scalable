package dev.lvstrng.scalable.mixin;

import dev.lvstrng.scalable.event.EventManager;
import dev.lvstrng.scalable.event.events.HudListener;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public class InGameHudMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"))
	private void onRenderHud(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
		HudListener.HudEvent event = new HudListener.HudEvent(context, tickCounter.getGameTimeDeltaPartialTick(true));

		EventManager.fire(event);
	}
}
