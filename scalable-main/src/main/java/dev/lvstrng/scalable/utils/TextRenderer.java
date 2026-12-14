package dev.lvstrng.scalable.utils;

import dev.lvstrng.scalable.font.Fonts;
import dev.lvstrng.scalable.module.modules.client.ClickGUI;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2fStack;

import static dev.lvstrng.scalable.Scalable.mc;


public final class TextRenderer {

	public static void drawString(CharSequence string, GuiGraphicsExtractor context, int x, int y, int color) {
		boolean custom = ClickGUI.customFont.getValue();
		if (custom)
			Fonts.QUICKSAND.drawString(context, string, x, y - 8, color);
		else drawMinecraftText(string, context, x, y, color);
	}

	public static int getWidth(CharSequence string) {
		boolean custom = ClickGUI.customFont.getValue();
		if (custom)
			return Fonts.QUICKSAND.getStringWidth(string);
		else return mc.font.width(string.toString()) * 2;
	}

	public static void drawCenteredString(CharSequence string, GuiGraphicsExtractor context, int x, int y, int color) {
		boolean custom = ClickGUI.customFont.getValue();
		if (custom)
			Fonts.QUICKSAND.drawString(context, string, (x - (Fonts.QUICKSAND.getStringWidth(string) / 2)), y - 8, color);
		else drawCenteredMinecraftText(string, context, x, y, color);
	}

	public static void drawLargeString(CharSequence string, GuiGraphicsExtractor context, int x, int y, int color) {
		boolean custom = ClickGUI.customFont.getValue();
		if (custom) {
			Matrix3x2fStack matrices = context.pose();
			matrices.pushMatrix();

			matrices.scale(1.4f, 1.4f);
			Fonts.QUICKSAND.drawString(context, string, x, y - 8, color);

			matrices.popMatrix();
		} else
			drawLargerMinecraftText(string, context, x, y, color);
	}

	public static void drawMinecraftText(CharSequence string, GuiGraphicsExtractor context, int x, int y, int color) {
		Matrix3x2fStack matrices = context.pose();
		matrices.pushMatrix();

		matrices.scale(2f, 2f);
		context.drawString(mc.font, string.toString(), x / 2, y / 2, color, false);

		matrices.popMatrix();
	}

	public static void drawLargerMinecraftText(CharSequence string, GuiGraphicsExtractor context, int x, int y, int color) {
		Matrix3x2fStack matrices = context.pose();
		matrices.pushMatrix();

		matrices.scale(3f, 3f);
		context.drawString(mc.font, string.toString(), x / 3, y / 3, color, false);

		matrices.popMatrix();
	}

	public static void drawCenteredMinecraftText(CharSequence string, GuiGraphicsExtractor context, int x, int y, int color) {
		Matrix3x2fStack matrices = context.pose();
		matrices.pushMatrix();

		matrices.scale(2f, 2f);
		context.drawString(mc.font, string.toString(), (x / 2) - (mc.font.width(string.toString()) / 2), y / 2, color, false);

		matrices.popMatrix();
	}
}
