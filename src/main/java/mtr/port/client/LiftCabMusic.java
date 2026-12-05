package mtr.port.client;

import com.mojang.logging.LogUtils;
import mtr.port.LiftCab;
import mtr.port.LiftCabCollision;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class LiftCabMusic extends AbstractTickableSoundInstance {
    private static final ResourceLocation EVENT = ResourceLocation.fromNamespaceAndPath("mtr", "elevator_music");
    private static final ResourceLocation TRACK = ResourceLocation.fromNamespaceAndPath("mtr", "sounds/elevator_music.ogg");
    static final int RANGE = 4;
    private static final Map<Long, LiftCabMusic> PLAYING = new HashMap<>();
    private static final Set<Long> MISSING = new HashSet<>();
    private final long cabId;

    LiftCabMusic(LiftCab cab, Vec3 listener, BlockGetter world) {
        super(SoundEvent.createVariableRangeEvent(EVENT), SoundSource.RECORDS, RandomSource.create());
        this.cabId = cab.id;
        looping = true;
        relative = false;
        // Gain is measured from the cabin boundary, not the speaker's center.
        attenuation = SoundInstance.Attenuation.NONE;
        refresh(cab, listener, world);
    }

    private static Vec3 speaker(LiftCab cab) {
        return cab.center().add(0, 1, 0);
    }

    static boolean shouldTrack(LiftCab cab, Vec3 listener) {
        return cab != null && cab.musicEnabled && cab.musicVolume() > 0
                && !cab.motion.isOutOfService() && LiftCabCollision.bounds(cab).distanceToSqr(listener) < RANGE * RANGE;
    }

    static float gain(LiftCab cab, Vec3 listener, BlockGetter world) {
        if (!shouldTrack(cab, listener)) return 0;
        Vec3 source = speaker(cab);
        if (LiftCabCollision.occludes(cab, source, listener)
                || world.clip(new ClipContext(source, listener, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, CollisionContext.empty())).getType() != HitResult.Type.MISS) return 0;
        return (float) (1 - Math.sqrt(LiftCabCollision.bounds(cab).distanceToSqr(listener)) / RANGE);
    }

    static void update() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            clear();
            return;
        }
        Vec3 listener = minecraft.player.getEyePosition();
        PLAYING.entrySet().removeIf(entry -> {
            if (!entry.getValue().isStopped() && shouldTrack(LiftClient.CABS.get(entry.getKey()), listener)) return false;
            entry.getValue().stop();
            minecraft.getSoundManager().stop(entry.getValue());
            return true;
        });
        MISSING.retainAll(LiftClient.CABS.keySet());
        for (LiftCab cab : LiftClient.CABS.values()) {
            if (PLAYING.containsKey(cab.id) || MISSING.contains(cab.id) || gain(cab, listener, minecraft.level) == 0) continue;
            if (minecraft.getResourceManager().getResource(TRACK).isEmpty()
                    || minecraft.getSoundManager().getSoundEvent(EVENT) == null) {
                MISSING.add(cab.id);
                LogUtils.getLogger().warn("Cabin music is enabled for lift {}, but {} or its sound definition is missing", cab.id, TRACK);
                minecraft.player.displayClientMessage(Component.translatable("port.mtr.music_missing"), false);
                continue;
            }
            var sound = new LiftCabMusic(cab, listener, minecraft.level);
            PLAYING.put(cab.id, sound);
            minecraft.getSoundManager().play(sound);
        }
    }

    static void clear() {
        for (var sound : PLAYING.values()) {
            sound.stop();
            Minecraft.getInstance().getSoundManager().stop(sound);
        }
        PLAYING.clear();
        MISSING.clear();
    }

    void refresh(LiftCab cab, Vec3 listener, BlockGetter world) {
        Vec3 position = speaker(cab);
        x = position.x;
        y = position.y;
        z = position.z;
        volume = cab.musicVolume() / 100F * gain(cab, listener, world);
    }

    @Override public void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LiftCab cab = LiftClient.CABS.get(cabId);
        if (minecraft.player == null || minecraft.level == null) {
            stop();
            return;
        }
        Vec3 listener = minecraft.player.getEyePosition();
        if (!shouldTrack(cab, listener)) {
            stop();
            return;
        }
        refresh(cab, listener, minecraft.level);
    }
}
