package com.kodu16.vsie.integration.blueprint;

import com.kodu16.vsie.content.aeroie_custom.*;
import com.kodu16.vsie.content.worldobj.*;
import com.kodu16.vsie.registries.vsieBlocks;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import java.io.IOException;
import java.lang.reflect.*;
import java.util.*;

/** Runtime adapter for the optional public mapper API; absent blueprint jars never link into AeroIE. */
public final class SableBlueprintCompat {
    public static final String SIDECAR = "vsie:custom_assets";
    private static final String PACKAGE = "VsieBlueprintPackage";
    private static final String API = "dev.rew1nd.sableschematicapi.api.blueprint.";
    private SableBlueprintCompat() { }

    public static void setup(FMLCommonSetupEvent event) {
        if (ModList.get().isLoaded("sable_schematic_api")) event.enqueueWork(SableBlueprintCompat::register);
    }
    private static void register() {
        try {
            Class<?> mapper = Class.forName(API + "SableBlueprintBlockMapper");
            Class<?> registry = Class.forName(API + "SableBlueprintMapperRegistry");
            Object adapter = Proxy.newProxyInstance(mapper.getClassLoader(), new Class<?>[]{mapper}, (proxy, method, args) -> {
                return switch (method.getName()) {
                    case "save" -> save(args[0], (CompoundTag) args[1]);
                    case "beforeLoadBlockEntity" -> { beforeLoad(args[0], (CompoundTag) args[1]); yield null; }
                    case "afterLoadBlockEntity" -> {
                        BlockEntity block = (BlockEntity) args[1]; block.setChanged();
                        ServerLevel level = (ServerLevel) call(args[0], "level");
                        level.sendBlockUpdated(block.getBlockPos(), block.getBlockState(), block.getBlockState(), 3);
                        yield null;
                    }
                    case "toString" -> "AeroIE portable custom blueprint mapper";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> method.isDefault() ? InvocationHandler.invokeDefault(proxy, method, args) : null;
                };
            });
            Method registration = registry.getMethod("register", Block.class, mapper);
            for (Block block : List.of(vsieBlocks.CUSTOM_TURRET_BLOCK.get(), vsieBlocks.CUSTOM_WEAPON_BLOCK.get(),
                    vsieBlocks.CUSTOM_THRUSTER_BLOCK.get(), vsieBlocks.CUSTOM_DECORATION_BLOCK.get(), vsieBlocks.WORLD_OBJ_BLOCK.get()))
                registration.invoke(null, block, adapter);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Installed Sable Blueprint does not provide the required public mapper API", e);
        }
    }
    private static Object call(Object object, String method) throws ReflectiveOperationException {
        return object.getClass().getMethod(method).invoke(object);
    }
    private static CompoundTag sidecar(Object context) throws ReflectiveOperationException {
        CompoundTag global = (CompoundTag) call(call(context, "session"), "globalExtraData");
        if (!global.contains(SIDECAR, Tag.TAG_COMPOUND)) global.put(SIDECAR, new CompoundTag());
        return global.getCompound(SIDECAR);
    }

    private static CompoundTag save(Object context, CompoundTag defaultTag) throws Exception {
        if (defaultTag == null) return null;
        CompoundTag tag = defaultTag.copy(), sidecar = sidecar(context);
        ServerLevel level = (ServerLevel) call(context, "level");
        BlockEntity block = (BlockEntity) call(context, "blockEntity");
        if (block instanceof CustomDeviceBlockEntity device) {
            byte[] bytes = BlueprintCustomAssets.capture(device.getDefinition());
            String hash = BlueprintAssetBundle.hash(bytes);
            sidecar.putByteArray("custom_" + hash, bytes); tag.putString(PACKAGE, hash);
        } else if (block instanceof WorldObjBlockEntity obj) {
            Set<UUID> assets = new HashSet<>(); assets.add(obj.assetId()); obj.bones().forEach(b -> assets.add(b.asset()));
            for (UUID id : assets) {
                var entry = WorldObjSavedData.get(level).entry(id);
                if (entry == null) throw new IOException("Missing save-local OBJ asset: " + id);
                sidecar.putByteArray("obj_" + id, entry.bundle());
            }
        }
        return tag;
    }

    private static void beforeLoad(Object context, CompoundTag tag) throws Exception {
        CompoundTag sidecar = sidecar(context); ServerLevel level = (ServerLevel) call(context, "level");
        if (tag.contains(PACKAGE)) {
            String hash = tag.getString(PACKAGE); byte[] bytes = sidecar.getByteArray("custom_" + hash);
            CustomDeviceDefinition definition = BlueprintCustomAssets.install(bytes, hash);
            BlueprintCustomSavedData.get(level).put(hash, bytes);
            String key = switch (definition.deviceType) {
                case "weapon" -> "CustomWeaponDefinition";
                case "thruster" -> "CustomThrusterDefinition";
                case "decoration" -> "CustomDecorationDefinition";
                default -> "CustomDeviceDefinition";
            };
            tag.putString(key, definition.toJson()); tag.remove(PACKAGE);
        } else if (tag.hasUUID("Asset")) {
            try {
                WorldObjBlueprintAssets.restore(tag, id -> {
                    if (sidecar.contains("obj_" + id)) return sidecar.getByteArray("obj_" + id);
                    // Older same-save blueprints can use the live store, but still receive fresh copy IDs.
                    var entry = WorldObjSavedData.get(level).entry(id);
                    return entry == null ? null : entry.bundle();
                }, (id, bytes) -> WorldObjSavedData.get(level).put(id, new WorldObjSavedData.Entry(bytes)));
            } catch (IOException | IllegalArgumentException e) {
                // The API reports mapper failures but then loads NBT: never let old IDs survive that fallback.
                tag.remove("Asset"); tag.remove("Bones");
                throw e;
            }
        }
    }
}
