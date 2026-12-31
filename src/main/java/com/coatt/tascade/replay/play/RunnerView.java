package com.coatt.tascade.replay.play;

import com.coatt.tascade.mixin.access.CameraInvoker;
import com.coatt.tascade.mixin.access.DebugRendererAccessor;
import com.coatt.tascade.mixin.access.MinecraftClientAccessor;
import com.coatt.tascade.replay.RecordCodec;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.options.AttackIndicator;
import net.minecraft.client.options.CloudRenderMode;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.options.ParticlesOption;
import net.minecraft.client.render.Camera;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.profiler.ProfileResult;
import net.minecraft.util.profiler.ProfilerTiming;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

final class RunnerView {
    // recordings from before there was a limit, and what the game has
    private static final int DEFAULT_MAX_RENDER_DISTANCE = 32;

    private final ReplayPlayer player;
    private final MinecraftClient client;
    private final Tracks tracks;
    private final RunnerBody body;

    private final double[] sample = new double[7];
    private final double[] camera = new double[6];
    private boolean cameraValid;
    private boolean fovValid;
    private int lastGameMode = -1;
    private int lastPose = -1;
    private Saved saved;
    private JSONObject appliedSettings;

    RunnerView(ReplayPlayer player, MinecraftClient client, Tracks tracks, GameProfile profile, int selfId) {
        this.player = player;
        this.client = client;
        this.tracks = tracks;
        this.body = new RunnerBody(client, player.index, profile, selfId, player.meta);
    }

    void outline(boolean outlined) {
        body.remove();
        body.outlined = outlined;
    }

    OtherClientPlayerEntity runner() {
        return body.entity;
    }

    void onNewWorld() {
        body.forget();
        lastGameMode = -1;
        lastPose = -1;
    }

    private CameraEntity camera() {
        return client.player instanceof CameraEntity ? (CameraEntity) client.player : null;
    }

    void beforeWorldTick(int tickTime) {
        if (player.isRunnerHere(tickTime)) body.beforeWorldTick(tickTime);
        else body.remove();
        mirrorToCamera(tickTime);
    }

    void afterEntitiesTick(int tickTime) {
        body.afterEntitiesTick(tickTime);
    }

    void snap(double time) {
        if (player.isRunnerHere(time)) body.snap(time);
        else body.remove();
        mirrorToCamera((int) time);
        frame(0);
    }

    void swing(int hand) {
        Hand which = hand == 1 ? Hand.OFF_HAND : Hand.MAIN_HAND;
        if (body.entity != null) body.entity.swingHand(which);
        CameraEntity cam = camera();
        if (cam != null && player.pov) cam.swingHand(which);
    }

    boolean hides(Entity entity) {
        return entity == body.entity && player.pov && client.options.perspective == 0;
    }

    // the camera: the runner's state, in POV

