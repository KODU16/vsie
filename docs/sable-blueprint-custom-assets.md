# Sable Photomancy 自定义部件兼容

安装提供公开 blueprint mapper API 的 sable_schematic_api 后自动启用。未安装时不加载其 API 类。

服务端的 serverconfig/aeroie-custom-server.toml 控制 custom 部件：

~~~toml
embedCustomAssetsInBlueprints = true
~~~

默认开启：蓝图携带 custom 部件定义、OBJ/MTL/贴图或 GeckoLib 模型、开火动画及 FX 文件；放置时恢复到隔离的 _blueprints 资源目录，并存入目标存档的数据。目标服务器仍须提供资源引用的基础模组。源文件与原部件包不被覆盖。

关闭：新蓝图只记录部件身份与方块状态。放置时，包含嵌入素材的旧蓝图也必须匹配目标服务器已安装且模型资源可用的部件定义，不会靠蓝图自动安装素材。方块运行参数保留，资源定义改用服务端安装版本。

每个新部件拥有持久的 componentId，格式为命名空间:逻辑标识。保存、复制、移动 ZIP、跨机器转移、重新打包和重新发布都保留它；资源文件路径、包名、导出私有命名空间和内容哈希不作为部件身份。包也可放入 AeroIE 的子目录，server_cache 不作为安装包目录扫描。旧定义自动迁移为不依赖资源目录的标识，并在下次保存/导出时持久化；旧蓝图没有持久标识时仅允许唯一的同类型同 ID 部件匹配，不猜测有歧义的包。

无法匹配或恢复时，移除放置出的无效 custom 方块，并在目标维度聊天栏发送浅蓝色 [AeroIE] Photomancy 提醒。同一次放置中，同类缺失只提醒一次。

存档内局部结构不受此开关影响：继续保存主模型和全部骨骼素材，每次放置分配独立 ID，恢复到目标存档的 aeroie_world_obj.dat，破坏一个副本不会删除其他副本或外部 custom 原素材。

参考 [TaCZ 的逻辑 ID 查询](https://github.com/MCModderAnchor/TACZ/blob/1.20.1/src/main/java/com/tacz/guns/item/ModernKineticGunItem.java)：物品使用稳定 ID 查询已加载索引，而不以安装包磁盘位置决定身份。

仅进行代码编译、资源结构和静态检查，不启动 Minecraft，不新增契约测试。
