# CBC 可选依赖加载修复

崩溃报告 crash-2026-10-23_23.39.02-server.txt 显示：全局 PlayerEvent.StartTracking 回调在 CBC 未安装时执行 AbstractBigCannonProjectile 的 instanceof，抛出 NoClassDefFoundError。依赖元数据保持 optional；错误是兼容代码未按安装状态隔离。

追踪回调和客户端曳光尾迹现在先检查 CBC，再加载包含原生类型引用的内部实现。弹速与寿命的 CBC 钢材读取也放入延迟加载类；缺少 CBC 时使用源码钢材基础值 60 格/秒、60 tick，供通用数据读取安全使用。CBC 武器兼容入口增加缺失依赖保护。

主 Mixin 配置使用 OptionalCbcMixinPlugin，CBC 专用及相关 RPL 拦截钩子只在加载列表包含 createbigcannons 时启用，其余 Mixin 保持原有条件。

既有注册规则经核对保持：CBC 未安装时不注册敌对火炮、敌对机炮及对应方块实体，创造与管理员物品栏通过空条目检查跳过；掉落表附带 mod_loaded 条件，方块标签引用为可选。

未添加测试，未启动 Minecraft。验证范围是编译、依赖声明与入口静态检查；无 CBC 环境的实际运行仍需用户确认。
