package dev.lvstrng.scalable.module.modules.combat;

import dev.lvstrng.scalable.event.events.TickListener;
import dev.lvstrng.scalable.mixin.MinecraftClientAccessor;
import dev.lvstrng.scalable.module.Category;
import dev.lvstrng.scalable.module.Module;
import dev.lvstrng.scalable.module.setting.*;
import dev.lvstrng.scalable.utils.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.Merchant;

public final class TriggerBotV3 extends Module implements TickListener {
	public enum HitMode {Always, PrioritizeCrits, SprintHitCrit}

	public enum TimingMode {Cooldown}

	private final BooleanSetting players = new BooleanSetting(EncryptedString.of("Players"), true);
	private final BooleanSetting mobs = new BooleanSetting(EncryptedString.of("Mobs"), true);
	private final BooleanSetting animals = new BooleanSetting(EncryptedString.of("Animals"), true);
	private final BooleanSetting crystals = new BooleanSetting(EncryptedString.of("Crystal"), false);
	private final BooleanSetting villagers = new BooleanSetting(EncryptedString.of("Villagers"), false);
	private final BooleanSetting armorStands = new BooleanSetting(EncryptedString.of("Armor Stands"), false);
	private final BooleanSetting others = new BooleanSetting(EncryptedString.of("Others"), false);
	private final ModeSetting<HitMode> hitMode = new ModeSetting<>(EncryptedString.of("Hit Mode"), HitMode.PrioritizeCrits, HitMode.class);
	private final NumberSetting critFallTicks = new NumberSetting(EncryptedString.of("Crit Fall Ticks"), 0, 6, 1, 1)
			.setDescription(EncryptedString.of("Ticks you must be falling before a crit hit"));
	private final NumberSetting reach = new NumberSetting(EncryptedString.of("Reach"), 0, 6, 0, 0.1)
			.setDescription(EncryptedString.of("0 = default reach"));
	private final NumberSetting missChance = new NumberSetting(EncryptedString.of("Miss Chance"), 0, 100, 20, 1)
			.setDescription(EncryptedString.of("Percent of hits that only swing"));
	private final BooleanSetting whenUsingHand = new BooleanSetting(EncryptedString.of("When Use Hand"), false)
			.setDescription(EncryptedString.of("Also attack while eating, blocking, etc."));
	private final BooleanSetting simulateClicks = new BooleanSetting(EncryptedString.of("Simulate Clicks"), true)
			.setDescription(EncryptedString.of("On: normal click attack. Off: attack sent directly"));
	private final BooleanSetting onlyWeapon = new BooleanSetting(EncryptedString.of("Only Weapon"), true);
	private final BooleanSetting antiZombie = new BooleanSetting(EncryptedString.of("Anti Zombie Bot"), true)
			.setDescription(EncryptedString.of("Skip invisible entities and players missing from the tab list"));
	private final BooleanSetting ignoreShield = new BooleanSetting(EncryptedString.of("Ignore Shield"), false)
			.setDescription(EncryptedString.of("Off: do not hit a raised shield unless you hold an axe"));
	private final BooleanSetting focusMode = new BooleanSetting(EncryptedString.of("Focus Mode"), false)
			.setDescription(EncryptedString.of("Stick to the first target you hit"));
	private final BooleanSetting attackInGui = new BooleanSetting(EncryptedString.of("Attack In Gui"), false);
	private final ModeSetting<TimingMode> mode = new ModeSetting<>(EncryptedString.of("Mode"), TimingMode.Cooldown, TimingMode.class);
	private final MinMaxSetting cooldown = new MinMaxSetting(EncryptedString.of("Cooldown"), 0, 100, 1, 86, 88);

	/** Ticks to wait after a deliberate miss. */
	private static final int MISS_PAUSE = 8;
	/** Focus target is forgotten after this many ticks without a hit. */
	private static final int FOCUS_TIMEOUT = 100;

	private Entity focus;
	private int focusTicks, fallTicks, pause, cooldownSample;

	public TriggerBotV3() {
		super(EncryptedString.of("Trigger Bot V3"), EncryptedString.of("Attacks what you aim at, with crit timing"), -1, Category.COMBAT);
		addSettings(players, mobs, animals, crystals, villagers, armorStands, others, hitMode, critFallTicks, reach, missChance,
				whenUsingHand, simulateClicks, onlyWeapon, antiZombie, ignoreShield, focusMode, attackInGui, mode, cooldown);
	}

	@Override
	public void onEnable() {
		focus = null;
		focusTicks = 0;
		fallTicks = 0;
		pause = 0;
		sampleCooldown();
		eventManager.add(TickListener.class, this);
		super.onEnable();
	}

	@Override
	public void onDisable() {
		eventManager.remove(TickListener.class, this);
		focus = null;
		super.onDisable();
	}

