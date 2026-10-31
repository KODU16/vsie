# 测试清理与日志检查修正

本次按测试文件计数：清理前 67 个，删除最老的 22 个（向下取整的三分之一），保留 45 个。

有 Git 记录的文件按首次添加提交的作者时间排序；无 Git 记录的文件按本机文件创建时间排序。同一时间按文件路径排序。10 个文件使用 Git 时间，其余使用创建时间，因此该排序不等于每个测试方法的实际编写时间。

清理前失败报告为 345 项测试、1 项失败。QuietDiagnosticsContractTest 对常规日志的全局禁令与敌对 AI 诊断要求冲突。该测试不属于此次删除范围，改为只允许 EnemyCoreBlockEntity 与 EnemyProjectileLaunchGuard 中以 [VSIE EnemyAI] 开头的 INFO 日志，并将检查扩展到 AI_LOGGER 等 LOGGER 后缀变量；其他 INFO、DEBUG、TRACE 日志继续禁止。

删除前完整源文件和排序清单备份在 C:/codex-tmp/vsie-test-prune-1792160400910，manifest.json 保存时间依据，original-failure.xml 保存原始失败证据。

删除文件如下：

- src/test/java/com/kodu16/vsie/content/aeroie_custom/CustomDeviceAssetPackageTest.java（git-added，2026-09-03T13:37:16+08:00）
- src/test/java/com/kodu16/vsie/content/aeroie_custom/CustomDeviceContractTest.java（git-added，2026-09-03T13:37:16+08:00）
- src/test/java/com/kodu16/vsie/content/aeroie_custom/export/RegionObjExportContractTest.java（git-added，2026-09-03T13:37:16+08:00）
- src/test/java/com/kodu16/vsie/content/aeroie_custom/WavefrontBoundsContractTest.java（git-added，2026-09-03T13:37:16+08:00）
- src/test/java/com/kodu16/vsie/content/aeroie_custom/WavefrontFaceContractTest.java（git-added，2026-09-03T13:37:16+08:00）
- src/test/java/com/kodu16/vsie/content/aeroie_custom/WavefrontMaterialContractTest.java（git-added，2026-09-03T13:37:16+08:00）
- src/test/java/com/kodu16/vsie/content/controlseat/server/AntiGravityControllerTest.java（git-added，2026-09-03T13:37:16+08:00）
- src/test/java/com/kodu16/vsie/foundation/projectile/InfraKnifeChunkLoadingContractTest.java（git-added，2026-09-03T13:37:16+08:00）
- src/test/java/com/kodu16/vsie/foundation/projectile/PreciseMotionTagContractTest.java（git-added，2026-09-03T13:37:16+08:00）
- src/test/java/com/kodu16/vsie/foundation/projectile/ProjectileCollisionPolicyContractTest.java（git-added，2026-09-03T13:37:16+08:00）
- src/test/java/com/kodu16/vsie/content/thruster/client/trailflame/TrailInterpolationTest.java（filesystem-created，2026-09-30T09:47:45.976Z）
- src/test/java/com/kodu16/vsie/content/shield/ShieldBalanceTest.java（filesystem-created，2026-10-04T07:51:22.047Z）
- src/test/java/com/kodu16/vsie/content/aeroie_custom/CustomGeckoAssetTest.java（filesystem-created，2026-10-04T09:34:21.031Z）
- src/test/java/com/kodu16/vsie/content/aeroie_custom/CustomDevicePointTransformTest.java（filesystem-created，2026-10-06T02:05:09.844Z）
- src/test/java/com/kodu16/vsie/content/worldobj/WorldObjContractTest.java（filesystem-created，2026-10-06T05:36:38.347Z）
- src/test/java/com/kodu16/vsie/integration/blueprint/BlueprintAssetBundleTest.java（filesystem-created，2026-10-06T15:06:06.773Z）
- src/test/java/com/kodu16/vsie/integration/blueprint/WorldObjBlueprintAssetsTest.java（filesystem-created，2026-10-06T15:08:26.391Z）
- src/test/java/com/kodu16/vsie/content/worldobj/WorldObjRenderCoordinatesTest.java（filesystem-created，2026-10-06T15:35:48.470Z）
- src/test/java/com/kodu16/vsie/content/worldobj/WorldObjSurfaceRenderingTest.java（filesystem-created，2026-10-06T15:55:36.061Z）
- src/test/java/com/kodu16/vsie/content/worldobj/WorldObjGizmoTest.java（filesystem-created，2026-10-06T16:28:47.292Z）
- src/test/java/com/kodu16/vsie/content/worldobj/WorldObjCreationPolicyTest.java（filesystem-created，2026-10-06T18:16:05.513Z）
- src/test/java/com/kodu16/vsie/content/worldobj/WorldObjSymmetryTest.java（filesystem-created，2026-10-09T06:47:56.096Z）

验证结果：执行 gradlew.bat test --offline --console=plain，保留的 45 个测试文件共 224 项测试全部通过，失败和错误均为 0。未启动 Minecraft。
