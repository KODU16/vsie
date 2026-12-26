package com.kodu16.vsie.content.aeroie_custom;

import com.google.gson.*;
import com.kodu16.vsie.config.CustomDeviceServerConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** Per-turret JSONL traces snapshot game-thread data and write bounded files on a dedicated IO thread. */
public final class CustomTurretDiagnostics {
    private record Entry(Path path, String line) { }
    private static final BlockingQueue<Entry> QUEUE = new ArrayBlockingQueue<>(4096);
    private static final AtomicLong DROPPED = new AtomicLong();
    private static final Path DIRECTORY = FMLPaths.GAMEDIR.get().resolve("AeroIE/logs/custom_turrets")
            .resolve(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(LocalDateTime.now()) + "-" + UUID.randomUUID().toString().substring(0,8));
    private static volatile long nextFailureWarning;
    static {
        Thread writer = new Thread(CustomTurretDiagnostics::writeLoop,"AeroIE custom turret diagnostics");
        writer.setDaemon(true); writer.start();
    }
    private CustomTurretDiagnostics() { }
    public static boolean enabled() { return CustomDeviceServerConfig.customTurretDiagnostics(); }
    public static JsonObject data(Object... pairs) {
        JsonObject result = new JsonObject();
        for (int i=0;i+1<pairs.length;i+=2) result.add(String.valueOf(pairs[i]), value(pairs[i+1]));
        return result;
    }
    private static JsonElement value(Object input) {
        if(input==null)return JsonNull.INSTANCE;
        if(input instanceof JsonElement json)return json;
        if(input instanceof Vec3 point)return value(new double[]{point.x,point.y,point.z});
        if(input instanceof Number n)return Double.isFinite(n.doubleValue())?new JsonPrimitive(n):new JsonPrimitive(n.toString());
        if(input instanceof Boolean b)return new JsonPrimitive(b);
        if(input.getClass().isArray()) {
            JsonArray array=new JsonArray();
            for(int i=0;i<java.lang.reflect.Array.getLength(input);i++)array.add(value(java.lang.reflect.Array.get(input,i)));
            return array;
        }
        return new JsonPrimitive(String.valueOf(input));
    }
    public static void record(Level level,BlockPos pos,String instance,String event,JsonObject state) {
        if(!enabled() || level==null)return;
        String side=level.isClientSide?"client":"server",dimension=level.dimension().location().toString();
        JsonObject row=data("time",Instant.now().toString(),"nanoTime",System.nanoTime(),"tick",level.getGameTime(),
                "side",side,"dimension",dimension,"levelInstance",Integer.toHexString(System.identityHashCode(level)),
                "block",new int[]{pos.getX(),pos.getY(),pos.getZ()},"instance",instance,"event",event,"state",state);
        long dropped=DROPPED.getAndSet(0);if(dropped>0)row.addProperty("queueDropped",dropped);
        String name=side+"_"+dimension.replaceAll("[^a-zA-Z0-9._-]","_")+"_"+pos.getX()+"_"+pos.getY()+"_"+pos.getZ()+".jsonl";
        if(!QUEUE.offer(new Entry(DIRECTORY.resolve(name),row+System.lineSeparator())))DROPPED.addAndGet(dropped+1);
    }
    private static void writeLoop() {
        while(true)try {
            Entry first=QUEUE.take();var entries=new ArrayList<Entry>();entries.add(first);QUEUE.drainTo(entries,255);
            var batches=new LinkedHashMap<Path,StringBuilder>();
            for(var entry:entries)batches.computeIfAbsent(entry.path,ignored->new StringBuilder()).append(entry.line);
            Files.createDirectories(DIRECTORY);
            for(var batch:batches.entrySet()) {
                Path file=batch.getKey();
                // Keep the current 8 MiB file and two older segments per side/turret; no unbounded disk growth.
                if(Files.exists(file) && Files.size(file)+batch.getValue().length()>8L*1024*1024) {
                    if(Files.exists(file.resolveSibling(file.getFileName()+".1")))
                        Files.move(file.resolveSibling(file.getFileName()+".1"),file.resolveSibling(file.getFileName()+".2"),StandardCopyOption.REPLACE_EXISTING);
                    Files.move(file,file.resolveSibling(file.getFileName()+".1"),StandardCopyOption.REPLACE_EXISTING);
                }
                Files.writeString(file,batch.getValue(),StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
            }
        }catch(InterruptedException stopped){Thread.currentThread().interrupt();return;}
        catch(Exception error){
            long now=System.nanoTime();if(now>nextFailureWarning){nextFailureWarning=now+30_000_000_000L;
                com.mojang.logging.LogUtils.getLogger().warn("[AeroIE CustomAim] Diagnostic writer failed at {}",DIRECTORY,error);}
        }
    }
}
