# 自定义炮塔旋转修复

现场日志确认：修改默认俯仰至 90° 后，服务端 actualRad 到达 1.5707964，客户端 client-received 收到实际角度，但完全没有 client-render 记录。普通炮塔正常，地面与子维度上的自定义炮塔均失败。

根因是 AbstractTurretBlockEntity 额外声明 public Level level = null，遮蔽了原生 BlockEntity.level。原生 setLevel 只更新父类字段；炮塔基类 tick 又在客户端立即返回，仅服务端会给遮蔽字段赋值。CustomTurretBlockEntity.updateRenderedRotation 检查到遮蔽字段为 null，直接退出，因此 OBJ 与原生 GeckoLib 都只绘制初始角度。普通炮塔动画回调没有这个世界字段检查，所以仍能转动。

修复删除重复的世界字段，统一使用原生方块实体的世界生命周期，并去掉服务端重复赋值。未更改索敌、角速度、开火逻辑或渲染入口。自定义炮塔仍使用既有单调时间平滑与实际角度同步；无新增每帧计算、网络发送或资源缓存。现有五秒诊断窗口保留，可用于后续现场核对 client-render 是否与服务端角度一致。

未新增回归或契约测试，未启动游戏。验证限于编译和静态调用检查，视觉效果仍需用户运行确认。
