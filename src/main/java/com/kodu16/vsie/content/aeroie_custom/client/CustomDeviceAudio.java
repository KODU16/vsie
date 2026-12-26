package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.*;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.network.sound.CustomDeviceSoundS2CPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.client.sounds.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import java.io.*;
import java.nio.file.Path;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.*;

/** Plays external OGGs through the normal volume controls without a resource reload or sounds.json. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vsie", value = net.neoforged.api.distmarker.Dist.CLIENT)
public final class CustomDeviceAudio {
    private static final Map<CustomThrusterBlockEntity, ExternalSound> LOOPS = new WeakHashMap<>();
    private CustomDeviceAudio() { }
    /** Drop owner references and queued streams when the connection closes. */
    @net.neoforged.bus.api.SubscribeEvent
    public static void logout(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        for (var loop : LOOPS.values()) { loop.finish(); Minecraft.getInstance().getSoundManager().stop(loop); }
        LOOPS.clear();
    }
    public static void playShot(CustomDeviceSoundS2CPacket packet) {
        if (Minecraft.getInstance().level == null || !Double.isFinite(packet.x()) || !Double.isFinite(packet.y()) || !Double.isFinite(packet.z())) return;
        try {
            var sound = new ExternalSound(packet.path(), null);
            sound.position(packet.x(), packet.y(), packet.z());
            Minecraft.getInstance().getSoundManager().play(sound);
        } catch (IllegalArgumentException ex) { com.mojang.logging.LogUtils.getLogger().warn("Invalid custom firing sound: {}", packet.path()); }
    }
    public static void updateThruster(CustomThrusterBlockEntity thruster) {
        var manager = Minecraft.getInstance().getSoundManager();
        String path = thruster.getDefinition().workSound;
        ExternalSound current = LOOPS.get(thruster);
        // Stop stale loops immediately when definitions change, fuel runs out or a block unloads.
        if (current != null && (current.isStopped() || !manager.isActive(current) || !current.path.equals(path) || !working(thruster))) {
            current.finish(); manager.stop(current); LOOPS.remove(thruster); current = null;
        }
        if (current == null && !path.isBlank() && working(thruster)) {
            try {
                var sound = new ExternalSound(path, thruster);
                LOOPS.put(thruster, sound); manager.play(sound);
            } catch (IllegalArgumentException ex) { com.mojang.logging.LogUtils.getLogger().warn("Invalid custom thruster sound: {}", path); }
        }
    }
    private static boolean working(CustomThrusterBlockEntity thruster) {
        return !thruster.isRemoved() && thruster.getLevel() == Minecraft.getInstance().level && thruster.getData().getThrottle() > 0;
    }
    private static final class ExternalSound extends AbstractTickableSoundInstance {
        final String path;
        final Path file;
        final CustomThrusterBlockEntity thruster;
        ExternalSound(String path, CustomThrusterBlockEntity thruster) {
            super(net.minecraft.sounds.SoundEvent.createVariableRangeEvent(
                    ResourceLocation.fromNamespaceAndPath("aeroie_custom_sound", CustomSoundResources.normalize(path))),
                    SoundSource.BLOCKS, RandomSource.create());
            this.path = path; this.file = CustomSoundResources.resolve(path); this.thruster = thruster;
            this.looping = thruster != null; this.relative = false; this.delay = 0;
            if (thruster != null) {
                volume = (float)Math.max(0.05, Math.min(1, thruster.getData().getThrottle()));
                updatePosition();
            }
        }
        void position(double x, double y, double z) { this.x=x; this.y=y; this.z=z; }
        void finish() { stop(); }
        @Override public WeighedSoundEvents resolve(SoundManager manager) {
            // A streaming Sound delegates only decoding to NeoForge's per-instance stream hook.
            sound = new Sound(location, ConstantFloat.of(1), ConstantFloat.of(1), 1, Sound.Type.FILE, true, false, 96);
            var event = new WeighedSoundEvents(location, null); event.addSound(sound); return event;
        }
        @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean loop) {
            // Capture the connection-scoped path on the client thread; IO workers must not resolve server mirrors.
            return CompletableFuture.supplyAsync(() -> {
                try {
                    var in = new ByteArrayInputStream(CustomSoundResources.read(file));
                    return loop ? new LoopingAudioStream(JOrbisAudioStream::new, in) : new JOrbisAudioStream(in);
                } catch (IOException ex) { throw new CompletionException(ex); }
            }, net.minecraft.Util.nonCriticalIoPool());
        }
        @Override public void tick() {
            if (thruster == null) return;
            if (!working(thruster) || !path.equals(thruster.getDefinition().workSound)) {
                stop(); LOOPS.remove(thruster, this); return;
            }
            updatePosition();
            volume = (float)Math.max(0.05, Math.min(1, thruster.getData().getThrottle()));
        }
        private void updatePosition() {
            var ship = ServerShipUtils.getSubLevelAtBlockPos(thruster.getLevel(), thruster.getBlockPos());
            var point = ServerShipUtils.getBlockCenterWorld(ship, thruster.getBlockPos());
            position(point.x, point.y, point.z);
        }
    }
}
