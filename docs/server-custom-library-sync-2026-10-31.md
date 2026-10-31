# 服务端自定义资源同步

服务端启动和玩家连接时会扫描 AeroIE_custom，并载入游戏目录 AeroIE 下由资源打包窗口导出的有效 ZIP。归档内的部件定义、OBJ/MTL/PNG、原生 GeckoLib 模型、动画以及 Photon 资源随服务器快照自动分发。客户端无需事先复制服务器上的部件压缩包。

第 13 章为“导出”，第 12 章为“保存、加载与放置”；中英文章节路径和编号保持一致。

## 传输和缓存

- 服务端在独立 IO 线程构建一次按路径排序的压缩快照，用 SHA-256 标识内容；多个玩家共享同一磁盘归档。
- 客户端收到快照标识后，优先校验并重用磁盘缓存。未命中时请求当前服务端已提供的快照，不接受任意文件路径。
- 发送端按玩家轮转，每 tick 全局最多 8 片，每位玩家最多 4 片，每片最多 24000 字节。文件按范围读取，不按玩家复制整包进内存。
- 接收端检查来源连接、顺序、总长度和 SHA-256。路径、文件数量及解压大小通过校验后才启用资源根目录，并重载附带的 Photon 资源包。
- 完成后重新取景 OBJ/GeckoLib 预览。切换或离开连接会撤销当前资源根，恢复本地资源；已校验的磁盘缓存可保留复用。
- 自定义模型及 FX 的服务端缓存不会覆盖玩家的本地 AeroIE_custom 和 AeroIE/fx；逻辑客户端与集成服务器的资源根分别解析。

传输上限为压缩后 256 MiB、解压后 512 MiB、单文件 32 MiB、8192 个文件；这些约束在生成和接收端均检查。源端仍受各模型/纹理读取器原有的限制。

缓存保存在游戏目录 AeroIE_server_cache，分为 server 和 client。该目录已加入 Git 忽略规则。

管理员可执行 /aeroie sync_custom_library 重新扫描并向在线玩家提供新快照。普通新连接也会重新扫描。网络协议版本更新为 16，客户端和服务端应使用匹配版本。

## 参考

- [TACZ GunPackSync](https://github.com/MCModderAnchor/TACZ/blob/1.20.1/src/main/java/com/tacz/guns/resource/network/GunPackSync.java)：压缩分片和接收端顺序校验。
- [TACZ ServerMessageSyncGunPack](https://github.com/MCModderAnchor/TACZ/blob/1.20.1/src/main/java/com/tacz/guns/network/message/ServerMessageSyncGunPack.java)：来源连接校验和完整快照收到后统一刷新。其示例同步的是配置数据；本实现额外传递模型与媒体文件。
- [YSM 资产传输](https://github.com/YesSteveModel/YesSteveModel/blob/dev/1.20/docs/architecture/network/implementation/asset-transfer.md)：磁盘范围读取、传输所有权和全局预算。
- [YSM 网络边界](https://github.com/YesSteveModel/YesSteveModel/blob/dev/1.20/docs/architecture/network/overview.md)：精确连接和旧连接迟到结果的隔离。

以上采用设计思路，未引入 TACZ/YSM 模组依赖或复制其模型资产。验证范围为 Java 编译、资源结构和静态检查，未启动 Minecraft，也未执行游戏内联机测试。
