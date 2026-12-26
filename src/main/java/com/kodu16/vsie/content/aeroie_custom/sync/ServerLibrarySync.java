package com.kodu16.vsie.content.aeroie_custom.sync;

import com.kodu16.vsie.registries.ModNetworking;
import com.kodu16.vsie.vsie;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.thread.SidedThreadGroups;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.concurrent.*;

/** Shared disk-backed snapshot and globally bounded round-robin transfers keep asset IO off the world tick. */
@EventBusSubscriber(modid = vsie.ID)
public final class ServerLibrarySync {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(SidedThreadGroups.SERVER, task, "AeroIE server library IO"); thread.setDaemon(true); return thread;
    });
    private static final Map<UUID,String> OFFERED = new HashMap<>();
    private static final Map<UUID,Transfer> TRANSFERS = new LinkedHashMap<>();
    private static MinecraftServer owner;
    private static ServerLibraryArchive.Snapshot current;
    private static CompletableFuture<ServerLibraryArchive.Snapshot> building;
    private static boolean reading;
    private static int cursor;
    private static final class Transfer {
        final ServerPlayer player; final ServerLibraryArchive.Snapshot source; int offset;
        Transfer(ServerPlayer player,ServerLibraryArchive.Snapshot source) { this.player=player;this.source=source; }
    }
    private record Read(Transfer transfer,int offset) { }
    private record Frame(Read read,byte[] bytes) { }
    private ServerLibrarySync() { }
    @SubscribeEvent public static void started(ServerStartedEvent event) { refresh(event.getServer()); }
    @SubscribeEvent public static void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // A replacement connection must receive its own offer even when it has the same player UUID.
            OFFERED.remove(player.getUUID()); TRANSFERS.remove(player.getUUID()); refresh(player.server);
        }
    }
    public static void refresh(MinecraftServer server) {
        owner=server;
        // The integrated host already reads local files; build transfer caches only for actual network clients.
        boolean networkClients = server.getPlayerList().getPlayers().stream()
                .anyMatch(player -> !player.connection.getConnection().isMemoryConnection());
        if (!networkClients) {
            IO.execute(() -> {
                // Local ZIP imports remain available without manufacturing a network snapshot.
                for (String error : com.kodu16.vsie.content.aeroie_custom.CustomLibraryPackages.refresh())
                    com.mojang.logging.LogUtils.getLogger().warn("AeroIE server library: {}", error);
            });
            return;
        }
        if (building!=null && !building.isDone()) return;
        building=CompletableFuture.supplyAsync(() -> {
            try { return ServerLibraryArchive.capture(); }
            catch (IOException e) { throw new CompletionException(e); }
        },IO);
        building.whenComplete((snapshot,error) -> server.execute(() -> {
            if (owner!=server || !server.isRunning()) return;
            if (error!=null) { com.mojang.logging.LogUtils.getLogger().error("Cannot prepare AeroIE server library",error); return; }
            current=snapshot;
            for (var player:server.getPlayerList().getPlayers()) {
                // LAN guests receive resources; their local host never downloads its own library into a second copy.
                if (player.connection.getConnection().isMemoryConnection()) continue;
                if (snapshot.hash().equals(OFFERED.get(player.getUUID()))) continue;
                TRANSFERS.remove(player.getUUID()); OFFERED.put(player.getUUID(),snapshot.hash());
                ModNetworking.sendToPlayer(new ServerLibraryPackets.Offer(snapshot.hash(),snapshot.size()),player);
            }
        }));
    }
    public static void request(ServerPlayer player,String hash) {
        if (current==null || !hash.equals(OFFERED.get(player.getUUID())) || !hash.equals(current.hash()) || player.server!=owner
                || owner.getPlayerList().getPlayer(player.getUUID())!=player || !player.connection.getConnection().isConnected()) return;
        Transfer pending=TRANSFERS.get(player.getUUID());
        if (pending==null || pending.player!=player) TRANSFERS.put(player.getUUID(),new Transfer(player,current));
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        if (event.getServer()!=owner || reading || TRANSFERS.isEmpty()) return;
        var all=new ArrayList<>(TRANSFERS.values()); var reads=new ArrayList<Read>(); var offsets=new IdentityHashMap<Transfer,Integer>();
        // At most eight 24-KiB frames globally per tick, four per player, rotating the starting connection.
        int start=Math.floorMod(cursor++,all.size());
        for(int round=0;round<4 && reads.size()<8;round++) for(int i=0;i<all.size() && reads.size()<8;i++) {
            var transfer=all.get((start+i)%all.size()); int offset=offsets.getOrDefault(transfer,transfer.offset);
            if(offset>=transfer.source.size()) continue;
            reads.add(new Read(transfer,offset));offsets.put(transfer,Math.min(transfer.source.size(),offset+ServerLibraryPackets.CHUNK_BYTES));
        }
        MinecraftServer server=owner; reading=true;
        CompletableFuture.supplyAsync(() -> {
            var frames=new ArrayList<Frame>();
            for(var read:reads) {
                int count=Math.min(ServerLibraryPackets.CHUNK_BYTES,read.transfer.source.size()-read.offset);
                byte[] bytes=new byte[count];
                try(var channel=FileChannel.open(read.transfer.source.zip(),StandardOpenOption.READ)) {
                    channel.position(read.offset);ByteBuffer buffer=ByteBuffer.wrap(bytes);
                    while(buffer.hasRemaining()) if(channel.read(buffer)<0)throw new EOFException();
                    frames.add(new Frame(read,bytes));
                } catch(IOException error) { throw new CompletionException(error); }
            }
            return frames;
        },IO).whenComplete((frames,error) -> server.execute(() -> {
            if(owner!=server)return;reading=false;
            if(error!=null) { TRANSFERS.clear();com.mojang.logging.LogUtils.getLogger().warn("AeroIE library transfer failed",error);return; }
            for(var frame:frames) {
                var transfer=frame.read.transfer;UUID id=transfer.player.getUUID();
                if(TRANSFERS.get(id)!=transfer || server.getPlayerList().getPlayer(id)!=transfer.player
                        || !transfer.player.connection.getConnection().isConnected() || transfer.offset!=frame.read.offset) continue;
                ModNetworking.sendToPlayer(new ServerLibraryPackets.Chunk(transfer.source.hash(),transfer.source.size(),transfer.offset,frame.bytes),transfer.player);
                transfer.offset+=frame.bytes.length;
                if(transfer.offset==transfer.source.size())TRANSFERS.remove(id);
            }
        }));
    }
    @SubscribeEvent public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id=event.getEntity().getUUID();
        // A late logout from the replaced connection cannot revoke its successor's offer or transfer.
        if (owner!=null && owner.getPlayerList().getPlayer(id)!=null && owner.getPlayerList().getPlayer(id)!=event.getEntity()) return;
        TRANSFERS.remove(id);OFFERED.remove(id);
    }
    @SubscribeEvent public static void stopping(ServerStoppingEvent event) {
        if(owner!=event.getServer())return;
        owner=null;current=null;building=null;reading=false;TRANSFERS.clear();OFFERED.clear();
    }
}
