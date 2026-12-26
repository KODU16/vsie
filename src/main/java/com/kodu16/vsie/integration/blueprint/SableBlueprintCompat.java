package com.kodu16.vsie.integration.blueprint;

import com.kodu16.vsie.utility.NbtUtf8;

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
    private static final String LIBRARY = "VsieLibraryNamespace";
    private static final String COMPONENT = "VsieComponentId", DENIED = "VsieMissingComponent";
    private static final Map<Object, CustomComponentIdentity.Installed> INSTALLED = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Set<String>> WARNED = Collections.synchronizedMap(new WeakHashMap<>());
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
                        afterLoad(args[0], (BlockEntity) args[1], (CompoundTag) args[2]);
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
            var definition = device.getDefinition(); definition.normalizeAndValidate();
            tag.putString(COMPONENT, definition.componentId); tag.remove(PACKAGE);
            if (definition.isLibraryPart()) {
                // Published devices are referenced by identity; blueprints do not export a second editable copy.
                tag.putString(LIBRARY, definition.libraryNamespace);
                tag.remove(definitionKey(definition.deviceType));
                return tag;
            }
            tag.remove(LIBRARY);
            NbtUtf8.put(tag, definitionKey(definition.deviceType), definition.toJson());
            // Enabled by default: retain the portable embedded-resource behavior when the server allows it.
            if (com.kodu16.vsie.config.CustomDeviceServerConfig.embedCustomAssetsInBlueprints()) {
                byte[] bytes = BlueprintCustomAssets.capture(definition);
                String hash = BlueprintAssetBundle.hash(bytes);
                sidecar.putByteArray("custom_" + hash, bytes); tag.putString(PACKAGE, hash);
            }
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

    private static String definitionKey(String type) {
        return switch (type) {
            case "weapon" -> "CustomWeaponDefinition";
            case "thruster" -> "CustomThrusterDefinition";
            case "decoration" -> "CustomDecorationDefinition";
            default -> "CustomDeviceDefinition";
        };
    }
    private static String customType(Object context) throws ReflectiveOperationException {
        var block = ((net.minecraft.world.level.block.state.BlockState) call(context, "state")).getBlock();
        if (block == vsieBlocks.CUSTOM_TURRET_BLOCK.get()) return "turret";
        if (block == vsieBlocks.CUSTOM_WEAPON_BLOCK.get()) return "weapon";
        if (block == vsieBlocks.CUSTOM_THRUSTER_BLOCK.get()) return "thruster";
        if (block == vsieBlocks.CUSTOM_DECORATION_BLOCK.get()) return "decoration";
        return null;
    }
    private static void warnMissing(Object context, ServerLevel level, String name, String identity) throws ReflectiveOperationException {
        Object session = call(context, "session");
        if (!WARNED.computeIfAbsent(session, ignored -> new HashSet<>()).add(identity + "/" + name)) return;
        // The public placement API has no initiating-player field; notify players in the destination dimension once per type.
        var message = net.minecraft.network.chat.Component.translatable("message.vsie.blueprint.missing_component",name,identity)
                .withStyle(net.minecraft.ChatFormatting.AQUA);
        for (var player : level.players()) player.sendSystemMessage(message);
    }
    private static void afterLoad(Object context, BlockEntity block, CompoundTag tag) throws ReflectiveOperationException {
        ServerLevel level = (ServerLevel) call(context, "level");
        if (block instanceof CustomDeviceBlockEntity && tag.getBoolean(DENIED)) {
            // Do not leave a default, invisible or partially functional replacement for an unavailable custom component.
            if (level.getBlockEntity(block.getBlockPos()) == block) level.removeBlock(block.getBlockPos(), false);
            return;
        }
        block.setChanged();
        level.sendBlockUpdated(block.getBlockPos(), block.getBlockState(), block.getBlockState(), 3);
    }

    private static void beforeLoad(Object context, CompoundTag tag) throws Exception {
        CompoundTag sidecar = sidecar(context); ServerLevel level = (ServerLevel) call(context, "level");
        String type = customType(context);
        if (type != null) {
            CustomDeviceDefinition source = null, definition = null;
            boolean exceedsBoneLimit = false;
            try {
                String json = NbtUtf8.get(tag, definitionKey(type));
                if (!json.isBlank()) source = CustomDeviceDefinition.fromJson(json);
                if (source == null && tag.contains(PACKAGE)) {
                    byte[] bytes = sidecar.getByteArray("custom_" + tag.getString(PACKAGE));
                    source = CustomDeviceDefinition.fromJson(BlueprintAssetBundle.decode(bytes).definition());
                }
                boolean embedded = com.kodu16.vsie.config.CustomDeviceServerConfig.embedCustomAssetsInBlueprints();
                if (embedded && tag.contains(PACKAGE)) {
                    String hash = tag.getString(PACKAGE); byte[] bytes = sidecar.getByteArray("custom_" + hash);
                    try {
                        definition = BlueprintCustomAssets.install(bytes, hash);
                        BlueprintCustomSavedData.get(level).put(hash, bytes);
                    } catch (IOException | IllegalArgumentException error) {
                        // A damaged/legacy sidecar can still bind a legitimately installed server component.
                        com.mojang.logging.LogUtils.getLogger().warn("[AeroIE] Cannot restore embedded blueprint component", error);
                    }
                }
                if (definition == null && tag.contains(LIBRARY)) {
                    definition = CustomDeviceStorage.findLibraryDefinition(type, tag.getString(COMPONENT), tag.getString(LIBRARY));
                } else if (definition == null) {
                    String identity = tag.getString(COMPONENT);
                    if (identity.isBlank() && source != null) identity = source.componentId;
                    Object session = call(context, "session");
                    var installed = INSTALLED.computeIfAbsent(session, ignored -> {
                        CustomLibraryPackages.refresh();
                        return CustomComponentIdentity.installed();
                    });
                    definition = installed.resolve(type, identity, source);
                }
                if (definition != null && !type.equals(definition.deviceType)) definition = null;
                // Blueprint placement obeys the same budget as items while existing blocks remain readable.
                if (definition != null) {
                    exceedsBoneLimit = com.kodu16.vsie.content.aeroie_custom.CustomDeviceResourceGuard
                            .exceedsPlacementBoneLimit(definition);
                }
            } catch (IOException | RuntimeException error) {
                definition = null;
                com.mojang.logging.LogUtils.getLogger().warn("[AeroIE] Cannot resolve blueprint component", error);
            }
            if (definition == null || exceedsBoneLimit) {
                // Mapper exceptions fall back to native NBT loading, so mark rejection explicitly instead of throwing.
                for (String deviceType : CustomDeviceDefinition.DEVICE_TYPES) tag.remove(definitionKey(deviceType));
                String identity = source == null ? tag.getString(COMPONENT) : source.componentId;
                tag.putBoolean(DENIED, true); tag.remove(PACKAGE);
                if (exceedsBoneLimit) {
                    Object session = call(context, "session");
                    if (WARNED.computeIfAbsent(session, ignored -> new HashSet<>()).add("bone-limit/" + definition.componentId)) {
                        var message = net.minecraft.network.chat.Component.translatable("tooltip.vsie.custom_part.bone_limit")
                                .withStyle(net.minecraft.ChatFormatting.RED);
                        for (var player : level.players()) player.sendSystemMessage(message);
                    }
                } else {
                    warnMissing(context, level, source == null ? type : source.name, identity);
                }
                return;
            }
            NbtUtf8.put(tag, definitionKey(type), definition.toJson());
            tag.putString(COMPONENT, definition.componentId); tag.remove(PACKAGE); tag.remove(LIBRARY); tag.remove(DENIED);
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
