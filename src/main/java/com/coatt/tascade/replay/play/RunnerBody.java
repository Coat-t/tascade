package com.coatt.tascade.replay.play;

import com.coatt.tascade.mixin.access.EntityInvoker;
import com.coatt.tascade.mixin.access.LivingEntityAccessor;
import com.coatt.tascade.mixin.access.PlayerEntityAccessor;
import com.coatt.tascade.replay.RecordCodec;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.MathHelper;
import org.json.JSONObject;

import java.util.List;

// a recorded player standing in the replay's world. times are its own recording's
final class RunnerBody {
    private final MinecraftClient client;
    private final ReplayIndex index;
    private final Tracks tracks;
    private final GameProfile profile;
    private final int entityId;
    // older recordings stamped camera samples about a tick late
    final int delay;

    OtherClientPlayerEntity entity;
    // drawn through blocks
    boolean outlined;
    private final double[] sample = new double[7];

    RunnerBody(MinecraftClient client, ReplayIndex index, GameProfile profile, int entityId, JSONObject meta) {
        this.client = client;
        this.index = index;
        this.tracks = index.tracks;
        this.profile = profile;
        this.entityId = entityId;
        this.delay = meta.optInt("cameraTiming", 1) >= 2 ? 0 : 50;
    }

    void forget() {
        entity = null;
    }

    void remove() {
        if (entity != null && client.world != null && client.world.getEntityById(entityId) == entity) {
            client.world.removeEntity(entityId);
        }
        entity = null;
    }

    private void ensure(double time) {
        ClientWorld world = client.world;
        if (world == null || !tracks.hasPlayer()) return;
        if (entity != null && !entity.removed && entity.world == world && world.getEntityById(entityId) == entity) return;
        entity = new OtherClientPlayerEntity(world, profile);
        entity.setEntityId(entityId);
        place(time);
        world.addPlayer(entityId, entity);
        applyModelParts(tracks, entity, time);
    }

    static void applyModelParts(Tracks tracks, PlayerEntity entity, double time) {
        JSONObject settings = tracks.settings.at((int) time);
        int parts = settings != null ? settings.optInt("modelParts", 0x7F) : 0x7F;
        entity.getDataTracker().set(PlayerEntityAccessor.tascade$modelParts(), (byte) parts);
    }

    void beforeWorldTick(int tickTime) {
        ensure(tickTime);
        if (entity == null) return;
        applyModelParts(tracks, entity, tickTime);
        int s = index.playerAt(tickTime + 50 - delay, sample);
        if (s < 0) return;
        entity.updateTrackedPositionAndAngles(sample[0], sample[1], sample[2], (float) sample[3], (float) sample[4], 1, true);
        entity.updateTrackedHeadRotation((float) sample[5], 1);
        applyState(s, tickTime);
    }

    // vehicles here follow late server updates, so the runner's vehicle is moved to seat them, bodies in unloaded chunks aren't ticked, so they're moved here too
    void afterEntitiesTick(int tickTime) {
        if (entity == null || index.playerAt(tickTime + 50 - delay, sample) < 0) return;
        Entity vehicle = entity.getVehicle();
        if (vehicle != null && !vehicle.removed && vehicle.world == client.world) {
            carry(vehicle, false);
        } else if (!entity.updateNeeded) {
            entity.updatePosition(sample[0], sample[1], sample[2]);
            entity.yaw = (float) sample[3];
            entity.pitch = (float) sample[4];
            entity.prevHeadYaw = entity.headYaw;
            entity.prevBodyYaw = entity.bodyYaw;
            entity.headYaw = (float) sample[5];
            entity.bodyYaw = (float) sample[6];
        }
    }

