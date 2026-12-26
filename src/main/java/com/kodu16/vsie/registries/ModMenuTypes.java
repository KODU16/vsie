// ModMenuTypes.java
package com.kodu16.vsie.registries;

import com.kodu16.vsie.content.turret.heavyturret.AbstractHeavyTurretBlockEntity;
import com.kodu16.vsie.content.turret.heavyturret.HeavyTurretContainerMenu;
import com.kodu16.vsie.content.item.IFF.IFFContainerMenu;
import com.kodu16.vsie.content.item.shieldtool.ShieldToolContainerMenu;
import com.kodu16.vsie.content.controlseat.block.ControlSeatBlockEntity;
import com.kodu16.vsie.content.controlseat.gui.ControlSeatWarpContainerMenu;
import com.kodu16.vsie.content.misc.electromagnet_rail.structure.core.ElectroMagnetRailCoreBlockEntity;
import com.kodu16.vsie.content.misc.electromagnet_rail.structure.core.ElectroMagnetRailCoreContainerMenu;
import com.kodu16.vsie.content.misc.enemy_core.EnemyCoreBlockEntity;
import com.kodu16.vsie.content.misc.enemy_core.EnemyAiData;
import com.kodu16.vsie.content.misc.enemy_core.EnemyCoreContainerMenu;
import com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonBlockEntity;
import com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonContainerMenu;
import com.kodu16.vsie.content.misc.enemy_autocannon.EnemyAutocannonBlockEntity;
import com.kodu16.vsie.content.misc.enemy_autocannon.EnemyAutocannonContainerMenu;
import com.kodu16.vsie.content.screen.AbstractScreenBlockEntity;
import com.kodu16.vsie.content.screen.server.ScreenContainerMenu;
import com.kodu16.vsie.content.storage.ammobox.AmmoBoxBlockEntity;
import com.kodu16.vsie.content.storage.ammobox.AmmoBoxContainerMenu;
import com.kodu16.vsie.content.thruster.AbstractThrusterBlockEntity;
import com.kodu16.vsie.content.thruster.ThrusterContainerMenu;
import com.kodu16.vsie.content.turret.AbstractTurretBlockEntity;
import com.kodu16.vsie.content.turret.TurretContainerMenu;
import com.kodu16.vsie.content.weapon.AbstractWeaponBlockEntity;
import com.kodu16.vsie.content.weapon.server.WeaponContainerMenu;
import com.kodu16.vsie.vsie;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModMenuTypes {
    // 功能：在 NeoForge 1.21.1 中使用 Registries.MENU + DeferredHolder 注册菜单类型。
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, vsie.ID);

    // Catalog entries arrive as individual server packets after the position-only menu opens.
    public static final DeferredHolder<MenuType<?>, MenuType<com.kodu16.vsie.content.aeroie_custom.crafting.CustomCraftingMenu>> CUSTOM_CRAFTING_MENU =
            MENUS.register("custom_crafting_menu", () -> IMenuTypeExtension.create((id, inventory, data) ->
                    new com.kodu16.vsie.content.aeroie_custom.crafting.CustomCraftingMenu(id, inventory, data.readBlockPos(), java.util.List.of())));

    // 功能：使用 IMenuTypeExtension#create 注册带额外同步数据（BlockPos）的菜单工厂。
    public static final DeferredHolder<MenuType<?>, MenuType<TurretContainerMenu>> TURRET_MENU = MENUS.register("turret_menu",
            () -> IMenuTypeExtension.create((windowId, inv, data) -> {
                // data 里读出客户端传来的 BlockPos
                BlockPos pos = data.readBlockPos();
                AbstractTurretBlockEntity turret = (AbstractTurretBlockEntity) inv.player.level().getBlockEntity(pos);
                return new TurretContainerMenu(windowId, inv, turret);
            }));
    public static final DeferredHolder<MenuType<?>, MenuType<WeaponContainerMenu>> WEAPON_MENU = MENUS.register("weapon_menu",
            () -> IMenuTypeExtension.create((windowId, inv, data) -> {
                // data 里读出客户端传来的 BlockPos
                BlockPos pos = data.readBlockPos();
                AbstractWeaponBlockEntity weapon = (AbstractWeaponBlockEntity) inv.player.level().getBlockEntity(pos);
                return new WeaponContainerMenu(windowId, inv, weapon);
            }));
    public static final DeferredHolder<MenuType<?>, MenuType<ThrusterContainerMenu>> THRUSTER_MENU = MENUS.register("thruster_menu",
            () -> IMenuTypeExtension.create((windowId, inv, data) -> {
                // Function: read the clicked thruster position for the authority-limit GUI.
                BlockPos pos = data.readBlockPos();
                AbstractThrusterBlockEntity thruster = (AbstractThrusterBlockEntity) inv.player.level().getBlockEntity(pos);
                return new ThrusterContainerMenu(windowId, inv, thruster);
            }));
    public static final DeferredHolder<MenuType<?>, MenuType<ScreenContainerMenu>> SCREEN_MENU = MENUS.register("screen_menu",
            () -> IMenuTypeExtension.create((windowId, inv, data) -> {
                // data 里读出客户端传来的 BlockPos
                BlockPos pos = data.readBlockPos();
                AbstractScreenBlockEntity screen = (AbstractScreenBlockEntity) inv.player.level().getBlockEntity(pos);
                return new ScreenContainerMenu(windowId, inv, screen);
            }));
    public static final DeferredHolder<MenuType<?>, MenuType<AmmoBoxContainerMenu>> AMMO_BOX_MENU = MENUS.register("ammo_box_menu",
            () -> IMenuTypeExtension.create((windowId, inv, data) -> {
                // data 里读出客户端传来的 BlockPos
                BlockPos pos = data.readBlockPos();
                AmmoBoxBlockEntity screen = (AmmoBoxBlockEntity) inv.player.level().getBlockEntity(pos);
                return new AmmoBoxContainerMenu(windowId, inv, screen);
            }));
    public static final DeferredHolder<MenuType<?>, MenuType<ControlSeatWarpContainerMenu>> CONTROL_SEAT_WARP_MENU = MENUS.register("control_seat_warp_menu",
            () -> IMenuTypeExtension.create((windowId, inv, data) -> {
                // 功能：读取控制椅坐标，为 Shift+右键打开的 warp data chip GUI 构建菜单。
                BlockPos pos = data.readBlockPos();
                ControlSeatBlockEntity controlSeat = (ControlSeatBlockEntity) inv.player.level().getBlockEntity(pos);
                return new ControlSeatWarpContainerMenu(windowId, inv, controlSeat);
            }));
    public static final DeferredHolder<MenuType<?>, MenuType<HeavyTurretContainerMenu>> HEAVY_TURRET_MENU = MENUS.register("heavy_turret_menu",
            () -> IMenuTypeExtension.create((windowId, inv, data) -> {
                // data 里读出客户端传来的 BlockPos
                BlockPos pos = data.readBlockPos();
                AbstractHeavyTurretBlockEntity turret = (AbstractHeavyTurretBlockEntity) inv.player.level().getBlockEntity(pos);
                return new HeavyTurretContainerMenu(windowId, inv, turret);
            }));

    public static final DeferredHolder<MenuType<?>, MenuType<IFFContainerMenu>> IFF_MENU = MENUS.register("iff_menu",
            () -> IMenuTypeExtension.create((id, inv, data) ->
                    new IFFContainerMenu(id, inv, inv.player.getMainHandItem())));
    public static final DeferredHolder<MenuType<?>, MenuType<ShieldToolContainerMenu>> SHIELD_TOOL_MENU = MENUS.register("shield_tool_menu",
            () -> IMenuTypeExtension.create((id, inv, data) ->
                    new ShieldToolContainerMenu(id, inv, inv.player.getMainHandItem())));

    public static final DeferredHolder<MenuType<?>, MenuType<ElectroMagnetRailCoreContainerMenu>> ELECTRO_MAGNET_RAIL_CORE_MENU = MENUS.register("electro_magnet_rail_core_menu",
            () -> IMenuTypeExtension.create((windowId, inv, data) -> {
                // 读取方块坐标并构建电磁轨核心容器。
                BlockPos pos = data.readBlockPos();
                ElectroMagnetRailCoreBlockEntity core = (ElectroMagnetRailCoreBlockEntity) inv.player.level().getBlockEntity(pos);
                return new ElectroMagnetRailCoreContainerMenu(windowId, inv, core);
            }));

    // Send an authoritative settings snapshot, independent of block-entity delivery ordering.
    public static final DeferredHolder<MenuType<?>, MenuType<com.kodu16.vsie.content.controlseat.automatic.AutomaticControlSeatMenu>> AUTOMATIC_CONTROL_SEAT_MENU =
            MENUS.register("automatic_control_seat", () -> IMenuTypeExtension.create((id, inv, data) ->
                    new com.kodu16.vsie.content.controlseat.automatic.AutomaticControlSeatMenu(id, inv, data.readBlockPos(), data.readNbt())));

    public static final DeferredHolder<MenuType<?>, MenuType<EnemyCoreContainerMenu>> ENEMY_CORE_MENU = MENUS.register("enemy_core_menu",
            () -> IMenuTypeExtension.create((windowId, inventory, data) -> {
                BlockPos pos = data.readBlockPos();
                String enemy = data.readUtf(EnemyCoreBlockEntity.MAX_PATTERN_LENGTH);
                String ally = data.readUtf(EnemyCoreBlockEntity.MAX_PATTERN_LENGTH);
                double radius = data.readDouble();
                double speed = data.readDouble();
                // Match the core's opening payload: normal speed, pursuit maximum, then acceleration.
                double maxSpeed = data.readDouble();
                double acceleration = data.readDouble();
                int maxThrusters = data.readVarInt();
                int boundThrusters = data.readVarInt();
                boolean largeShipMode = data.readBoolean();
                var ai = EnemyAiData.read(data.readNbt());
                double energy = data.readDouble();
                // Real slot contents arrive through vanilla menu synchronization.
                double[] chances = new double[8];
                for (int i = 0; i < chances.length; i++) chances[i] = data.readDouble();
                // Function: carry all editable settings in the opening payload for an exact client snapshot.
                return new EnemyCoreContainerMenu(windowId, inventory, pos, enemy, ally, radius, speed, maxSpeed, acceleration, maxThrusters, boundThrusters, largeShipMode, ai, energy, new net.neoforged.neoforge.items.ItemStackHandler(8), chances);
            }));

    // Trail length is an opening snapshot, independent of client block-entity arrival order.
    public static final DeferredHolder<MenuType<?>, MenuType<com.kodu16.vsie.content.misc.enemy_thruster.EnemyThrusterContainerMenu>> ENEMY_THRUSTER_MENU = MENUS.register("enemy_thruster_menu",
            () -> IMenuTypeExtension.create((id, inventory, data) ->
                    new com.kodu16.vsie.content.misc.enemy_thruster.EnemyThrusterContainerMenu(id, inventory,
                            data.readBlockPos(), data.readDouble(), data.readDouble())));

    public static final DeferredHolder<MenuType<?>, MenuType<EnemyCannonContainerMenu>> ENEMY_CANNON_MENU = MENUS.register("enemy_cannon_menu",
            () -> IMenuTypeExtension.create((windowId, inventory, data) -> {
                BlockPos pos = data.readBlockPos();
                int chargeCount = data.readVarInt();
                int cooldownTicks = data.readVarInt();
                EnemyCannonBlockEntity cannon = (EnemyCannonBlockEntity) inventory.player.level().getBlockEntity(pos);
                // Function: slot contents use menu synchronization; only numeric fields need the opening payload.
                return new EnemyCannonContainerMenu(windowId, inventory, cannon, chargeCount, cooldownTicks, data.readDouble(), data.readVarInt());
            }));

    public static final DeferredHolder<MenuType<?>, MenuType<EnemyAutocannonContainerMenu>> ENEMY_AUTOCANNON_MENU = MENUS.register("enemy_autocannon_menu",
            () -> IMenuTypeExtension.create((windowId, inventory, data) -> {
                BlockPos pos = data.readBlockPos();
                double spreadAngle = data.readDouble();
                int shotInterval = data.readVarInt();
                int burstShots = data.readVarInt();
                EnemyAutocannonBlockEntity autocannon =
                        (EnemyAutocannonBlockEntity) inventory.player.level().getBlockEntity(pos);
                return new EnemyAutocannonContainerMenu(
                        windowId, inventory, autocannon, spreadAngle, shotInterval, burstShots, data.readDouble(), data.readVarInt()
                );
            }));
}
