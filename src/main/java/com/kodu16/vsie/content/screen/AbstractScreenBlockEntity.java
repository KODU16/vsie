package com.kodu16.vsie.content.screen;

import com.kodu16.vsie.content.screen.server.ServerInfoGetter;
import com.kodu16.vsie.foundation.RelativeBlockPosNbt;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.instance.SingletonAnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.constant.dataticket.SerializableDataTicket;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public abstract class AbstractScreenBlockEntity extends SmartBlockEntity implements GeoBlockEntity {
    private static final String LINKED_CONTROL_SEAT_POS_TAG = "LinkedControlSeatPos";
    private ItemStack renderStack = ItemStack.EMPTY;
    private String renderText = "Hello";
    private HolderLookup.Provider nbtRegistries;
    public int displaytype = 0;
    public static SerializableDataTicket<Integer> SCREEN_SPIN_X;
    public static SerializableDataTicket<Integer> SCREEN_SPIN_Y;
    public static SerializableDataTicket<Integer> SCREEN_OFFSET_X;
    public static SerializableDataTicket<Integer> SCREEN_OFFSET_Y;
    public static SerializableDataTicket<Integer> SCREEN_OFFSET_Z;

    public int spinx;
    public int spiny;
    public int offsetx;
    public int offsety;
    public int offsetz;

    public float clientJVMpercentage = 0;
    public float serverJVMpercentage = 0;
    public int tps = 0;
    public int phystps = 0;

    private static final int SERVERINFO_HISTORY_LIMIT = 20;
    private static final int SERVERINFO_SAMPLE_INTERVAL = 100;
    private int serverInfoHistorySize = 0;
    private int serverInfoSampleTickCounter = 0;
    private int serverInfoSampleSequence = 0;
    private int clientConsumedSampleSequence = -1;
    private final float[] tpsHistory = new float[SERVERINFO_HISTORY_LIMIT];
    private final float[] physTpsHistory = new float[SERVERINFO_HISTORY_LIMIT];
    private final float[] serverMemoryHistory = new float[SERVERINFO_HISTORY_LIMIT];
    private final float[] clientMemoryHistory = new float[SERVERINFO_HISTORY_LIMIT];

    private UUID radarPlayerUuid;
    private Vector3d radarControlSeatWorldPos = new Vector3d();
    // Function: sync a render-ready radar snapshot onto the screen block entity itself.
    private Map<String, Object> radarShipsData = new LinkedHashMap<>();
    private String radarEnemy = "";
    private String radarAlly = "";
    private String radarLockedEnemySlug = "";
    private BlockPos linkedControlSeatPos = BlockPos.ZERO;


    private final AnimatableInstanceCache cache = new SingletonAnimatableInstanceCache(this);

    public AbstractScreenBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
    }

    public ItemStack getRenderStack() { return renderStack; }
    public String getRenderText() { return renderText; }

    public abstract String getDisplaytype();

    public BlockPos getLinkedControlSeatPos() {
        return linkedControlSeatPos;
    }

    public void setLinkedControlSeatPos(BlockPos linkedControlSeatPos) {
        this.linkedControlSeatPos = linkedControlSeatPos == null ? BlockPos.ZERO : linkedControlSeatPos.immutable();
        setChanged();
    }

    public void setscreendisplaytype(int type) {
        int normalizedType = Math.floorMod(type, 2);
        if (this.displaytype == normalizedType) {
            return;
        }
        // Function: synchronize mode changes immediately instead of waiting for the server-info sampling tick.
        this.displaytype = normalizedType;
        setChanged();
    }

    public UUID getRadarPlayerUuid() {
        return radarPlayerUuid;
    }

    public void setRadarPlayerUuid(UUID radarPlayerUuid) {
        this.radarPlayerUuid = radarPlayerUuid;
        setChanged();
    }

    public boolean hasRadarPlayer() {
        return radarPlayerUuid != null;
    }

    public Vector3d getRadarControlSeatWorldPos() {
        return new Vector3d(radarControlSeatWorldPos);
    }

    public void setRadarControlSeatWorldPos(Vector3d worldPos) {
        this.radarControlSeatWorldPos = new Vector3d(worldPos);
        setChanged();
    }

    public Map<String, Object> getRadarShipsData() {
        return radarShipsData;
    }

    public String getRadarEnemy() {
        return radarEnemy;
    }

    public String getRadarAlly() {
        return radarAlly;
    }

    public String getRadarLockedEnemySlug() {
        return radarLockedEnemySlug;
    }

    // Function: persist a render-ready radar snapshot on the screen so any client can draw it.
    public void setRadarSnapshot(Map<String, Object> shipsData, String enemy, String ally, String lockedEnemySlug) {
        this.radarShipsData = copyRadarShipsData(shipsData);
        this.radarEnemy = enemy == null ? "" : enemy;
        this.radarAlly = ally == null ? "" : ally;
        this.radarLockedEnemySlug = lockedEnemySlug == null ? "" : lockedEnemySlug;
    }

    @Override
    public void tick() {
        super.tick();
        if(this.displaytype == 1) {
            if(this.level.isClientSide()) {
                long[] JVMc = ServerInfoGetter.getJVM();
                this.clientJVMpercentage = (float) JVMc[0] /JVMc[1];

                if (this.clientConsumedSampleSequence != this.serverInfoSampleSequence) {
                    this.clientConsumedSampleSequence = this.serverInfoSampleSequence;
                    pushServerInfoHistory(
                            clamp01((float) this.tps / 20f),
                            clamp01((float) this.phystps / 60f),
                            clamp01(this.serverJVMpercentage),
                            clamp01(this.clientJVMpercentage)
                    );
                }
            } else {
                long[] JVMs = ServerInfoGetter.getJVM();
                this.serverJVMpercentage = (float) JVMs[0] /JVMs[1];

                this.phystps = ServerInfoGetter.getServerPhysTPS(this.level);

                this.tps = (int) ServerInfoGetter.getServerTPS(this.level);

                this.serverInfoSampleTickCounter++;
                if (this.serverInfoSampleTickCounter >= SERVERINFO_SAMPLE_INTERVAL) {
                    this.serverInfoSampleTickCounter = 0;
                    this.serverInfoSampleSequence++;
                    setChanged();
                }
            }
        }
    }

    private void pushServerInfoHistory(float tpsRatio, float physTpsRatio, float serverMemoryRatio, float clientMemoryRatio) {
        if (serverInfoHistorySize < SERVERINFO_HISTORY_LIMIT) {
            int idx = serverInfoHistorySize++;
            tpsHistory[idx] = tpsRatio;
            physTpsHistory[idx] = physTpsRatio;
            serverMemoryHistory[idx] = serverMemoryRatio;
            clientMemoryHistory[idx] = clientMemoryRatio;
            return;
        }
        for (int i = 1; i < SERVERINFO_HISTORY_LIMIT; i++) {
            tpsHistory[i - 1] = tpsHistory[i];
            physTpsHistory[i - 1] = physTpsHistory[i];
            serverMemoryHistory[i - 1] = serverMemoryHistory[i];
            clientMemoryHistory[i - 1] = clientMemoryHistory[i];
        }
        int last = SERVERINFO_HISTORY_LIMIT - 1;
        tpsHistory[last] = tpsRatio;
        physTpsHistory[last] = physTpsRatio;
        serverMemoryHistory[last] = serverMemoryRatio;
        clientMemoryHistory[last] = clientMemoryRatio;
    }

    public int getServerInfoHistorySize() {
        return serverInfoHistorySize;
    }

    public float[] getTpsHistory() {
        return tpsHistory;
    }

    public float[] getPhysTpsHistory() {
        return physTpsHistory;
    }

    public float[] getServerMemoryHistory() {
        return serverMemoryHistory;
    }

    public float[] getClientMemoryHistory() {
        return clientMemoryHistory;
    }

    private static float clamp01(float value) {
        if (value < 0f) return 0f;
        return Math.min(value, 1f);
    }

    // 鏇存柊鏁版嵁鏃跺悓姝ュ埌瀹㈡埛绔?
    @Override
    public void setChanged() {
        super.setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 3);
        }
    }

    public void setdata(int spinx, int spiny, int offsetx, int offsety, int offsetz) {
        this.setAnimData(SCREEN_SPIN_X,spinx);
        this.spinx = spinx;
        this.setAnimData(SCREEN_SPIN_Y,spiny);
        this.spiny = spiny;
        this.setAnimData(SCREEN_OFFSET_X,offsetx);
        this.offsetx = offsetx;
        this.setAnimData(SCREEN_OFFSET_Y,offsety);
        this.offsety = offsety;
        this.setAnimData(SCREEN_OFFSET_Z,offsetz);
        this.offsetz = offsetz;
    }

    private HolderLookup.Provider currentNbtRegistries() {
        return nbtRegistries != null ? nbtRegistries : this.level.registryAccess();
    }

    private void withNbtRegistries(HolderLookup.Provider registries, Runnable action) {
        HolderLookup.Provider previous = this.nbtRegistries;
        this.nbtRegistries = registries;
        try {
            action.run();
        } finally {
            this.nbtRegistries = previous;
        }
    }

    @Override
    public void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientpacket) {
        super.write(tag, registries, clientpacket);
        // 淇濆瓨鏁版嵁鍒?NBT
        tag.put("RenderStack", renderStack.saveOptional(registries));
        tag.putString("RenderText", renderText);
        tag.putInt("type", displaytype);
        tag.putInt("spinx",spinx);
        tag.putInt("spiny",spiny);
        tag.putInt("offsetx",offsetx);
        tag.putInt("offsety",offsety);
        tag.putInt("offsetz",offsetz);
        //tag.putFloat("clientjvm",clientJVMpercentage);
        tag.putFloat("serverjvm",serverJVMpercentage);
        tag.putInt("tps",tps);
        tag.putInt("phystps",phystps);
        tag.putInt("serverInfoSampleSequence", serverInfoSampleSequence);
        if (radarPlayerUuid != null) {
            tag.putUUID("RadarPlayerUuid", radarPlayerUuid);
        }
        tag.putDouble("RadarSeatWorldX", radarControlSeatWorldPos.x);
        tag.putDouble("RadarSeatWorldY", radarControlSeatWorldPos.y);
        tag.putDouble("RadarSeatWorldZ", radarControlSeatWorldPos.z);
        tag.putString("RadarEnemy", radarEnemy);
        tag.putString("RadarAlly", radarAlly);
        tag.putString("RadarLockedEnemySlug", radarLockedEnemySlug);
        tag.put("RadarShipsData", writeRadarShipsData(radarShipsData));
        RelativeBlockPosNbt.write(tag, LINKED_CONTROL_SEAT_POS_TAG, getBlockPos(), this.linkedControlSeatPos);
    }

    @Override
    public void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientpacket) {
        super.read(tag, registries, clientpacket);
        if(tag.contains("RenderStack")) {
            renderStack = ItemStack.parseOptional(registries, tag.getCompound("RenderStack"));
        }
        if(tag.contains("RenderText")) {
            renderText = tag.getString("RenderText");
        }
        if(tag.contains("type")) {
            displaytype = tag.getInt("type");
        }
        if(tag.contains("spinx") && tag.contains("spiny") && tag.contains("offsetx") && tag.contains("offsety") && tag.contains("offsetz")) {
            this.spinx = tag.getInt("spinx");
            this.spiny = tag.getInt("spiny");
            this.offsetx = tag.getInt("offsetx");
            this.offsety = tag.getInt("offsety");
            this.offsetz = tag.getInt("offsetz");
            this.setdata(this.spinx,this.spiny,this.offsetx,this.offsety,this.offsetz);
        }

        if(tag.contains("serverjvm")) {this.serverJVMpercentage = tag.getFloat("serverjvm");}
        if(tag.contains("tps")) {this.tps = tag.getInt("tps");}
        if(tag.contains("phystps")) {this.phystps = tag.getInt("phystps");}
        if (tag.contains("serverInfoSampleSequence")) {
            this.serverInfoSampleSequence = tag.getInt("serverInfoSampleSequence");
        }

        radarPlayerUuid = tag.hasUUID("RadarPlayerUuid") ? tag.getUUID("RadarPlayerUuid") : null;
        radarControlSeatWorldPos = new Vector3d(
                tag.getDouble("RadarSeatWorldX"),
                tag.getDouble("RadarSeatWorldY"),
                tag.getDouble("RadarSeatWorldZ")
        );
        radarEnemy = tag.getString("RadarEnemy");
        radarAlly = tag.getString("RadarAlly");
        radarLockedEnemySlug = tag.getString("RadarLockedEnemySlug");
        radarShipsData = readRadarShipsData(tag);
        this.linkedControlSeatPos = RelativeBlockPosNbt.read(tag, LINKED_CONTROL_SEAT_POS_TAG, getBlockPos(), false);
    }

    // Function: keep only the radar fields that the screen renderer needs and preserve scan ordering.
    private static Map<String, Object> copyRadarShipsData(Map<String, Object> shipsData) {
        Map<String, Object> copiedShips = new LinkedHashMap<>();
        if (shipsData == null) {
            return copiedShips;
        }
        for (Map.Entry<String, Object> entry : shipsData.entrySet()) {
            if (!(entry.getValue() instanceof Map<?, ?> rawShipData)) {
                continue;
            }
            Map<String, Object> shipData = new LinkedHashMap<>();
            shipData.put("slug", stringValue(rawShipData.get("slug")));
            // Preserve optional ship labels when copying the radar snapshot.
            shipData.put("spawnerShip", Boolean.TRUE.equals(rawShipData.get("spawnerShip")));
            shipData.put("shipName", stringValue(rawShipData.get("shipName")));
            shipData.put("shipModel", stringValue(rawShipData.get("shipModel")));
            shipData.put("contactType", stringValue(rawShipData.get("contactType")));
            shipData.put("x", toDouble(rawShipData.get("x")));
            shipData.put("y", toDouble(rawShipData.get("y")));
            shipData.put("z", toDouble(rawShipData.get("z")));
            shipData.put("speed", toDouble(rawShipData.get("speed")));
            shipData.put("targetIndex", toInt(rawShipData.get("targetIndex")));
            copiedShips.put(entry.getKey(), shipData);
        }
        return copiedShips;
    }

    // Function: encode the radar snapshot as a compact NBT list for block-entity sync packets.
    private static ListTag writeRadarShipsData(Map<String, Object> shipsData) {
        ListTag shipList = new ListTag();
        for (Map.Entry<String, Object> entry : copyRadarShipsData(shipsData).entrySet()) {
            if (!(entry.getValue() instanceof Map<?, ?> rawShipData)) {
                continue;
            }
            CompoundTag shipTag = new CompoundTag();
            shipTag.putString("Key", entry.getKey());
            shipTag.putString("Slug", stringValue(rawShipData.get("slug")));
            // NBT synchronization keeps model/name fields available to physical radar screens.
            shipTag.putBoolean("SpawnerShip", Boolean.TRUE.equals(rawShipData.get("spawnerShip")));
            shipTag.putString("ShipName", stringValue(rawShipData.get("shipName")));
            shipTag.putString("ShipModel", stringValue(rawShipData.get("shipModel")));
            shipTag.putString("ContactType", stringValue(rawShipData.get("contactType")));
            shipTag.putDouble("X", toDouble(rawShipData.get("x")));
            shipTag.putDouble("Y", toDouble(rawShipData.get("y")));
            shipTag.putDouble("Z", toDouble(rawShipData.get("z")));
            shipTag.putDouble("Speed", toDouble(rawShipData.get("speed")));
            shipTag.putInt("TargetIndex", toInt(rawShipData.get("targetIndex")));
            shipList.add(shipTag);
        }
        return shipList;
    }

    // Function: rebuild the radar snapshot on the client so the screen can render without player-state lookups.
    private static Map<String, Object> readRadarShipsData(CompoundTag tag) {
        Map<String, Object> shipsData = new LinkedHashMap<>();
        if (!tag.contains("RadarShipsData")) {
            return shipsData;
        }
        ListTag shipList = tag.getList("RadarShipsData", Tag.TAG_COMPOUND);
        for (int i = 0; i < shipList.size(); i++) {
            CompoundTag shipTag = shipList.getCompound(i);
            Map<String, Object> shipData = new LinkedHashMap<>();
            shipData.put("slug", shipTag.getString("Slug"));
            // Missing fields in older saves retain ordinary-ship rendering.
            shipData.put("spawnerShip", shipTag.getBoolean("SpawnerShip"));
            shipData.put("shipName", shipTag.getString("ShipName"));
            shipData.put("shipModel", shipTag.getString("ShipModel"));
            shipData.put("contactType", shipTag.getString("ContactType"));
            shipData.put("x", shipTag.getDouble("X"));
            shipData.put("y", shipTag.getDouble("Y"));
            shipData.put("z", shipTag.getDouble("Z"));
            shipData.put("speed", shipTag.getDouble("Speed"));
            shipData.put("targetIndex", shipTag.getInt("TargetIndex"));
            shipsData.put(shipTag.getString("Key"), shipData);
        }
        return shipsData;
    }

    private static String stringValue(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static double toDouble(Object value) {
        return value instanceof Number number ? number.doubleValue() : 0.0D;
    }

    private static int toInt(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return super.getUpdateTag(registries);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider registries) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            handleUpdateTag(tag, registries);
        }
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        withNbtRegistries(registries, () -> read(tag, registries, true));
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllerRegistrar) {
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
