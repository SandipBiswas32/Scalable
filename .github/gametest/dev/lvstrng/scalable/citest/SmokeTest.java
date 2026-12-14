package dev.lvstrng.scalable.citest;

import dev.lvstrng.scalable.Scalable;
import dev.lvstrng.scalable.module.Module;
import dev.lvstrng.scalable.module.modules.client.ClickGUI;
import dev.lvstrng.scalable.module.modules.client.SelfDestruct;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.spongepowered.asm.mixin.MixinEnvironment;

/** CI only, never shipped in the jar: open a world, run every module, open the GUI. */
public final class SmokeTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getClientLevel().waitForChunksRender();
			// applies every mixin now, so a wrong target fails the run
			context.runOnClient(mc -> MixinEnvironment.getCurrentEnvironment().audit());
			context.runOnClient(mc -> {
				for (Module m : Scalable.INSTANCE.getModuleManager().getModules()) {
					if (m instanceof ClickGUI || m instanceof SelfDestruct || m.isEnabled())
						continue;
					System.out.println("SMOKE enable " + m.getName());
					m.setEnabled(true);
				}
			});
			world.getServer().runCommand("give @p minecraft:mace");
			world.getServer().runCommand("summon minecraft:zombie ^ ^ ^2 {NoAI:1b}");
			context.waitTicks(100);
			context.takeScreenshot("world");
			context.runOnClient(mc -> {
				for (Module m : Scalable.INSTANCE.getModuleManager().getModules())
					if (m.isEnabled() && !(m instanceof ClickGUI))
						m.setEnabled(false);
				Scalable.INSTANCE.getModuleManager().getModule(ClickGUI.class).setEnabled(true);
			});
			context.waitTicks(60);
			context.takeScreenshot("clickgui");
			System.out.println("SMOKE DONE");
		}
	}
}
