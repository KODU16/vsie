# 2026-10-18 发射后服务器负载排查

报告：https://spark.lucko.me/TqF8GEqfWZ

采样约 18.34 秒，344 个游戏 tick，4 毫秒采样间隔；这是服务器线程时间采样，不是弹丸生命周期或分配次数跟踪。

| 路径/快照 | 数据 |
| --- | --- |
| 服务器线程采样时间 | 17208 ms |
| ChunkMap.processUnloads | 15444 ms，约 89.8% |
| 卸载回调 CompletableFuture.Completion.run | 7828 ms，约 45.5% |
| ChunkMap.scheduleUnload | 3544 ms，约 20.6% |
| EnemyAutocannonBlockEntity.serverTick | 20 ms，约 0.12% |
| 报告结束时实体 | 149；含 17 个 he_shell，没有机炮弹 |
| 报告窗口区块数 | 21365 |
| 最近一分钟 MSPT | 中位数 49.62，最大 137.89 |
| 最近一分钟 TPS | 约 20 |

以上调用时间包含下层调用，不能相加。快照没有机炮弹，只说明采样结束时没有这类实体积压，不能证明之前每发子弹的完整清除过程。调用树包含机炮弹 remove，原生寿命清理路径确有执行。

## 原因与修正

Minecraft 1.21.1 的 scheduleUnload 等待 getSaveSyncFuture 完成，然后检查 isReadyForSaving。后者同时要求生成引用计数归零；若 Future 已完成而生成引用计数尚未归零，回调会立即重新 scheduleUnload，并重新加入 unloadQueue。processUnloads 在有时间预算时不断 poll 队列，因此同一个尚未就绪的任务可以在一个 tick 内反复入队和执行。报告中大量 Future 调度、队列出入和时间检查，实际保存仅占极少采样，与该路径吻合。弹丸和快速移动可能增加区块加载/卸载压力，但报告不能单独证明触发来源就是机炮。

新增 ChunkUnloadQueueMixin：复用原本一次 Queue.size 查询，记录本轮开始排空时已有的回调数量；本轮最多处理这些已有回调，期间新加入的回调留在原队列，下一轮再处理。保留原有时间预算、积压处理、保存就绪判断、卸载通知和保存逻辑；不额外扫描区块或实体，不修改 CBC 全局配置或弹丸寿命。

验证限于源码核对、Java 编译与资源检查；未启动游戏，未新增或运行回归/契约测试。性能收益仍需用户在相同场景重新采样确认。
