package com.kodu16.vsie.content.controlseat;

import com.kodu16.vsie.content.controlseat.server.ControlSeatServerData;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

@SuppressWarnings({"deprecation", "unchecked"})
public abstract class AbstractControlSeatBlockEntity extends SmartBlockEntity {
    public static final int ENEMY_CANNON_PERIPHERAL_TYPE = 8;
    // Separate enemy propulsion from player thrusters so ordinary seats cannot use it.
    public static final int ENEMY_THRUSTER_PERIPHERAL_TYPE = 9;
    // Wheel links share the portable controller/peripheral binding protocol.
    public static final int WHEEL_SUSPENSION_PERIPHERAL_TYPE = 10;

    // Common State
    protected ControlSeatServerData controlseatData;

    //Links(nbt:true)
    private static final int LINKED_PERIPHERAL_MISSING_TICKS_BEFORE_REMOVAL = 5;
    private static final String LINKED_PERIPHERAL_POSITION_FORMAT_TAG = "LinkedPeripheralPositionsRelative";
    private static final int SABLE_PLOT_COORDINATE_THRESHOLD = 1_000_000;
    // Shared turret slot used by player seats, enemy cores and the portable Turrets tag.
    public static final int TURRET_PERIPHERAL_TYPE = 3;
    private final List<Vec3> linkedThrusters = new ArrayList<>();
    public final List<Vec3> linkedWeapons = new ArrayList<>();
    public final List<Vec3> linkedShields = new ArrayList<>();
    private final List<Vec3> linkedTurrets = new ArrayList<>();
    private final List<Vec3> linkedBatteries = new ArrayList<>();
    public final List<Vec3> linkedFuelTanks = new ArrayList<>();
    public final List<Vec3> linkedAmmoboxes = new ArrayList<>();
    public final List<Vec3> linkedScreens = new ArrayList<>();
    private final List<Vec3> linkedEnemyCannons = new ArrayList<>();
    private final List<Vec3> linkedEnemyThrusters = new ArrayList<>();
    private final List<Vec3> linkedWheelSuspensions = new ArrayList<>();
    private final Map<String, MissingLinkedPeripheralState> missingLinkedPeripheralStates = new HashMap<>();