    private void mirrorToCamera(int time) {
        CameraEntity cam = camera();
        if (cam == null) return;
        cam.pov = player.pov;
        RunnerBody.applyModelParts(tracks, cam, time);
        ItemStack[] inventory = player.inventoryTracks().inventory.at((int) player.inventoryTime(time));
        if (inventory != null) RunnerBody.copyInventory(inventory, cam.inventory);
        RecordCodec.Vitals v = tracks.vitals.at(time);
        if (v == null) v = new RecordCodec.Vitals();
        cam.inventory.selectedSlot = RunnerBody.clampSlot(v.selectedSlot);

        if (!player.pov) {
            neutral(cam);
            // caves are too dark to see them in, even at the highest brightness. the Nether isn't
            if (player.showsGhosts() && World.OVERWORLD.equals(client.world.getRegistryKey())) {
                cam.getActiveStatusEffects().put(StatusEffects.NIGHT_VISION, new StatusEffectInstance(StatusEffects.NIGHT_VISION, 1000, 0, false, false, false));
            }
            setGameMode(GameMode.SPECTATOR.getId());
            return;
        }
        EntityAttributeInstance maxHealth = cam.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
        if (maxHealth != null) maxHealth.setBaseValue(Math.max(1, v.maxHealth));
        cam.setHealth(v.dead ? 0 : Math.max(v.health, 0.0001F));
        cam.setAbsorptionAmount(v.absorption);
        cam.getHungerManager().setFoodLevel(v.food);
        cam.getHungerManager().setSaturationLevelClient(v.saturation);
        EntityAttributeInstance armor = cam.getAttributeInstance(EntityAttributes.GENERIC_ARMOR);
        if (armor != null) armor.setBaseValue(v.armor);
        cam.setAir(v.air);
        cam.experienceLevel = v.xpLevel;
        cam.experienceProgress = v.xpProgress;
        cam.totalExperience = v.totalXp;
        cam.hurtTime = v.hurtTime;
        cam.maxHurtTime = Math.max(1, v.maxHurtTime);
        cam.knockbackVelocity = v.knockbackVelocity;
        cam.deathTime = v.deathTime;
        cam.lastNauseaStrength = v.lastNausea;
        cam.nextNauseaStrength = v.nausea;
        cam.runnerOnFire = v.onFire;
        cam.runnerItemUseTimeLeft = v.itemUseTimeLeft;
        cam.runnerAttackCooldown = v.attackCooldown;
        RunnerBody.setEffects(cam, v.effects);
        int s = tracks.player(time, sample);
        if (s >= 0) {
            int flags = tracks.playerFlags(s);
            cam.runnerSneaking = (flags & RecordCodec.FLAG_SNEAKING) != 0;
            cam.runnerUsingItem = (flags & RecordCodec.FLAG_USING_ITEM) != 0;
            cam.runnerActiveHand = (flags & RecordCodec.FLAG_OFFHAND_ACTIVE) != 0 ? Hand.OFF_HAND : Hand.MAIN_HAND;
            int pose = tracks.playerPose(s);
            if (pose != lastPose && pose >= 0 && pose < EntityPose.values().length) {
                lastPose = pose;
                cam.setPose(EntityPose.values()[pose]);
            }
        }
        setGameMode(v.gameMode);
    }

    private void neutral(CameraEntity cam) {
        cam.setHealth(cam.getMaxHealth());
        cam.hurtTime = 0;
        cam.deathTime = 0;
        cam.lastNauseaStrength = 0;
        cam.nextNauseaStrength = 0;
        cam.runnerOnFire = false;
        cam.runnerUsingItem = false;
        cam.runnerSneaking = false;
        cam.getActiveStatusEffects().clear();
        if (lastPose != EntityPose.STANDING.ordinal()) {
            lastPose = EntityPose.STANDING.ordinal();
            cam.setPose(EntityPose.STANDING);
        }
    }

    private void setGameMode(int id) {
        if (id == lastGameMode || client.interactionManager == null) return;
        lastGameMode = id;
        client.interactionManager.setGameMode(GameMode.byId(id, GameMode.SURVIVAL));
    }

    void frame(double realMs) {
        CameraEntity cam = camera();
        if (cam == null) return;
        double time = player.time;
        OtherClientPlayerEntity runner = body.entity;
        if (player.pov) {
            if (player.runnerSettings) {
                applySettings(tracks.settings.at((int) time));
                if (showsRunnerSettings()) client.options.perspective = recordedPerspective(time);
            } else {
                restoreSettings();
            }
            fovValid = tracks.camera(time, camera);
            // while waiting to be placed, the recorded camera was at world spawn
            boolean recorded = fovValid && player.index.arrivingAt(time) == null;
            int perspective = recordedPerspective(time);
            cameraValid = recorded && client.options.perspective == perspective;
            float yaw = recorded ? (float) camera[3] : 0;
            float pitch = recorded ? (float) camera[4] : 0;
            if (perspective == 2) {
                yaw -= 180;
                pitch = -pitch;
            }
            if (runner != null && runner.world == client.world) {
                float delta = player.frameTickDelta();
                if (!recorded) {
                    yaw = runner.yaw;
                    pitch = runner.pitch;
                }
                cam.place(MathHelper.lerp(delta, runner.lastRenderX, runner.getX()),
                        MathHelper.lerp(delta, runner.lastRenderY, runner.getY()),
                        MathHelper.lerp(delta, runner.lastRenderZ, runner.getZ()), yaw, pitch);
            } else if (player.index.playerAt(time - body.delay, sample) >= 0) {
                cam.place(sample[0], sample[1], sample[2], recorded ? yaw : (float) sample[3], recorded ? pitch : (float) sample[4]);
            }
        } else {
            fovValid = false;
            cameraValid = false;
            restoreSettings();
            client.options.perspective = 0;
            player.moveFreeCamera(cam, realMs);
        }
    }

