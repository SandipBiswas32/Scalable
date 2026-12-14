package dev.lvstrng.scalable.module;

import dev.lvstrng.scalable.Scalable;
import dev.lvstrng.scalable.event.events.ButtonListener;
import dev.lvstrng.scalable.module.modules.client.ClickGUI;
import dev.lvstrng.scalable.module.modules.client.SelfDestruct;
import dev.lvstrng.scalable.module.modules.combat.*;
import dev.lvstrng.scalable.module.setting.KeybindSetting;
import dev.lvstrng.scalable.utils.EncryptedString;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public final class ModuleManager implements ButtonListener {
	private final List<Module> modules = new ArrayList<>();

	public ModuleManager() {
		addModules();
		addKeybinds();
	}

	public void addModules() {
		//Combat
		add(new AimAssist());
		add(new AutoInventoryTotem());
		add(new TriggerBot());
		add(new HoverTotem());
		add(new ShieldDisabler());
		add(new ShieldBreakerV2());
		add(new TotemOffhand());

		//Client
		add(new ClickGUI());
		add(new SelfDestruct());

		//Echo ports (end mein, taaki purani saved config ke index na badlein)
		add(new AutoMace());
		add(new MaceSwap());
		add(new TriggerBotV2());
		add(new AimAssistV2());
		add(new Displace());
		add(new AutoCrystal());
		add(new CrystalOptimizer());
		add(new StunSlam());
		add(new TriggerBotV3());
	}

	public List<Module> getEnabledModules() {
		return modules.stream()
				.filter(Module::isEnabled)
				.toList();
	}


	public List<Module> getModules() {
		return modules;
	}

	public void addKeybinds() {
		Scalable.INSTANCE.getEventManager().add(ButtonListener.class, this);

		for (Module module : modules)
			module.addSetting(new KeybindSetting(EncryptedString.of("Keybind"), module.getKey(), true).setDescription(EncryptedString.of("Key to enabled the module")));
	}

	public List<Module> getModulesInCategory(Category category) {
		return modules.stream()
				.filter(module -> module.getCategory() == category)
				.toList();
	}

	@SuppressWarnings("unchecked")
	public <T extends Module> T getModule(Class<T> moduleClass) {
		return (T) modules.stream()
				.filter(moduleClass::isInstance)
				.findFirst()
				.orElse(null);
	}

	public void add(Module module) {
		modules.add(module);
	}

	@Override
	public void onButtonPress(ButtonEvent event) {
		if(!SelfDestruct.destruct) {
			modules.forEach(module -> {
				if(module.getKey() == event.button && event.action == GLFW.GLFW_PRESS)
					module.toggle();
			});
		}
	}
}