    public AbstractControlSeatBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        controlseatData = new ControlSeatServerData();
    }

    public ControlSeatServerData getControlSeatData() {
        return controlseatData;
    }

    // Function: concrete controllers explicitly whitelist their compatible peripheral families.
    public abstract boolean supportsLinkedPeripheralType(int type);

    // Concrete seats choose drive semantics without duplicating packets or peripheral APIs.
    public boolean allowsDirectBodyControl() { return true; }
    public boolean applyGroundDriveInput(boolean forward, boolean reverse, boolean left, boolean right,
                                       int requestedThrottle, long tick) { return false; }
    protected void tickPilotControls(long tick) { controlseatData.tickCoupling(tick); }

    public List<BlockPos> getLinkedWheelSuspensionPositions() {
        List<BlockPos> positions = new ArrayList<>(linkedWheelSuspensions.size());
        for (Vec3 offset : linkedWheelSuspensions)
            positions.add(BlockPos.containing(toAbsoluteLinkedPeripheralPos(offset)));
        return positions;
    }

    @Override
    public void write(CompoundTag nbt, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(nbt, registries, clientPacket);
        nbt.putString("enemy", controlseatData.enemy);
        nbt.putString("ally", controlseatData.ally);

        writeSupportedVec3List(nbt, "Thrusters", linkedThrusters, 0);
        writeSupportedVec3List(nbt, "Weapons", linkedWeapons, 1);
        writeSupportedVec3List(nbt, "Shields", linkedShields, 2);
        writeSupportedVec3List(nbt, "Turrets", linkedTurrets, TURRET_PERIPHERAL_TYPE);
        writeSupportedVec3List(nbt, "Batteries", linkedBatteries, 4);
        writeSupportedVec3List(nbt, "Fueltanks", linkedFuelTanks, 5);
        writeSupportedVec3List(nbt, "Ammoboxes", linkedAmmoboxes, 6);
        writeSupportedVec3List(nbt, "Screens", linkedScreens, 7);
        writeSupportedVec3List(nbt, "EnemyCannons", linkedEnemyCannons, ENEMY_CANNON_PERIPHERAL_TYPE);
        writeSupportedVec3List(nbt, "EnemyThrusters", linkedEnemyThrusters, ENEMY_THRUSTER_PERIPHERAL_TYPE);
        writeSupportedVec3List(nbt, "WheelSuspensions", linkedWheelSuspensions, WHEEL_SUSPENSION_PERIPHERAL_TYPE);
        // Function: distinguish portable seat-relative offsets from legacy absolute Sable plot coordinates.
        nbt.putBoolean(LINKED_PERIPHERAL_POSITION_FORMAT_TAG, true);
    }

    @Override
    public void read(CompoundTag nbt, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(nbt, registries, clientPacket);
        if (this.controlseatData == null) {
            this.controlseatData = new ControlSeatServerData();
        }
        if (nbt.contains("enemy")) {
            this.controlseatData.enemy = nbt.getString("enemy");
        }
        if (nbt.contains("ally")) {
            this.controlseatData.ally = nbt.getString("ally");
        }

        if (!containsLinkedPeripheralPayload(nbt)) {
            // Function: partial update tags must not erase persistent links they do not carry.
            return;
        }

        linkedThrusters.clear();
        linkedWeapons.clear();
        linkedShields.clear();
        linkedTurrets.clear();
        linkedBatteries.clear();
        linkedFuelTanks.clear();
        linkedAmmoboxes.clear();
        linkedScreens.clear();
        linkedEnemyCannons.clear();
        linkedEnemyThrusters.clear();
        linkedWheelSuspensions.clear();
        missingLinkedPeripheralStates.clear();
        boolean relativeFormat = nbt.getBoolean(LINKED_PERIPHERAL_POSITION_FORMAT_TAG);
        readSupportedVec3List(nbt, "Thrusters", linkedThrusters, 0, relativeFormat);
        readSupportedVec3List(nbt, "Weapons", linkedWeapons, 1, relativeFormat);
        readSupportedVec3List(nbt, "Shields", linkedShields, 2, relativeFormat);
        readSupportedVec3List(nbt, "Turrets", linkedTurrets, TURRET_PERIPHERAL_TYPE, relativeFormat);
        readSupportedVec3List(nbt, "Batteries", linkedBatteries, 4, relativeFormat);
        readSupportedVec3List(nbt, "Fueltanks", linkedFuelTanks, 5, relativeFormat);
        readSupportedVec3List(nbt, "Ammoboxes", linkedAmmoboxes, 6, relativeFormat);
        readSupportedVec3List(nbt, "Screens", linkedScreens, 7, relativeFormat);
        readSupportedVec3List(nbt, "EnemyCannons", linkedEnemyCannons, ENEMY_CANNON_PERIPHERAL_TYPE, relativeFormat);
        readSupportedVec3List(nbt, "EnemyThrusters", linkedEnemyThrusters, ENEMY_THRUSTER_PERIPHERAL_TYPE, relativeFormat);
        readSupportedVec3List(nbt, "WheelSuspensions", linkedWheelSuspensions, WHEEL_SUSPENSION_PERIPHERAL_TYPE, relativeFormat);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        // Function: linker overlays need the control seat's linked peripheral lists on the client.
        write(tag, registries, true);
        return tag;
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
        read(tag, registries, true);
    }

    public void setEnemy(String str) {
        controlseatData.enemy = str;
    }

    public void setAlly(String str) {
        controlseatData.ally = str;
    }

    public void addLinkedPeripheral(Vec3 pos, int type) {
        List<Vec3> linkedPeripherals = getLinkedPeripheralOffsets(type);
        if (linkedPeripherals == null) {
            return;
        }

        Vec3 relativeOffset = toRelativeLinkedPeripheralOffset(pos);
        Vec3 storedOffset = findStoredLinkedOffset(linkedPeripherals, relativeOffset);
        if (storedOffset == null) {
            linkedPeripherals.add(relativeOffset);
            setChanged();
        } else {
            clearMissingLinkedPeripheralState(storedOffset, type);
        }
        // Function: push updated relative linker data to clients after peripheral link changes.
        sendData();
    }

    public void removeLinkedPeripheral(Vec3 pos, int type) {
        Vec3 storedOffset = findStoredLinkedOffset(pos, type);
        if (storedOffset == null || !shouldRemoveMissingLinkedPeripheral(storedOffset, type)) {
            return;
        }

        List<Vec3> linkedPeripherals = getLinkedPeripheralOffsets(type);
        if (linkedPeripherals == null || !linkedPeripherals.remove(storedOffset)) {
            return;
        }

        clearMissingLinkedPeripheralState(storedOffset, type);
        setChanged();
        // Function: keep client-side linker overlays consistent after a missing peripheral expires.
        sendData();
    }

    public boolean removeLinkedPeripheralImmediately(Vec3 pos, int type) {
        Vec3 storedOffset = findStoredLinkedOffset(pos, type);
        if (storedOffset == null) {
            return false;
        }

        List<Vec3> linkedPeripherals = getLinkedPeripheralOffsets(type);
        if (linkedPeripherals == null || !linkedPeripherals.remove(storedOffset)) {
            return false;
        }

        clearMissingLinkedPeripheralState(storedOffset, type);
        setChanged();
        // Function: explicit linker unlink should propagate to client-side overlays immediately instead of waiting for missing-tick cleanup.
        sendData();
        return true;
    }

    public boolean hasLinkedPeripheral(Vec3 pos, int type) {
        // Function: linker toggle logic needs to distinguish active links from stale peripheral-side saved positions.
        return findStoredLinkedOffset(pos, type) != null;
    }

    public void confirmLinkedPeripheralPresent(Vec3 pos, int type) {
        Vec3 storedOffset = findStoredLinkedOffset(pos, type);
        if (storedOffset != null) {
            clearMissingLinkedPeripheralState(storedOffset, type);
        }
    }

    // Resolve links only for actual consumers; diagnostic-only world scans are deliberately absent.
    public void forEachLinkedPeripheral(Consumer<Vec3> action, int type) {
        List<Vec3> linkedPeripherals = getLinkedPeripheralOffsets(type);
        if (linkedPeripherals == null) {
            return;
        }

        for (Vec3 relativeOffset : new ArrayList<>(linkedPeripherals)) {
            action.accept(toAbsoluteLinkedPeripheralPos(relativeOffset));
        }
    }



    public List<BlockPos> getLinkedTurretPositionsInOrder() {
        List<BlockPos> turretPositions = new ArrayList<>(linkedTurrets.size());
        for (Vec3 relativeOffset : linkedTurrets) {
            turretPositions.add(BlockPos.containing(toAbsoluteLinkedPeripheralPos(relativeOffset)));
        }
        // Function: HUD weapon markers use the saved linker order as the stable external peripheral index.
        return turretPositions;
    }

    public List<BlockPos> getLinkedWeaponPositionsInOrder() {
        List<BlockPos> weaponPositions = new ArrayList<>(linkedWeapons.size());
        for (Vec3 relativeOffset : linkedWeapons) {
            weaponPositions.add(BlockPos.containing(toAbsoluteLinkedPeripheralPos(relativeOffset)));
        }
        // Function: ammo boxes refill linked weapons in the same order saved by the linker.
        return weaponPositions;
    }

    public List<BlockPos> getLinkedEnemyCannonPositionsInOrder() {
        List<BlockPos> cannonPositions = new ArrayList<>(linkedEnemyCannons.size());
        for (Vec3 relativeOffset : linkedEnemyCannons) {
            cannonPositions.add(BlockPos.containing(toAbsoluteLinkedPeripheralPos(relativeOffset)));
        }
        return cannonPositions;
    }

    public List<BlockPos> getLinkedEnemyThrusterPositionsInOrder() {
        // Preserve owner-relative links through schematic copies and sublevel plot relocation.
        List<BlockPos> positions = new ArrayList<>(linkedEnemyThrusters.size());
        for (Vec3 offset : linkedEnemyThrusters) positions.add(BlockPos.containing(toAbsoluteLinkedPeripheralPos(offset)));
        return positions;
    }

    private List<Vec3> getLinkedPeripheralOffsets(int type) {
        if (!supportsLinkedPeripheralType(type)) {
            return null;
        }
        return switch (type) {
            case 0 -> linkedThrusters;
            case 1 -> linkedWeapons;
            case 2 -> linkedShields;
            case 3 -> linkedTurrets;
            case 4 -> linkedBatteries;
            case 5 -> linkedFuelTanks;
            case 6 -> linkedAmmoboxes;
            case 7 -> linkedScreens;
            case ENEMY_CANNON_PERIPHERAL_TYPE -> linkedEnemyCannons;
            case ENEMY_THRUSTER_PERIPHERAL_TYPE -> linkedEnemyThrusters;
            case WHEEL_SUSPENSION_PERIPHERAL_TYPE -> linkedWheelSuspensions;
            default -> null;
        };
    }

    private Vec3 toRelativeLinkedPeripheralOffset(Vec3 absolutePos) {
        BlockPos peripheralPos = BlockPos.containing(absolutePos);
        BlockPos seatPos = getBlockPos();
        // Function: persist links as seat-relative block offsets so sublevel pose rebuilds cannot invalidate them.
        return new Vec3(
                peripheralPos.getX() - seatPos.getX(),
                peripheralPos.getY() - seatPos.getY(),
                peripheralPos.getZ() - seatPos.getZ()
        );
    }

    private Vec3 toAbsoluteLinkedPeripheralPos(Vec3 relativeOffset) {
        BlockPos offset = BlockPos.containing(relativeOffset);
        BlockPos absolutePos = getBlockPos().offset(offset.getX(), offset.getY(), offset.getZ());
        return Vec3.atLowerCornerOf(absolutePos);
    }

    private Vec3 findStoredLinkedOffset(Vec3 pos, int type) {
        List<Vec3> linkedPeripherals = getLinkedPeripheralOffsets(type);
        if (linkedPeripherals == null) {
            return null;
        }

        Vec3 relativeOffset = toRelativeLinkedPeripheralOffset(pos);
        Vec3 storedOffset = findStoredLinkedOffset(linkedPeripherals, relativeOffset);
        return storedOffset != null ? storedOffset : findStoredLinkedOffset(linkedPeripherals, pos);
    }

    private Vec3 findStoredLinkedOffset(List<Vec3> linkedPeripherals, Vec3 relativeOffset) {
        BlockPos targetOffset = BlockPos.containing(relativeOffset);
        for (Vec3 linkedOffset : linkedPeripherals) {
            if (BlockPos.containing(linkedOffset).equals(targetOffset)) {
                return linkedOffset;
            }
        }
        return null;
    }

    private boolean shouldRemoveMissingLinkedPeripheral(Vec3 relativeOffset, int type) {
        String key = getMissingLinkedPeripheralKey(relativeOffset, type);
        long currentTick = level == null ? Long.MIN_VALUE : level.getGameTime();
        MissingLinkedPeripheralState state = missingLinkedPeripheralStates.computeIfAbsent(
                key,
                ignored -> new MissingLinkedPeripheralState()
        );

        if (state.lastMissingTick == currentTick) {
            return state.missingTicks >= LINKED_PERIPHERAL_MISSING_TICKS_BEFORE_REMOVAL;
        }

        state.missingTicks = state.lastMissingTick == currentTick - 1 ? state.missingTicks + 1 : 1;
        state.lastMissingTick = currentTick;
        return state.missingTicks >= LINKED_PERIPHERAL_MISSING_TICKS_BEFORE_REMOVAL;
    }

    private MissingLinkedPeripheralState clearMissingLinkedPeripheralState(Vec3 relativeOffset, int type) {
        return missingLinkedPeripheralStates.remove(getMissingLinkedPeripheralKey(relativeOffset, type));
    }


    private String getMissingLinkedPeripheralKey(Vec3 relativeOffset, int type) {
        BlockPos offset = BlockPos.containing(relativeOffset);
        return type + ":" + offset.getX() + "," + offset.getY() + "," + offset.getZ();
    }

    private void writeVec3List(CompoundTag nbt, String key, List<Vec3> positions) {
        ListTag list = new ListTag();
        for (Vec3 vec : positions) {
            CompoundTag vecTag = new CompoundTag();
            vecTag.putDouble("x", vec.x);
            vecTag.putDouble("y", vec.y);
            vecTag.putDouble("z", vec.z);
            list.add(vecTag);
        }
        nbt.put(key, list);
    }

    private void writeSupportedVec3List(CompoundTag nbt, String key, List<Vec3> positions, int type) {
        if (supportsLinkedPeripheralType(type)) {
            writeVec3List(nbt, key, positions);
        }
    }

    private void readSupportedVec3List(
            CompoundTag nbt,
            String key,
            List<Vec3> targetList,
            int type,
            boolean relativeFormat
    ) {
        if (supportsLinkedPeripheralType(type)) {
            readVec3List(nbt, key, targetList, relativeFormat);
        }
    }

    private void readVec3List(CompoundTag nbt, String key, List<Vec3> targetList, boolean relativeFormat) {
        if (!nbt.contains(key, Tag.TAG_LIST)) return;

        ListTag list = nbt.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag vecTag = list.getCompound(i);
            double x = vecTag.getDouble("x");
            double y = vecTag.getDouble("y");
            double z = vecTag.getDouble("z");
            targetList.add(normalizeLoadedLinkedOffset(new Vec3(x, y, z), relativeFormat));
        }
    }

    private Vec3 normalizeLoadedLinkedOffset(Vec3 storedPosition, boolean relativeFormat) {
        if (relativeFormat || !looksLikeLegacySablePlotPosition(storedPosition)) {
            return storedPosition;
        }

        BlockPos absolute = BlockPos.containing(storedPosition);
        BlockPos seat = getBlockPos();
        // Function: migrate legacy absolute plot positions once, then persist them with the format marker.
        Vec3 migratedOffset = new Vec3(
                absolute.getX() - seat.getX(),
                absolute.getY() - seat.getY(),
                absolute.getZ() - seat.getZ()
        );
        return migratedOffset;
    }

    private static boolean looksLikeLegacySablePlotPosition(Vec3 storedPosition) {
        return Math.abs(storedPosition.x) >= SABLE_PLOT_COORDINATE_THRESHOLD
                || Math.abs(storedPosition.z) >= SABLE_PLOT_COORDINATE_THRESHOLD;
    }

    private boolean containsLinkedPeripheralPayload(CompoundTag nbt) {
        return nbt.contains(LINKED_PERIPHERAL_POSITION_FORMAT_TAG)
                || nbt.contains("Thrusters", Tag.TAG_LIST)
                || nbt.contains("Weapons", Tag.TAG_LIST)
                || nbt.contains("Shields", Tag.TAG_LIST)
                || nbt.contains("Turrets", Tag.TAG_LIST)
                || nbt.contains("Batteries", Tag.TAG_LIST)
                || nbt.contains("Fueltanks", Tag.TAG_LIST)
                || nbt.contains("Ammoboxes", Tag.TAG_LIST)
                || nbt.contains("Screens", Tag.TAG_LIST)
                || nbt.contains("EnemyCannons", Tag.TAG_LIST)
                || nbt.contains("EnemyThrusters", Tag.TAG_LIST)
                || nbt.contains("WheelSuspensions", Tag.TAG_LIST);
    }





    private static class MissingLinkedPeripheralState {
        private int missingTicks;
        private long lastMissingTick = Long.MIN_VALUE;
    }
}