    void overrideCamera(Camera camera) {
        if (!cameraValid || !player.pov) return;
        ((CameraInvoker) camera).tascade$setPos(this.camera[0], this.camera[1], this.camera[2]);
        ((CameraInvoker) camera).tascade$setRotation((float) this.camera[3], (float) this.camera[4]);
    }

    double overrideFov(double fov) {
        return fovValid && player.pov ? this.camera[5] : fov;
    }

    private int recordedPerspective(double time) {
        int fromCamera = tracks.cameraPerspective(time);
        if (fromCamera >= 0) return fromCamera;
        JSONObject settings = tracks.settings.at((int) time);
        return settings != null ? settings.optInt("perspective", 0) : 0;
    }

    // the runner's settings

    private static final class Saved {
        int renderDistance;
        float entityDistance;
        double brightness;
        boolean viewBobbing;
        int perspective;
        AttackIndicator attackIndicator;
        ParticlesOption particles;
        boolean entityShadows;
        CloudRenderMode clouds;
        boolean debug;
        boolean pieChart;
        boolean tpsGraph;
        boolean advancedTooltips;
        boolean heldItemTooltips;
        boolean hitboxes;
        boolean chunkBorders;

        boolean matches(JSONObject s, int recordedDistance) {
            return renderDistance == recordedDistance
                    && Math.abs(entityDistance - s.optDouble("entityDistance", entityDistance)) < 0.001
                    && Math.abs(brightness - s.optDouble("brightness", brightness)) < 0.001
                    && viewBobbing == s.optBoolean("viewBobbing", viewBobbing)
                    && attackIndicator.ordinal() == s.optInt("attackIndicator", attackIndicator.ordinal())
                    && particles.ordinal() == s.optInt("particles", particles.ordinal())
                    && entityShadows == s.optBoolean("entityShadows", entityShadows)
                    && clouds.ordinal() == s.optInt("clouds", clouds.ordinal());
        }

        void takeMenuSettings(Saved from) {
            renderDistance = from.renderDistance;
            entityDistance = from.entityDistance;
            brightness = from.brightness;
            viewBobbing = from.viewBobbing;
            attackIndicator = from.attackIndicator;
            particles = from.particles;
            entityShadows = from.entityShadows;
            clouds = from.clouds;
        }
    }

    private Saved currentSettings() {
        GameOptions o = client.options;
        Saved current = new Saved();
        current.renderDistance = o.viewDistance;
        current.entityDistance = o.entityDistanceScaling;
        current.brightness = o.gamma;
        current.viewBobbing = o.bobView;
        current.perspective = o.perspective;
        current.attackIndicator = o.attackIndicator;
        current.particles = o.particles;
        current.entityShadows = o.entityShadows;
        current.clouds = o.cloudRenderMode;
        current.debug = o.debugEnabled;
        current.pieChart = o.debugProfilerEnabled;
        current.tpsGraph = o.debugTpsEnabled;
        current.advancedTooltips = o.advancedItemTooltips;
        current.heldItemTooltips = o.heldItemTooltips;
        current.hitboxes = client.getEntityRenderManager().shouldRenderHitboxes();
        current.chunkBorders = ((DebugRendererAccessor) client.debugRenderer).tascade$showsChunkBorder();
        return current;
    }

    // whether the viewer's settings are the runner's, going by those in Minecraft's settings menu
    boolean settingsMatch(double time) {
        JSONObject recorded = tracks.settings.at((int) time);
        if (recorded == null) return true;
        Saved current = currentSettings();
        if (saved == null) return current.matches(recorded, renderDistance(recorded));
        if (!saved.matches(appliedSettings, renderDistance(appliedSettings))) return false;
        if (current.matches(appliedSettings, renderDistance(appliedSettings))) return true;
        // changed in the menu just now: that's the viewer's setting from here on
        saved.takeMenuSettings(current);
        return false;
    }

