package com.kodu16.vsie.foundation.projectile;

import com.kodu16.vsie.vsie;
import com.mojang.logging.LogUtils;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Persist native CBC entities separately so entity storage cannot unload them with empty terrain chunks. */
@EventBusSubscriber(modid=vsie.ID)
public final class CbcFlightSavedData extends SavedData {
    private static final Factory<CbcFlightSavedData> FACTORY=new Factory<>(CbcFlightSavedData::new,CbcFlightSavedData::load,null);
    private final Map<UUID,Entity> active=new LinkedHashMap<>();
    private final ArrayList<CompoundTag> pending=new ArrayList<>();
    private boolean restored;
    private static CbcFlightSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY,"aeroie_cbc_flights");
    }
    private static CbcFlightSavedData load(CompoundTag tag,HolderLookup.Provider registries) {
        CbcFlightSavedData data=new CbcFlightSavedData();
        for (Tag entry : tag.getList("Entities",Tag.TAG_COMPOUND)) data.pending.add(((CompoundTag)entry).copy());
        return data;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void joined(EntityJoinLevelEvent event) {
        Entity entity=event.getEntity();
        if (event.isCanceled() || !(entity instanceof CbcCachedEntity) || !(event.getLevel() instanceof ServerLevel level)) return;
        // Saved shells must regain their synchronized enemy flag before entity tracking begins.
        EnemyCbcIdentity.restore(entity);
        CbcFlightSavedData data=get(level);
        Entity existing=data.active.get(entity.getUUID());
        if (existing != null && existing != entity && !existing.isRemoved()) { event.setCanceled(true); return; }
        data.active.put(entity.getUUID(),entity); data.setDirty();
        com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonTracerEffects.synchronize(entity, false, null);
    }
    @SubscribeEvent public static void left(EntityLeaveLevelEvent event) {
        Entity entity=event.getEntity();
        if (!(entity instanceof CbcCachedEntity) || !(event.getLevel() instanceof ServerLevel level)) return;
        CbcFlightSavedData data=get(level);
        if (data.active.remove(entity.getUUID(),entity)) data.setDirty();
        com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonTracerEffects.synchronize(entity, true, null);
    }
    @SubscribeEvent public static void beforeTick(ServerTickEvent.Pre event) {
        for (ServerLevel level : event.getServer().getAllLevels()) {
            CbcFlightSavedData data=get(level);
            if (!data.restored) {
                data.restored=true;
                ArrayList<CompoundTag> remaining=new ArrayList<>();
                for (CompoundTag tag : data.pending) {
                    if (tag.hasUUID("UUID") && data.active.containsKey(tag.getUUID("UUID"))) continue;
                    Entity entity=EntityType.loadEntityRecursive(tag,level,value -> value);
                    if (!(entity instanceof CbcCachedEntity)) { remaining.add(tag); continue; }
                    entity.tickCount=tag.getInt("AeroIECbcTickCount");
                    if (!level.addFreshEntity(entity)) {
                        data.active.remove(entity.getUUID(),entity);
                        LogUtils.getLogger().warn("Unable to restore cached CBC flight {}",entity.getUUID());
                    }
                }
                data.pending.clear(); data.pending.addAll(remaining); data.setDirty();
            }
            // Only the CBC registry is visited; never walk all world entities or reload flight chunks.
            if (event.getServer().getTickCount()%20 == 0 && !data.active.isEmpty()) {
                data.active.values().removeIf(entity -> entity.isRemoved() || !entity.isAddedToLevel()); data.setDirty();
            }
        }
    }
    @SubscribeEvent public static void synchronizeVisuals(ServerTickEvent.Post event) {
        if ((event.getServer().getTickCount() & 1) != 0) return;
        for (ServerLevel level : event.getServer().getAllLevels()) {
            // The existing native-flight registry is bounded by active shells, not world entities or terrain chunks.
            for (Entity entity : get(level).active.values())
                com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonTracerEffects.synchronize(entity, entity.isRemoved(), null);
        }
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries) {
        ListTag entities=new ListTag();
        for (CompoundTag unloaded : pending) entities.add(unloaded.copy());
        for (Entity entity : active.values()) {
            if (entity.isRemoved() || !entity.isAddedToLevel()) continue;
            CompoundTag state=entity.saveWithoutId(new CompoundTag());
            state.putString("id",BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
            state.putInt("AeroIECbcTickCount",entity.tickCount);
            entities.add(state);
        }
        tag.put("Entities",entities); return tag;
    }
}
