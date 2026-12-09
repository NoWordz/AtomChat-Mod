# AtomChat Preview.r4 跨平台与自动下载修复

目标：只修现有八端的跨平台原生库启动、自动下载及失败恢复，不扩展功能或重构渲染架构。
基线：main 478ecfb0；两份用户报告位于 Downloads；AtomLib v0.8.4 兼容记录为验收依据。

- [x] 解除 AtomLibDependencyCheck 的 Windows 白名单，保留版本和实际 API 校验。
- [x] SkiaSupport 在 NativePreparation 尚未 AVAILABLE 时不触碰 Skija、不缓存临时失败；成功后可恢复。
- [x] 八端 HUD 延迟创建，下载或失败时保留原版聊天，删除/清理回调可在未创建时执行。
- [x] 字体和 emoji 预热、通知 HUD 及真实面板入口遵守同一就绪状态，恢复后继续工作。
- [x] 补能发现旧缺陷的行为回归；执行受影响测试、八端编译/构建及现有结构检查。
- [x] Android 16 x86_64 模拟器：冷缓存自动下载成功、真实网络失败、恢复重试，保留运行日志和界面证据；ARM64 真机覆盖单列。
- [x] 完成独立审查，修正阻断；版本升为 1.0.0-Preview.r4，交付实际安装包并逐项报告证据与限制。

实施顺序：先失败回归，再共享能力检查，再各入口延迟接线，随后构建、模拟器验证、独审与交付。沿用 AtomLib 0.8.0 编译接口/依赖范围，安卓运行配套 0.8.4；12 月 9 日用户追加授权：提交并推送 r4、更新项目状态、运行既有 GitHub/CurseForge 发布工作流、部署 WSL Prism 实例，并将临时与备份文件移入回收站。

验收限制：Android 自动下载、断网失败回退及同进程重试通过；进入世界仍在 Krypton Wrapper 的 libng_gl4es.so+0x3326fa 崩溃，6 GiB 模拟器和 2 GiB 游戏堆未解决。用户取消继续排查；本计划勾选仅代表上述实施及指定下载测试已执行，不代表 Android 渲染兼容通过。Linux/Windows 由本轮 Actions 验证，ARM64/macOS 实机未覆盖。

最终授权修订：用户随后改为只提交推送，不发布 GitHub/CurseForge。已撤下自动生成的 r4 发行页和标签；CurseForge 仅预检，没有正式上传。main 实现提交和通过的 Actions 保留，WSL 部署及临时/备份回收已执行，结果见 docs/STATUS.md。
