package com.coatt.tascade.modifier;

import com.coatt.tascade.Colors;
import com.coatt.tascade.Main;
import com.coatt.tascade.integration.RunGoals;
import com.coatt.tascade.mixin.access.DebugRendererAccessor;
import com.coatt.tascade.network.RunState;
import com.coatt.tascade.replay.play.ReplayPlayer;
import com.coatt.tascade.replay.record.DeathResets;
import com.coatt.tascade.world.WorldSeeds;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.ElytraItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ShieldItem;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.registry.RegistryKey;
import net.minecraft.world.World;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class ModifierEffects {
  public static final String FRAGILE = "fragile";
  public static final String KEEP_INVENTORY = "keep_inventory";
  public static final String NO_JUMP = "no_jump";
  public static final String FLAMMABLE = "flammable";
  public static final String BUBBLE = "bubble";
  public static final String CURSED = "cursed";
  public static final String NO_F3 = "no_f3";
  public static final String ONE_LEGGED = "one_legged";
  public static final String EASY_MODE = "easy_mode";
  public static final String SMALL_POCKETS = "small_pockets";
  public static final String DELUSIONAL = "delusional";
  public static final String BRITTLE = "brittle";
  public static final String SLIPPERY = "slippery";
  public static final String CAGED = "caged";
  public static final String LIGHT_SLEEPER = "light_sleeper";
  public static final String MAGNET = "magnet";
  public static final String SECOND_WIND = "second_wind";

  private static final int BRITTLE_WEAR = 4;
  private static final float ICE_SLIPPERINESS = 0.98F;
  private static final double MAGNET_REACH = 6;
  private static final double MAGNET_MIN_SPEED = 0.1;
  private static final double MAGNET_MAX_SPEED = 0.45;
  private static final int SECOND_WIND_TICKS = 60;

  private static final int POCKET_SLOTS = 9;
  private static final int MAIN_END = 36;

  public static final int DELUSIONAL_HEALTH = 4;
  public static final int DELUSIONAL_FOOD = 4;

  private static final double FRAGILE_MAX_HEALTH = 10;
  private static final UUID FRAGILE_MODIFIER = UUID.fromString("5e1f0c9a-7a0b-4d4e-9c39-3f1b6f2a7d10");

  private static final long BUBBLE_EVERY_MS = 16_000;
  private static final long BUBBLE_FOR_MS = 8_000;
  private static final long CURSED_EVERY_MS = 15_000;
  private static final long CURSED_FOR_MS = 10_000;

  // listed explicitly so the order (and which cycle gets which effect) can't shift
  private static final StatusEffect[] CURSED_POOL = {
      StatusEffects.SPEED, StatusEffects.SLOWNESS, StatusEffects.HASTE, StatusEffects.MINING_FATIGUE,
      StatusEffects.STRENGTH, StatusEffects.JUMP_BOOST, StatusEffects.NAUSEA, StatusEffects.REGENERATION,
      StatusEffects.RESISTANCE, StatusEffects.FIRE_RESISTANCE, StatusEffects.WATER_BREATHING,
      StatusEffects.INVISIBILITY, StatusEffects.BLINDNESS, StatusEffects.NIGHT_VISION, StatusEffects.HUNGER,
      StatusEffects.WEAKNESS, StatusEffects.POISON, StatusEffects.WITHER, StatusEffects.HEALTH_BOOST,
      StatusEffects.ABSORPTION, StatusEffects.GLOWING, StatusEffects.LEVITATION, StatusEffects.LUCK,
      StatusEffects.UNLUCK, StatusEffects.SLOW_FALLING, StatusEffects.CONDUIT_POWER,
      StatusEffects.DOLPHINS_GRACE, StatusEffects.BAD_OMEN, StatusEffects.HERO_OF_THE_VILLAGE
  };

  private static final int[] F3_COMBO_KEYS = {
      GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_C, GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_G,
      GLFW.GLFW_KEY_H, GLFW.GLFW_KEY_I, GLFW.GLFW_KEY_N, GLFW.GLFW_KEY_P, GLFW.GLFW_KEY_Q, GLFW.GLFW_KEY_T,
      GLFW.GLFW_KEY_F4
  };

  private static final long TRAIL_MS = 10_000;
  private static final long SPLIT_BEFORE_MS = 1_000;
  private static final long SPLIT_AFTER_MS = 3_000;
  private static final long AIRBORNE_PENALTY_MS = 1_000;

  private static final ArrayDeque<Sample> trail = new ArrayDeque<>();
  private static final ConcurrentLinkedQueue<Split> pendingSplits = new ConcurrentLinkedQueue<>();

  private ModifierEffects() {}

  public static boolean active(String id) {
    return RunState.isRunning() && RunState.modifiers.contains(id) && WorldSeeds.active() && !ReplayPlayer.isActive();
  }

  private static boolean active(String id, Entity entity) {
    return active(id) && worksIn(id, entity.world);
  }

  private static boolean worksIn(String id, World world) {
    RegistryKey<World> only = RunState.modifierDimensions.get(id);
    return only == null || world.getRegistryKey() == only;
  }

  // whether it's part of this run, but not in the dimension the player is in
  public static boolean elsewhere(String id) {
    PlayerEntity player = MinecraftClient.getInstance().player;
    return player != null && active(id) && !worksIn(id, player.world);
  }

  public interface Charges {
    Set<String> tascade$usedCharges();

    boolean tascade$keepsInventory();

    void tascade$setKeepsInventory(boolean keeps);

    int tascade$secondWindTicks();

    void tascade$setSecondWindTicks(int ticks);
  }

  private static boolean used(ServerPlayerEntity player, String id) {
    return ((Charges) player).tascade$usedCharges().contains(id);
  }

  private static void use(ServerPlayerEntity player, String id) {
    ((Charges) player).tascade$usedCharges().add(id);
    mirrorCharges(player);
  }

  private static boolean isDeathReset(ServerPlayerEntity player) {
    SplitSpawn spot = ((SplitSpawn.Holder) player).tascade$splitSpawn();
    if (spot != null && spot.isRespawnPointOf(player)) return false;
    return DeathResets.hasActiveRespawnPoint(player);
  }

  private static volatile Set<String> hostUsedCharges = Collections.emptySet();
  private static volatile MinecraftServer hostChargesServer;

  private static volatile Set<String> carriedCharges;

  public static void carryChargesOver() {
    carriedCharges = MinecraftClient.getInstance().getServer() == hostChargesServer
        ? new HashSet<>(hostUsedCharges) : null;
  }

  public static void mirrorCharges(ServerPlayerEntity player) {
    if (!player.server.isHost(player.getGameProfile())) return;
    Set<String> used = ((Charges) player).tascade$usedCharges();
    Set<String> carried = carriedCharges;
    if (carried != null) {
      carriedCharges = null;
      if (RunState.worldReset) used.addAll(carried);
    }
    if (hostChargesServer != player.server || !hostUsedCharges.equals(used)) {
      hostUsedCharges = Collections.unmodifiableSet(new HashSet<>(used));
      hostChargesServer = player.server;
    }
  }

  public static Boolean charge(String id) {
    if (!EASY_MODE.equals(id) && !KEEP_INVENTORY.equals(id) && !SECOND_WIND.equals(id)) return null;
    MinecraftServer server = MinecraftClient.getInstance().getServer();
    if (!active(id) || server == null || server != hostChargesServer) return null;
    return !hostUsedCharges.contains(id);
  }

  public static void died(ServerPlayerEntity player) {
    boolean keeps = active(KEEP_INVENTORY) && !used(player, KEEP_INVENTORY) && !isDeathReset(player);
    if (keeps) use(player, KEEP_INVENTORY);
    ((Charges) player).tascade$setKeepsInventory(keeps);
  }

  public static boolean keepInventory(PlayerEntity player, boolean gamerule) {
    return gamerule || (player instanceof ServerPlayerEntity && ((Charges) player).tascade$keepsInventory());
  }

  public static int pocketSize(PlayerEntity player, int size) {
    return active(SMALL_POCKETS, player) ? Math.min(size, POCKET_SLOTS) : size;
  }

  // items brought from another dimension can still be taken out
  public static boolean pocketLocked(Inventory inventory, int index) {
    return inventory instanceof PlayerInventory && index >= POCKET_SLOTS && index < MAIN_END
        && active(SMALL_POCKETS, ((PlayerInventory) inventory).player);
  }

  public static boolean delusional(PlayerEntity player) {
    return active(DELUSIONAL, player);
  }

  // spectators keep the key
  public static boolean noJump(PlayerEntity player) {
    return !player.isSpectator() && active(NO_JUMP, player);
  }

  public static StatusEffectInstance incoming(LivingEntity entity, StatusEffectInstance effect) {
    if (effect.getEffectType() != StatusEffects.FIRE_RESISTANCE || !(entity instanceof ServerPlayerEntity)
        || !active(FLAMMABLE, entity)) {
      return effect;
    }
    return new StatusEffectInstance(effect.getEffectType(), Math.max(1, effect.getDuration() / 4),
        effect.getAmplifier(), effect.isAmbient(), effect.shouldShowParticles(), effect.shouldShowIcon());
  }

  public static void fragile(ServerPlayerEntity player) {
    EntityAttributeInstance maxHealth = player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
    if (maxHealth == null) return;
    EntityAttributeModifier ours = maxHealth.getModifier(FRAGILE_MODIFIER);
    double current = ours == null ? 0 : ours.getValue();
    double wanted = 0;
    if (active(FRAGILE, player)) {
      // vanilla max-health modifiers are all additions, so this is the value without ours
      double without = maxHealth.getValue() - current;
      wanted = Math.min(0, FRAGILE_MAX_HEALTH - without);
    }
    if (wanted != current) {
      if (ours != null) maxHealth.removeModifier(FRAGILE_MODIFIER);
      if (wanted != 0) {
        maxHealth.addTemporaryModifier(new EntityAttributeModifier(FRAGILE_MODIFIER, "Tascade fragile", wanted,
            EntityAttributeModifier.Operation.ADDITION));
      }
    }
    if (player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
  }

  public static long bubble(ServerPlayerEntity player, long given) {
    return pulse(player, BUBBLE, given, BUBBLE_EVERY_MS, BUBBLE_FOR_MS, StatusEffects.LEVITATION, 0);
  }

  public static long cursed(ServerPlayerEntity player, long given) {
    if (!active(CURSED)) return given;
    long cycle = (System.currentTimeMillis() - RunState.raceStartedAtMs) / CURSED_EVERY_MS;
    long seed = WorldSeeds.combinedSeed(player.server);
    StatusEffect effect = CURSED_POOL[(int) Math.floorMod(mix(seed + cycle * 0x9E3779B97F4A7C15L), (long) CURSED_POOL.length)];
    return pulse(player, CURSED, given, CURSED_EVERY_MS, CURSED_FOR_MS, effect, 0);
  }

  // timed by the race clock rather than ticks, so it lines up across rejoins
  private static long pulse(ServerPlayerEntity player, String id, long given, long everyMs, long forMs,
                            StatusEffect effect, int amplifier) {
    long started = RunState.raceStartedAtMs;
    if (!active(id, player) || started <= 0 || RunState.waitingForRaceStart || player.isSpectator() || !player.isAlive()) {
      return given;
    }
    long elapsed = System.currentTimeMillis() - started;
    long cycle = elapsed / everyMs;
    long left = forMs - elapsed % everyMs;
    if (elapsed < 0 || cycle == 0 || cycle == given || left <= 0) return given;
    player.addStatusEffect(new StatusEffectInstance(effect, (int) ((left + 49) / 50), amplifier));
    return cycle;
  }

  // more wear rather than a lower maximum, so a tool is normal again in a dimension without it
  public static int wear(ItemStack stack, PlayerEntity player, int amount) {
    Item item = stack.getItem();
    boolean worn = item instanceof ArmorItem || item instanceof ElytraItem || item instanceof ShieldItem;
    return player != null && !worn && active(BRITTLE, player) ? amount * BRITTLE_WEAR : amount;
  }

  public static float slipperiness(LivingEntity entity, float slipperiness) {
    return entity instanceof PlayerEntity && active(SLIPPERY, entity)
        ? Math.max(slipperiness, ICE_SLIPPERINESS) : slipperiness;
  }

  public static boolean caged() {
    return active(CAGED);
  }

  public static boolean bedsAreSafe(PlayerEntity player) {
    return player.world.getRegistryKey() == World.END && active(LIGHT_SLEEPER, player);
  }

  public static void magnet(ServerPlayerEntity player) {
    if (!active(MAGNET, player) || player.isSpectator() || !player.isAlive()) return;
    Vec3d to = player.getPos().add(0, player.getHeight() / 2, 0);
    // what the player throws stays put, or gold would come back before a piglin takes it
    for (ItemEntity item : player.world.getEntities(ItemEntity.class, player.getBoundingBox().expand(MAGNET_REACH),
        item -> !item.cannotPickup() && !player.getUuid().equals(item.getThrower()))) {
      Vec3d path = to.subtract(item.getPos());
      double distance = path.length();
      if (distance > MAGNET_REACH) continue;
      double speed = MAGNET_MIN_SPEED + (MAGNET_MAX_SPEED - MAGNET_MIN_SPEED) * (1 - distance / MAGNET_REACH);
      item.setVelocity(path.normalize().multiply(Math.min(speed, distance)));
      item.velocityModified = true;
    }
  }

  public static boolean secondWind(ServerPlayerEntity player, DamageSource source) {
    // the void would only kill them again
    if (!active(SECOND_WIND, player) || used(player, SECOND_WIND) || source.isOutOfWorld()
        || isDeathReset(player)) return false;
    use(player, SECOND_WIND);
    player.setHealth(1);
    player.extinguish();
    ((Charges) player).tascade$setSecondWindTicks(SECOND_WIND_TICKS);
    player.playSound(SoundEvents.ITEM_TOTEM_USE, SoundCategory.PLAYERS, 1, 1);
    player.sendMessage(Colors.text("Second Wind: invincible for " + SECOND_WIND_TICKS / 20 + "s", Colors.GOOD), true);
    return true;
  }

  public static boolean invincible(ServerPlayerEntity player, DamageSource source) {
    return ((Charges) player).tascade$secondWindTicks() > 0 && !source.isOutOfWorld();
  }

  public static void secondWindTick(ServerPlayerEntity player) {
    int left = ((Charges) player).tascade$secondWindTicks();
    if (left <= 0) return;
    // lava lights the player again every tick
    player.extinguish();
    ((Charges) player).tascade$setSecondWindTicks(left - 1);
  }

  public static boolean noF3() {
    return active(NO_F3) && !elsewhere(NO_F3);
  }

  public static boolean swallowsF3(int key) {
    for (int combo : F3_COMBO_KEYS) {
      if (combo == key) return true;
    }
    return false;
  }

  public static void noF3Tick(MinecraftClient client) {
    if (!noF3()) return;
    GameOptions options = client.options;
    options.debugEnabled = false;
    options.debugProfilerEnabled = false;
    options.debugTpsEnabled = false;
    EntityRenderDispatcher entities = client.getEntityRenderManager();
    if (entities != null && entities.shouldRenderHitboxes()) entities.setRenderHitboxes(false);
    if (client.debugRenderer != null && ((DebugRendererAccessor) client.debugRenderer).tascade$showsChunkBorder()) {
      client.debugRenderer.toggleShowChunkBorder();
    }
  }

  public static boolean oneLegged(PlayerEntity player) {
    return active(ONE_LEGGED, player) && !player.isSpectator() && !player.abilities.flying && !player.hasVehicle()
        && !player.isFallFlying() && !player.isClimbing() && !player.isTouchingWater() && !player.isInLava();
  }

  // mirrors LivingEntity#tickMovement's jump check for this tick
  public static boolean hopOnly(PlayerEntity player, boolean jumping, int jumpingCooldown) {
    if (!player.isOnGround() || !oneLegged(player)) return false;
    boolean jumpsNow = jumping && jumpingCooldown <= 1;
    return !jumpsNow;
  }

  public static void newWorld() {
    trail.clear();
    pendingSplits.clear();
  }

  public static void splitReached(String name, long rta) {
    if (!active(EASY_MODE) || "kill_ender_dragon".equals(name)) return;
    long now = Main.runRta();
    if (now < 0) return;
    pendingSplits.add(new Split(name, System.currentTimeMillis() - Math.max(0, now - rta)));
  }

  public static void easyMode(ServerPlayerEntity player) {
    if (!active(EASY_MODE)) {
      trail.clear();
      pendingSplits.clear();
      return;
    }
    if (!player.server.isHost(player.getGameProfile())) return;
    if (used(player, EASY_MODE)) {
      trail.clear();
      pendingSplits.clear();
      return;
    }
    long now = System.currentTimeMillis();
    if (player.isAlive() && !player.isSpectator()) {
      trail.addLast(new Sample(now, player.getServerWorld().getRegistryKey(), player.getBlockPos(),
          player.yaw, player.pitch, player.isOnGround()));
    }
    while (!trail.isEmpty() && trail.peekFirst().at < now - TRAIL_MS) trail.removeFirst();

    for (Iterator<Split> it = pendingSplits.iterator(); it.hasNext(); ) {
      Split split = it.next();
      Sample at = whereReached(split);
      if (at != null) {
        player.setSpawnPoint(at.dimension, at.pos, true, false);
        ((SplitSpawn.Holder) player).tascade$setSplitSpawn(new SplitSpawn(at.dimension, at.pos, at.yaw, at.pitch));
        it.remove();
      } else if (now > split.at + SPLIT_AFTER_MS) {
        it.remove();
      }
    }
  }

  private static Sample whereReached(Split split) {
    RegistryKey<World> dimension = dimensionOf(split.name);
    Sample best = null;
    long bestScore = Long.MAX_VALUE;
    for (Sample sample : trail) {
      if (sample.at < split.at - SPLIT_BEFORE_MS || sample.at > split.at + SPLIT_AFTER_MS) continue;
      if (dimension != null && sample.dimension != dimension) continue;
      long score = Math.abs(sample.at - split.at) + (sample.onGround ? 0 : AIRBORNE_PENALTY_MS);
      if (score < bestScore) {
        best = sample;
        bestScore = score;
      }
    }
    return best;
  }

  private static RegistryKey<World> dimensionOf(String split) {
    switch (split) {
      case "enter_nether":
      case "enter_bastion":
      case "enter_fortress":
        return World.NETHER;
      case RunGoals.FINDING_STRONGHOLD:
      case "enter_stronghold":
        return World.OVERWORLD;
      case "enter_end":
        return World.END;
      default:
        return null;
    }
  }

  // vanilla's forced-spawn check only needs two free blocks, so it'd allow lava, void or portals
  public static Respawn planRespawn(ServerPlayerEntity player, boolean alive) {
    SplitSpawn spot = ((SplitSpawn.Holder) player).tascade$splitSpawn();
    if (spot == null) return null;
    boolean atSpot = spot.isRespawnPointOf(player);
    if (alive || !active(EASY_MODE) || used(player, EASY_MODE)) {
      return atSpot ? new Respawn(spot, Optional.empty(), false) : null;
    }
    if (!atSpot) {
      if (DeathResets.hasActiveRespawnPoint(player)) return null;
      // read by respawnPlayer right after this
      player.setSpawnPoint(spot.dimension, spot.pos, true, false);
    }
    ServerWorld world = player.server.getWorld(spot.dimension);
    Optional<Vec3d> at = world != null ? SplitSpawn.findStandingSpot(world, spot.pos) : Optional.empty();
    if (at.isPresent()) use(player, EASY_MODE);
    return new Respawn(spot, at, !at.isPresent());
  }

  public static void respawned(ServerPlayerEntity respawned, Respawn plan) {
    if (!plan.blocked) return;
    SplitSpawn spot = plan.spot;
    respawned.setSpawnPoint(spot.dimension, spot.pos, true, false);
    ((SplitSpawn.Holder) respawned).tascade$setSplitSpawn(spot);
    Text message = Colors.text("Easy Mode: there's nowhere safe to stand at your latest split's spot, so you're back at world spawn.", Colors.MUTED);
    respawned.sendSystemMessage(message, Util.NIL_UUID);
  }

  public static final class Respawn {
    public final SplitSpawn spot;
    public final Optional<Vec3d> at;
    public final boolean blocked;

    Respawn(SplitSpawn spot, Optional<Vec3d> at, boolean blocked) {
      this.spot = spot;
      this.at = at;
      this.blocked = blocked;
    }
  }

  private static final class Sample {
    final long at;
    final RegistryKey<World> dimension;
    final BlockPos pos;
    final float yaw;
    final float pitch;
    final boolean onGround;

    Sample(long at, RegistryKey<World> dimension, BlockPos pos, float yaw, float pitch, boolean onGround) {
      this.at = at;
      this.dimension = dimension;
      this.pos = pos;
      this.yaw = yaw;
      this.pitch = pitch;
      this.onGround = onGround;
    }
  }

  private static final class Split {
    final String name;
    final long at;

    Split(String name, long at) {
      this.name = name;
      this.at = at;
    }
  }

  // SplitMix64 finalizer
  private static long mix(long z) {
    z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
    z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
    return z ^ (z >>> 31);
  }
}