	@Override
	public void onTick() {
		if (mc.player == null || mc.world == null || mc.interactionManager == null || !mc.player.isAlive() || mc.player.isSpectator())
			return;

		fallTicks = !mc.player.isOnGround() && mc.player.getVelocity().y < 0 ? fallTicks + 1 : 0;

		if (focus != null && (!focus.isAlive() || focus.isRemoved() || focus.getEntityWorld() != mc.world || ++focusTicks > FOCUS_TIMEOUT))
			focus = null;

		if (pause > 0) {
			pause--;
			return;
		}

		if ((mc.currentScreen != null && !attackInGui.getValue()) || (mc.player.isUsingItem() && !whenUsingHand.getValue()))
			return;

		if (onlyWeapon.getValue() && !holdingWeapon())
			return;

		Entity target = findTarget();
		if (target == null || !allowed(target))
			return;

		if (focusMode.getValue() && focus != null && target != focus)
			return;

		boolean crystal = target instanceof EndCrystalEntity;
		if (!crystal) {
			if (!ignoreShield.getValue() && target instanceof LivingEntity living && CombatUtils.isShielding(living)
					&& !WorldUtils.isAxe(mc.player.getMainHandStack()))
				return;

			if (mc.player.getAttackCooldownProgress(0.5f) * 100 < cooldownSample || !timingAllows())
				return;
		}

		if (!crystal && Math.random() * 100 < missChance.getValue()) {
			mc.player.swingHand(Hand.MAIN_HAND);
			pause = MISS_PAUSE;
			return;
		}

		attack(target);

		if (focusMode.getValue() && !crystal) {
			focus = target;
			focusTicks = 0;
		}

		// crystal ka cooldown nahi hota, bas har tick spam na ho
		if (crystal)
			pause = 2;

		sampleCooldown();
	}

	private void attack(Entity target) {
		// sprint ke saath crit nahi lagta, isliye hit ke waqt server pe sprint band
		boolean resetSprint = !hitMode.isMode(HitMode.Always) && mc.player.isSprinting() && canCrit() && mc.player.fallDistance > 0;
		if (resetSprint)
			sendSprint(ClientCommandC2SPacket.Mode.STOP_SPRINTING);

		boolean aimed = mc.crosshairTarget instanceof EntityHitResult hit && hit.getEntity() == target;
		if (simulateClicks.getValue() && aimed && mc.currentScreen == null && !mc.player.isUsingItem())
			((MinecraftClientAccessor) mc).invokeDoAttack();
		else
			WorldUtils.hitEntity(target, true);

		if (resetSprint)
			sendSprint(ClientCommandC2SPacket.Mode.START_SPRINTING);
	}

	private void sendSprint(ClientCommandC2SPacket.Mode command) {
		mc.player.networkHandler.sendPacket(new ClientCommandC2SPacket(mc.player, command));
	}

	private Entity findTarget() {
		double range = reach.getValue();
		if (range <= 0)
			return mc.crosshairTarget instanceof EntityHitResult hit ? hit.getEntity() : null;

		Vec3d start = mc.player.getCameraPosVec(1);
		Vec3d look = mc.player.getRotationVec(1);
		HitResult block = mc.player.raycast(range, 1, false);
		double maxSquared = block.getType() == HitResult.Type.MISS ? range * range : block.getPos().squaredDistanceTo(start);
		Vec3d end = start.add(look.multiply(range));
		Box box = mc.player.getBoundingBox().stretch(look.multiply(range)).expand(1);

		EntityHitResult hit = ProjectileUtil.raycast(mc.player, start, end, box, e -> !e.isSpectator() && e.canHit(), maxSquared);
		return hit != null ? hit.getEntity() : null;
	}

	private boolean allowed(Entity e) {
		if (e == mc.player || !e.isAlive() || e.isRemoved() || e.isSpectator())
			return false;

		if (e instanceof EndCrystalEntity)
			return crystals.getValue();

		if (antiZombie.getValue() && (e.isInvisible() || (e instanceof PlayerEntity
				&& mc.getNetworkHandler() != null && mc.getNetworkHandler().getPlayerListEntry(e.getUuid()) == null)))
			return false;

		if (e instanceof PlayerEntity)
			return players.getValue();
		if (e instanceof ArmorStandEntity)
			return armorStands.getValue();
		if (e instanceof Merchant)
			return villagers.getValue();
		if (e instanceof Monster)
			return mobs.getValue();
		if (e instanceof AnimalEntity)
			return animals.getValue();

		return others.getValue();
	}

	private boolean holdingWeapon() {
		ItemStack stack = mc.player.getMainHandStack();
		return WorldUtils.isWeapon(stack) || stack.isOf(Items.MACE) || stack.isOf(Items.TRIDENT)
				|| stack.isIn(TagKey.of(RegistryKeys.ITEM, Identifier.ofVanilla("spears")));
	}

	private boolean canCrit() {
		return !mc.player.isOnGround() && !mc.player.hasVehicle() && !mc.player.isClimbing() && !mc.player.isTouchingWater()
				&& !mc.player.hasStatusEffect(StatusEffects.BLINDNESS) && !mc.player.isGliding() && !mc.player.getAbilities().flying;
	}

	private boolean timingAllows() {
		if (hitMode.isMode(HitMode.Always))
			return true;

		boolean crit = canCrit() && mc.player.fallDistance > 0 && fallTicks >= critFallTicks.getValueInt();

		if (hitMode.isMode(HitMode.PrioritizeCrits))
			return crit || !canCrit(); // hawa mein ho to girne ka wait

		// SprintHitCrit
		return crit || (mc.player.isOnGround() && mc.player.isSprinting());
	}

	private void sampleCooldown() {
		cooldownSample = CombatUtils.sample(cooldown.getMinValue(), cooldown.getMaxValue());
	}
}
