package dev.lvstrng.scalable.module.modules.combat;

import dev.lvstrng.scalable.event.events.TickListener;
import dev.lvstrng.scalable.mixin.MinecraftClientAccessor;
import dev.lvstrng.scalable.module.Category;
import dev.lvstrng.scalable.module.Module;
import dev.lvstrng.scalable.module.setting.*;
import dev.lvstrng.scalable.utils.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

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
		if (mc.player == null || mc.level == null || mc.gameMode == null || !mc.player.isAlive() || mc.player.isSpectator())
			return;

		fallTicks = !mc.player.onGround() && mc.player.getDeltaMovement().y < 0 ? fallTicks + 1 : 0;

		if (focus != null && (!focus.isAlive() || focus.isRemoved() || focus.level() != mc.level || ++focusTicks > FOCUS_TIMEOUT))
			focus = null;

		if (pause > 0) {
			pause--;
			return;
		}

		if ((mc.gui.screen() != null && !attackInGui.getValue()) || (mc.player.isUsingItem() && !whenUsingHand.getValue()))
			return;

		if (onlyWeapon.getValue() && !holdingWeapon())
			return;

		Entity target = findTarget();
		if (target == null || !allowed(target))
			return;

		if (focusMode.getValue() && focus != null && target != focus)
			return;

		boolean crystal = target instanceof EndCrystal;
		if (!crystal) {
			if (!ignoreShield.getValue() && target instanceof LivingEntity living && CombatUtils.isShielding(living)
					&& !WorldUtils.isAxe(mc.player.getMainHandItem()))
				return;

			if (mc.player.getAttackStrengthScale(0.5f) * 100 < cooldownSample || !timingAllows())
				return;
		}

		if (!crystal && Math.random() * 100 < missChance.getValue()) {
			mc.player.swing(InteractionHand.MAIN_HAND);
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
			sendSprint(ServerboundPlayerCommandPacket.Action.STOP_SPRINTING);

		boolean aimed = mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == target;
		if (simulateClicks.getValue() && aimed && mc.gui.screen() == null && !mc.player.isUsingItem())
			((MinecraftClientAccessor) mc).invokeStartAttack();
		else
			WorldUtils.hitEntity(target, true);

		if (resetSprint)
			sendSprint(ServerboundPlayerCommandPacket.Action.START_SPRINTING);
	}

	private void sendSprint(ServerboundPlayerCommandPacket.Action command) {
		mc.player.connection.send(new ServerboundPlayerCommandPacket(mc.player, command));
	}

	private Entity findTarget() {
		double range = reach.getValue();
		if (range <= 0)
			return mc.hitResult instanceof EntityHitResult hit ? hit.getEntity() : null;

		Vec3 start = mc.player.getEyePosition(1);
		Vec3 look = mc.player.getViewVector(1);
		HitResult block = mc.player.pick(range, 1, false);
		double maxSquared = block.getType() == HitResult.Type.MISS ? range * range : block.getLocation().distanceToSqr(start);
		Vec3 end = start.add(look.scale(range));
		AABB box = mc.player.getBoundingBox().expandTowards(look.scale(range)).inflate(1);

		EntityHitResult hit = ProjectileUtil.getEntityHitResult(mc.player, start, end, box, e -> !e.isSpectator() && e.isPickable(), maxSquared);
		return hit != null ? hit.getEntity() : null;
	}

	private boolean allowed(Entity e) {
		if (e == mc.player || !e.isAlive() || e.isRemoved() || e.isSpectator())
			return false;

		if (e instanceof EndCrystal)
			return crystals.getValue();

		if (antiZombie.getValue() && (e.isInvisible() || (e instanceof Player
				&& mc.getConnection() != null && mc.getConnection().getPlayerInfo(e.getUUID()) == null)))
			return false;

		if (e instanceof Player)
			return players.getValue();
		if (e instanceof ArmorStand)
			return armorStands.getValue();
		if (e instanceof Merchant)
			return villagers.getValue();
		if (e instanceof Enemy)
			return mobs.getValue();
		if (e instanceof Animal)
			return animals.getValue();

		return others.getValue();
	}

	private boolean holdingWeapon() {
		ItemStack stack = mc.player.getMainHandItem();
		return WorldUtils.isWeapon(stack) || stack.is(Items.MACE) || stack.is(Items.TRIDENT)
				|| stack.is(TagKey.create(Registries.ITEM, Identifier.withDefaultNamespace("spears")));
	}

	private boolean canCrit() {
		return !mc.player.onGround() && !mc.player.isPassenger() && !mc.player.onClimbable() && !mc.player.isInWater()
				&& !mc.player.hasEffect(MobEffects.BLINDNESS) && !mc.player.isFallFlying() && !mc.player.getAbilities().flying;
	}

	private boolean timingAllows() {
		if (hitMode.isMode(HitMode.Always))
			return true;

		boolean crit = canCrit() && mc.player.fallDistance > 0 && fallTicks >= critFallTicks.getValueInt();

		if (hitMode.isMode(HitMode.PrioritizeCrits))
			return crit || !canCrit(); // hawa mein ho to girne ka wait

		// SprintHitCrit
		return crit || (mc.player.onGround() && mc.player.isSprinting());
	}

	private void sampleCooldown() {
		cooldownSample = CombatUtils.sample(cooldown.getMinValue(), cooldown.getMaxValue());
	}
}
