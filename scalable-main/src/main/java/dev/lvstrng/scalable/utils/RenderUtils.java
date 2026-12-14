package dev.lvstrng.scalable.utils;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import static dev.lvstrng.scalable.Scalable.mc;

public final class RenderUtils {
	private static int projectionDepth;

	public static float tickProgress() {
		return mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
	}

	public static float frameDelta() {
		return mc.getDeltaTracker().getGameTimeDeltaTicks();
	}

	public static void unscaledProjection(GuiGraphicsExtractor context) {
		if (projectionDepth++ == 0) {
			float scaleFactor = (float) mc.getWindow().getGuiScale();
			context.pose().pushMatrix();
			context.pose().scale(1.0F / scaleFactor, 1.0F / scaleFactor);
		}
	}

	public static void scaledProjection(GuiGraphicsExtractor context) {
		if (projectionDepth > 0 && --projectionDepth == 0)
			context.pose().popMatrix();
	}
}