    private void applySettings(JSONObject s) {
        if (s == null || s == appliedSettings) return;
        GameOptions o = client.options;
        if (saved == null) saved = currentSettings();
        appliedSettings = s;
        setRenderDistance(renderDistance(s));
        o.entityDistanceScaling = (float) s.optDouble("entityDistance", o.entityDistanceScaling);
        o.gamma = s.optDouble("brightness", o.gamma);
        o.bobView = s.optBoolean("viewBobbing", o.bobView);
        o.perspective = s.optInt("perspective", 0);
        o.attackIndicator = byOrdinal(AttackIndicator.values(), s.optInt("attackIndicator", -1), o.attackIndicator);
        o.particles = byOrdinal(ParticlesOption.values(), s.optInt("particles", -1), o.particles);
        o.entityShadows = s.optBoolean("entityShadows", o.entityShadows);
        o.cloudRenderMode = byOrdinal(CloudRenderMode.values(), s.optInt("clouds", -1), o.cloudRenderMode);
        o.debugEnabled = s.optBoolean("debug", false);
        o.debugProfilerEnabled = false;
        o.debugTpsEnabled = s.optBoolean("tpsGraph", false);
        o.advancedItemTooltips = s.optBoolean("advancedTooltips", o.advancedItemTooltips);
        o.heldItemTooltips = s.optBoolean("heldItemTooltips", o.heldItemTooltips);
        client.getEntityRenderManager().setRenderHitboxes(s.optBoolean("hitboxes", false));
        setChunkBorders(s.optBoolean("chunkBorders", false));
    }

    boolean showsRunnerSettings() {
        return saved != null;
    }

    void restoreSettings() {
        appliedSettings = null;
        if (saved == null) return;
        Saved s = saved;
        saved = null;
        GameOptions o = client.options;
        setRenderDistance(s.renderDistance);
        o.entityDistanceScaling = s.entityDistance;
        o.gamma = s.brightness;
        o.bobView = s.viewBobbing;
        o.perspective = s.perspective;
        o.attackIndicator = s.attackIndicator;
        o.particles = s.particles;
        o.entityShadows = s.entityShadows;
        o.cloudRenderMode = s.clouds;
        o.debugEnabled = s.debug;
        o.debugProfilerEnabled = s.pieChart;
        o.debugTpsEnabled = s.tpsGraph;
        o.advancedItemTooltips = s.advancedTooltips;
        o.heldItemTooltips = s.heldItemTooltips;
        client.getEntityRenderManager().setRenderHitboxes(s.hitboxes);
        setChunkBorders(s.chunkBorders);
    }

    // no further than there are chunks
    private int renderDistance(JSONObject recorded) {
        int max = Math.min(player.meta.optInt("maxRenderDistance", DEFAULT_MAX_RENDER_DISTANCE), DEFAULT_MAX_RENDER_DISTANCE);
        return Math.min(recorded.optInt("renderDistance", client.options.viewDistance), max);
    }

    private void setRenderDistance(int distance) {
        if (distance < 2 || client.options.viewDistance == distance) return;
        client.options.viewDistance = distance;
        client.worldRenderer.scheduleTerrainUpdate();
    }

    private void setChunkBorders(boolean on) {
        if (((DebugRendererAccessor) client.debugRenderer).tascade$showsChunkBorder() != on) {
            client.debugRenderer.toggleShowChunkBorder();
        }
    }

    private static <E> E byOrdinal(E[] values, int ordinal, E fallback) {
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : fallback;
    }

    // the runner's pie chart

    void drawPieChart() {
        if (!player.pov || !player.runnerSettings || client.options.hudHidden) return;
        Tracks.PieChart pie = tracks.pieCharts.at((int) player.time);
        if (pie == null || !pie.shown || pie.timings.isEmpty()) return;
        List<ProfilerTiming> timings = pie.timings;
        ProfileResult recorded = new ProfileResult() {
            @Override
            public List<ProfilerTiming> getTimings(String parentPath) {
                return new ArrayList<>(timings);
            }

            @Override
            public boolean save(File file) {
                return false;
            }

            @Override
            public long getStartTime() {
                return 0;
            }

            @Override
            public int getStartTick() {
                return 0;
            }

            @Override
            public long getEndTime() {
                return 0;
            }

            @Override
            public int getEndTick() {
                return 0;
            }
        };
        RenderSystem.pushMatrix();
        ((MinecraftClientAccessor) client).tascade$drawProfilerResults(new MatrixStack(), recorded);
        RenderSystem.popMatrix();
    }
}
