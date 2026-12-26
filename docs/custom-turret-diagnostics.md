# Custom 炮塔排障日志

服务端配置 serverconfig/aeroie-custom-server.toml：

~~~toml
customTurretDiagnostics = true
customTurretDiagnosticIntervalTicks = 1
~~~

默认关闭，排障时手动开启。包含普通、重型和 CIWS 模式，以及 OBJ/GeckoLib 模型。关闭输出时将 customTurretDiagnostics 设为 false。日志只观察已有状态和射线结果，不额外执行排障射线。

日志写入游戏目录 AeroIE/logs/custom_turrets/本次运行目录/。每座炮塔按维度、当前存储坐标和 server/client 分文件，例如 server_minecraft_overworld_20481044_131_20483080.jsonl。文件达到约 8 MiB 时轮转，另保留 .1、.2 两份。服务器和客户端分别生成各自文件；联机排障需双方文件，单人游戏会在同一目录内生成两侧文件。

每行是一个 JSON 对象，带 UTC 时间、纳秒时钟、游戏 tick、维度、侧别、位置和运行实例 ID。DEFINITION 记录骨骼及枢轴配置；SERVER_TICK 记录每次服务端状态；CLIENT_RENDER 记录客户端目标角和渲染角；NBT_READ 记录读取前后的实际角度、服务端实例 ID 和原始下发 tick。实体重建会生成新的实例 ID，因此可区分重新加载与同一实体上的角度变化。

帧内 events 记录：

- target_search：搜索范围与筛选后数量。
- target_decision：目标 UUID、实体类型/分类、拒绝原因，包括距离、角度窗口、类别过滤、遮挡或没有命中目标船体。
- visibility_ray：已有可见性射线的世界起终点、命中类型/位置及是否接受。
- angle_solution：目标世界坐标、转换后的方块局部双精度坐标、起始姿态及求解角度。
- return_default：实际调用回默认角的位置、目标状态、默认角及调用前实际角度。
- barrel_alignment、fire_occlusion、fire_gate：实际炮口、炮管方向、夹角误差、遮挡与拒绝发射的首个条件。
- projectile_spawn：发射是否成功、炮口、方向、速度和射弹 FX。
- definition_changed：定义变化与平滑姿态重置。
- render_target：渲染实际选择的角度及是否来自权威同步。
- RENDER_ENTRY、RENDER_OBJ_MOUNT、RENDER_NATIVE_MOUNT：真实渲染矩阵、摄像机世界位置及本次使用的服务端姿态版本，用于区分骨骼角度回拉与 Sable 渲染位姿回拉。

帧还包含自身子维度 UUID、逻辑位姿、缩放、目标与炮口世界位置、实际角/渲染角、转速、角度限制、弹药/供电/冷却状态、齐射索引与延迟。角度字段明确区分 Rad 和 Deg；targetFieldsRaw 保留基类原始字段值，避免把回默认角时的度数误当弧度。

每帧最多保留 64 个去重事件，溢出数量记录在 eventsDropped。后台写队列溢出会标注 queueDropped，不阻塞游戏线程。客户端帧采样使用单调时钟，子维度游戏时间不前进时仍可记录渲染回拉。

复现后保留对应炮塔的 server/client 文件及 .1、.2 文件。日志由实际运行产生，不启动游戏也不会伪造轨迹数据。
