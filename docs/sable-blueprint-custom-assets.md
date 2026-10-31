# Sable 蓝图自定义部件兼容

安装带公开 blueprint mapper API 的 `sable_schematic_api` 后自动启用，无需额外指令。未安装时不加载蓝图 API 类，也不改变普通自定义流程。

新保存的蓝图在全局 `vsie:custom_assets` 附加区携带自定义素材。同一包只存一次；部件定义、类型、数值、骨骼名称、层级、枢轴、缩放、平移和旋转仍由原方块实体 NBT 保存。

- 普通 OBJ 自定义部件携带 OBJ、MTL、材质贴图及显式贴图。
- 原生 GeckoLib 部件携带 geo 模型和贴图；自定义开火动画、Photon FX 文件也随包保存。FX 引用的模组内资源仍需要对应模组提供。
- 局部结构的存档内 OBJ 携带主模型和全部导入骨骼快照，放置后回到目标存档的 `aeroie_world_obj.dat`。

普通自定义素材恢复到 `AeroIE_custom/<类型>/_blueprints/<内容哈希>/`；原生模型使用 `geckolib/_blueprints/<内容哈希>/`，保持原生模型识别规则。FX 放在 `AeroIE/fx/_blueprints/<内容哈希>/`。这些是独立快照，不覆盖、删除或注册玩家原先的素材/定义。同名部件不同内容不会互相替换。包还保存到目标存档的 `data/aeroie_blueprint_custom.dat`，加载部件时可重建丢失的素材缓存；远程客户端自动下载需要的包。

每次放置局部结构都分配新的模型和骨骼 ID。破坏其中一个锚点只删除该副本的存档内 OBJ，不影响其他蓝图副本，也不删除 AeroIE_custom 原素材。局部结构仍无还原功能、碰撞或设备交互。

资源路径、哈希、大小和 OBJ 内容均进行校验。普通包最多 256 个文件、单文件 8 MiB、总解压数据 32 MiB、压缩包 16 MiB；临时 OBJ 保持原有 2 MiB/32 骨骼限制。生存蓝图放置的 NBT 策略标签保留这五类部件的完整定义及参数；材料需求和放置权限仍由蓝图模组控制。

旧蓝图只存路径或 UUID，无法凭空补回未打包的文件。请安装兼容后的 AeroIE，在原存档重新导出一次蓝图，再复制到其他存档使用。

实现按提供的 sable-schematic-api-master 中 `SableBlueprintMapperRegistry`、`SableBlueprintBlockMapper`、保存/放置会话和 NBT 策略接口接入。验证包含 NBT 适配器编译、纯文件跨存档往返和临时 OBJ 所用 ID 分配器的隔离测试；未启动 Minecraft。