    private void carry(Entity vehicle, boolean snap) {
        if (vehicle instanceof BoatEntity) {
            // a boat turns its rider's body its own way
            vehicle.yaw += MathHelper.wrapDegrees((float) sample[6] - vehicle.yaw);
            if (snap) vehicle.prevYaw = vehicle.yaw;
        }
        vehicle.updatePassengerPosition(entity);
        double x = sample[0] - (entity.getX() - vehicle.getX());
        double y = sample[1] - (entity.getY() - vehicle.getY());
        double z = sample[2] - (entity.getZ() - vehicle.getZ());
        if (snap) vehicle.refreshPositionAndAngles(x, y, z, vehicle.yaw, vehicle.pitch);
        else vehicle.updatePosition(x, y, z);
        for (Entity passenger : vehicle.getPassengerList()) vehicle.updatePassengerPosition(passenger);
    }

    void snap(double time) {
        ensure(time);
        if (entity != null) place(time);
    }

    private void place(double time) {
        int s = index.playerAt(time - delay, sample);
        if (s < 0) return;
        float yaw = (float) sample[3];
        float pitch = (float) sample[4];
        entity.updateTrackedPosition(sample[0], sample[1], sample[2]);
        entity.refreshPositionAndAngles(sample[0], sample[1], sample[2], yaw, pitch);
        entity.updateTrackedPositionAndAngles(sample[0], sample[1], sample[2], yaw, pitch, 0, false);
        entity.headYaw = entity.prevHeadYaw = (float) sample[5];
        entity.bodyYaw = entity.prevBodyYaw = (float) sample[6];
        ((LivingEntityAccessor) entity).tascade$setHeadTrackingIncrements(0);
        Entity vehicle = entity.getVehicle();
        if (vehicle != null && !vehicle.removed && vehicle.world == client.world) carry(vehicle, true);
        applyState(s, (int) time);
    }

    private void applyState(int s, int time) {
        int flags = tracks.playerFlags(s);
        entity.setSneaking((flags & RecordCodec.FLAG_SNEAKING) != 0);
        entity.setSprinting((flags & RecordCodec.FLAG_SPRINTING) != 0);
        entity.setSwimming((flags & RecordCodec.FLAG_SWIMMING) != 0);
        entity.setInvisible((flags & RecordCodec.FLAG_INVISIBLE) != 0);
        ((EntityInvoker) entity).tascade$setFlag(6, outlined);
        ((EntityInvoker) entity).tascade$setFlag(7, (flags & RecordCodec.FLAG_FALL_FLYING) != 0);
        int pose = tracks.playerPose(s);
        if (pose >= 0 && pose < EntityPose.values().length) entity.setPose(EntityPose.values()[pose]);
        byte living = (byte) (((flags & RecordCodec.FLAG_USING_ITEM) != 0 ? 1 : 0)
                | ((flags & RecordCodec.FLAG_OFFHAND_ACTIVE) != 0 ? 2 : 0));
        entity.getDataTracker().set(LivingEntityAccessor.tascade$livingFlags(), living);

        ItemStack[] inventory = tracks.inventory.at(time);
        RecordCodec.Vitals vitals = tracks.vitals.at(time);
        if (inventory != null) copyInventory(inventory, entity.inventory);
        if (vitals != null) {
            entity.inventory.selectedSlot = clampSlot(vitals.selectedSlot);
            ((EntityInvoker) entity).tascade$setFlag(0, vitals.onFire);
            setEffects(entity, vitals.effects);
        }
    }

    // copies: ticking counts effects down, but the recorded ones must stay as recorded
    static void setEffects(LivingEntity entity, List<StatusEffectInstance> effects) {
        entity.getActiveStatusEffects().clear();
        for (StatusEffectInstance effect : effects) {
            entity.getActiveStatusEffects().put(effect.getEffectType(), new StatusEffectInstance(effect));
        }
    }

    static void copyInventory(ItemStack[] slots, PlayerInventory inventory) {
        for (int i = 0; i < 36; i++) inventory.main.set(i, slots[i]);
        for (int i = 0; i < 4; i++) inventory.armor.set(i, slots[36 + i]);
        inventory.offHand.set(0, slots[40]);
    }

    static int clampSlot(int slot) {
        return Math.max(0, Math.min(8, slot));
    }
}
