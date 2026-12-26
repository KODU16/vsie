package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.sync.*;
import com.kodu16.vsie.registries.ModNetworking;
import com.kodu16.vsie.vsie;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.thread.SidedThreadGroups;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;

/** Verified disk cache is reusable; activation and every queued frame remain owned by the exact connection. */
@EventBusSubscriber(modid=vsie.ID,value=Dist.CLIENT)
public final class ServerLibraryClient {
    private static final ThreadPoolExecutor IO=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(128),task -> {
        Thread thread=new Thread(SidedThreadGroups.CLIENT,task,"AeroIE client library IO");thread.setDaemon(true);return thread;
    });
    private static volatile Pending pending;
    private static final class Pending {
        final Connection connection;final String hash;final int size;
        final String address;final Path folder;
        int received;Path temporary;OutputStream stream;
        Pending(Connection connection,String hash,int size){
            this.connection=connection;this.hash=hash;this.size=size;
            // Use the resolved endpoint, including its port, rather than a user-editable server-list name.
            var remote=connection.getRemoteAddress();
            if(remote instanceof java.net.InetSocketAddress socket) {
                String ip=socket.getAddress()==null?socket.getHostString():socket.getAddress().getHostAddress();
                address=ip.toLowerCase(java.util.Locale.ROOT)+":"+socket.getPort();
            } else address=String.valueOf(remote);
            String label=address.replaceAll("[^a-zA-Z0-9._-]","_");
            String identity=java.util.UUID.nameUUIDFromBytes(address.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            folder=ServerLibraryArchive.cache().resolve("client").resolve("server_"+label+"_"+identity);
        }
    }
    private ServerLibraryClient(){ }
    private static boolean current(Pending item) {
        var listener=Minecraft.getInstance().getConnection();
        return pending==item && listener!=null && listener.getConnection()==item.connection && item.connection.isConnected();
    }
    private static void submit(Pending item,Runnable task) {
        try{IO.execute(task);}catch(RejectedExecutionException error){fail(item,error);}
    }
    public static void offer(ServerLibraryPackets.Offer offer,Connection connection) {
        // ReplayAssets owns the recorded archive; replay connections cannot answer a new request.
        if (com.kodu16.vsie.integration.replay.ReplayAssets.active()) return;
        var listener=Minecraft.getInstance().getConnection();
        if(listener==null || listener.getConnection()!=connection || !connection.isConnected())return;
        if(!offer.hash().matches("[a-f0-9]{64}") || offer.size()<1 || offer.size()>ServerLibraryArchive.MAX_BYTES)return;
        Pending old=pending,item=new Pending(connection,offer.hash(),offer.size());pending=item;
        // Announce cache verification as well as downloads so every synchronization has a visible start.
        message("receiving");
        submit(item,() -> {
            close(old);
            if(!current(item))return;
            try {
                Path folder=item.folder;Files.createDirectories(folder);
                Files.writeString(folder.resolve("address.txt"),item.address,java.nio.charset.StandardCharsets.UTF_8);
                Path cached=folder.resolve(item.hash+".zip");
                if(Files.isRegularFile(cached) && Files.size(cached)==item.size && ServerLibraryArchive.hash(cached).equals(item.hash)) {
                    Path root=ServerLibraryArchive.install(cached,item.hash,item.folder);activate(item,root,cached);return;
                }
                item.temporary=Files.createTempFile(folder,"download-",".part");item.stream=Files.newOutputStream(item.temporary);
                Minecraft.getInstance().execute(() -> {
                    if(current(item)){ModNetworking.sendToServer(new ServerLibraryPackets.Request(item.hash));}
                });
            }catch(IOException|RuntimeException error){fail(item,error);}
        });
    }
    public static void chunk(ServerLibraryPackets.Chunk packet,Connection connection) {
        Pending item=pending;
        if(item==null || item.connection!=connection || !current(item))return;
        if(!item.hash.equals(packet.hash()) || packet.total()!=item.size || packet.offset()!=item.received
                || packet.bytes().length<1 || packet.bytes().length>ServerLibraryPackets.CHUNK_BYTES
                || item.received+(long)packet.bytes().length>item.size){fail(item,new IOException("Invalid custom library frame"));return;}
        item.received+=packet.bytes().length;boolean complete=item.received==item.size;
        submit(item,() -> {
            if(!current(item)) {close(item);return;}
            try {
                if(item.stream==null)throw new IOException("Custom library receiver is not ready");
                item.stream.write(packet.bytes());
                if(!complete)return;
                item.stream.close();item.stream=null;
                if(Files.size(item.temporary)!=item.size || !ServerLibraryArchive.hash(item.temporary).equals(item.hash))
                    throw new IOException("Custom library checksum mismatch");
                Path target=item.temporary.getParent().resolve(item.hash+".zip");
                Files.move(item.temporary,target,StandardCopyOption.REPLACE_EXISTING);item.temporary=null;
                Path root=ServerLibraryArchive.install(target,item.hash,item.folder);activate(item,root,target);
            }catch(IOException|RuntimeException error){fail(item,error);}
        });
    }
    private static void activate(Pending item,Path root,Path zip) {
        Minecraft mc=Minecraft.getInstance();mc.execute(() -> {
            if(!current(item))return;
            // Publish roots only after all bytes, hashes, paths and extracted files have been verified.
            // Integrated clients must author into the same library that their server validates during placement.
            ServerLibraryMirror.activate(mc.hasSingleplayerServer()?null:root,zip);
            CustomLibraryPacks.rememberServerPack(item.address,item.hash,item.folder);
            CustomDeviceAssetCache.invalidateMeshes();CustomDeviceAssetCache.invalidateBlueprintMaterials();
            Runnable ready=() -> {
                // Existing browsers remeasure the newly available OBJ or native GeckoLib geometry.
                if(mc.screen instanceof CustomCraftingScreen screen)screen.serverAssetsReady();
                else if(mc.screen instanceof CustomDeviceSelectorScreen || mc.screen instanceof CustomDeviceEditorScreen)
                    mc.screen.resize(mc,mc.screen.width,mc.screen.height);
                message("ready");
                // Only a successfully mounted replacement may retire the previous version for this IP.
                submit(item,() -> prunePrevious(item));
            };
            // Rejoining a server whose unchanged library is still mounted needs no second reload.
            if(CustomLibraryPacks.sameServerPack(zip,CustomLibraryPacks.loadedServerPack())) {
                com.mojang.logging.LogUtils.getLogger().info("AeroIE reused loaded server library {} for {}",item.hash,item.address);
                ready.run();return;
            }
            com.mojang.logging.LogUtils.getLogger().info("AeroIE reloading resources for server library {} from {}",item.hash,item.address);
            mc.reloadResourcePacks().whenComplete((unused,error) -> mc.execute(() -> {
                if(!current(item))return;
                if(error!=null){fail(item,error);return;}
                ready.run();
            }));
        });
    }
    private static void prunePrevious(Pending item) {
        if(!current(item))return;
        Path folder=item.folder.toAbsolutePath().normalize();
        Path base=ServerLibraryArchive.cache().resolve("client");
        if(!folder.startsWith(base) || folder.equals(base))return;
        try(var entries=Files.list(folder)) {
            for(Path entry:entries.toList()) {
                String name=entry.getFileName().toString();
                // Delete only owned hash versions, never address metadata, unrelated files or another server's folder.
                if(!name.matches("[a-f0-9]{64}(\\.zip)?") || name.equals(item.hash) || name.equals(item.hash+".zip"))continue;
                Path target=entry.toAbsolutePath().normalize();
                if(!target.startsWith(folder) || !target.getParent().equals(folder) || Files.isSymbolicLink(target))continue;
                try(var paths=Files.walk(target)) {
                    for(Path path:paths.sorted(java.util.Comparator.reverseOrder()).toList())Files.deleteIfExists(path);
                }
            }
        } catch(IOException error) {
            com.mojang.logging.LogUtils.getLogger().warn("Cannot retire previous AeroIE cache for {}",item.address,error);
        }
    }

    private static void fail(Pending item,Throwable error) {
        Minecraft.getInstance().execute(() -> {
            if(!current(item))return;pending=null;message("failed");
            com.mojang.logging.LogUtils.getLogger().warn("Cannot synchronize AeroIE server library",error);
        });
        try{IO.execute(() -> close(item));}catch(RejectedExecutionException ignored){ }
    }
    private static void close(Pending item) {
        if(item==null)return;
        try{if(item.stream!=null)item.stream.close();}catch(IOException ignored){ }
        item.stream=null;
        try{if(item.temporary!=null)Files.deleteIfExists(item.temporary);}catch(IOException ignored){ }
        item.temporary=null;
    }
    private static void message(String key) {
        var player=Minecraft.getInstance().player;
        if(player!=null)player.displayClientMessage(Component.translatable("message.vsie.server_library."+key).withStyle(net.minecraft.ChatFormatting.AQUA),false);
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        Pending old=pending;pending=null;ServerLibraryMirror.clear();
        try{IO.execute(() -> close(old));}catch(RejectedExecutionException ignored){ }
        // Return to local resources without forcing a reload on disconnect; the next activation
        // or any vanilla reload rebuilds the pack list without the server library.
        CustomDeviceAssetCache.invalidateMeshes();
    }
}
