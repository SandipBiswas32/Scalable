package dev.lvstrng.scalable.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.lvstrng.scalable.event.EventManager;
import dev.lvstrng.scalable.event.events.GameRenderListener;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Inject(method = "renderLevel", at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V", args = "ldc=hand"))
	private void onWorldRender(DeltaTracker tickCounter, CallbackInfo ci) {
		PoseStack matrixStack = new PoseStack();
		EventManager.fire(new GameRenderListener.GameRenderEvent(matrixStack, tickCounter.getGameTimeDeltaPartialTick(true)));
	}

}
