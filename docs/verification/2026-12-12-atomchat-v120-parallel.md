# AtomChat 1.2.0 第二轮性能审计（2026-12-12，本地）

上轮记录见 [1.1.0 基线与第一轮优化](2026-12-12-atomchat-v120-performance.md)。本次直接在本地 1.2.0 继续，保持 AtomLib 接口和版本要求、主题卡片中心、320 ms 时长、图像质量和热重载冲突规则。文中运行名用于区分历史样本，临时目录不随仓库分发。

## 新参考项目

上轮已研究 Sodium、ImmediatelyFast、Gnetum、Exordium 和 Ixeris。本轮另选三个项目。下载量来自 2026-12-12 查看时的 CurseForge 页面，数字会变化。

| 项目 | 阅读位置 | 适用于 AtomChat 的做法 |
| --- | --- | --- |
| [ModernFix，约 2.64 亿](https://www.curseforge.com/minecraft/mc-mods/modernfix) | [DynamicBakedModelProvider](https://github.com/embeddedt/ModernFix/blob/31480d3cf1039be891c44b65d001e4a2904bf92e/src/main/java/org/embeddedt/modernfix/dynamicresources/DynamicBakedModelProvider.java) | 复用按完整输入标识的派生结果。圆角着色器连同局部绘制边界复用，沿用原有 128 项上限 |
| [Entity Culling，约 2.47 亿](https://www.curseforge.com/minecraft/mc-mods/entityculling) | [CullTask](https://github.com/tr7zw/EntityCulling/blob/d53883adf4b39256952b2ac29f2a434b53e56778/src/main/java/dev/tr7zw/entityculling/CullTask.java) | 按需请求后台计算。图片任务执行前和发布前检查代次，过时任务跳过读取或丢弃结果 |
| [C2ME，约 2332 万](https://www.curseforge.com/minecraft/mc-mods/c2me) | [GlobalExecutors](https://github.com/RelativityMC/C2ME-fabric/blob/82d99eb595d56ad8a03aee0dd29a38ee746f7e2e/c2me-base/src/main/java/com/ishland/c2me/base/common/GlobalExecutors.java) | 隔离执行器并控制并发。预设 I/O 和壁纸解码各一条线程，空闲 10 秒释放，不再与通用线程池竞争 |

没有引入这些项目的代码或依赖。GPU 上下文、游戏状态和提交回滚仍由原线程负责。内置壁纸已有的分区渲染保留。

## 改动与证据

- 旧实现选中自定义卡片后在后台校验和暂存文件，提交后再读磁盘。小图在 downscale 中直接返回编码图像，留到绘制时才需要像素。现在对可缓存的自定义静态壁纸，在暂存期间并行准备 CPU 像素，使用同一份已验证字节。命中当前或上一张时跳过。原有大文件限制、完整内容比对和失败回滚均保留。1025 像素沿用旧版近似 1 倍的尺寸规则。
- WallpaperStore 发布新版本时释放未接收的旧结果。失败、取消和过期选择不会接管图像。仍有一次主线程分块比对及磁盘事务，无动效的直接应用仍走同步提交。两个线程池各最多执行一项，排队中的过期请求到执行时丢弃。
- OpenGL 主帧缓冲使用保留目标 alpha 的混合器，扩散快照录制和私有图层使用普通合成。Vulkan 延续桥接层批量提交与普通合成。两个绘制对象分开持有，跟随同一屏幕的单张模糊纹理释放。七份屏幕实现覆盖八个目标。没有在工作线程发起 GPU 命令。
- 计数结果 来自两次独立插桩游戏进程，旧版为本轮之前的本地 1.2.0，均在其他目标构建期间运行，仅比较调用次数。10 次交替切换，提交后读取源图 1 → 0，完整读取 21 → 20，新增后台预解码 1 次，最终比对、壁纸刷新和模糊各 10 次，未消除热重载回声。文件事务耗时两轮合计分别为 174.426 和 242.778 ms，不能据此宣称事务加速。
- JFR 线程记录 确认两个后端都各启动一次 AtomChat-PresetIO 和 AtomChat-WallpaperDecode。CPU 位图测试覆盖 320、1025、1080 宽度，实际 CCB 的 JPG 和 PNG 分别对照原版 drawWallpaper，575×899 每张 2,067,700 字节一致，见 真实资源对照。
- 首轮 1.21.1 Fabric、26.2 和 26.3 新测试直接比较了不同来源的 PNG 编码，长度不同。改为同画布完整像素逐字节比较，并增加实际壁纸绘制和尺寸断言。开启 ATOMCHAT_NAV_BENCH 后聚焦测试 40/40。独审发现 1025 边界、清空前待领取图像和 GL 私有快照混合三项，修正后复审通过。

## 双后端检查

26.3 Fabric，AtomLib 0.8.0，NVIDIA 617.42。与历史固定帧 A0 对照，两个后端各 13 帧、47,244,024 字节，差异均为 0。OpenGL 和 Vulkan 独立比较。功能回放覆盖真实拖动、点击、热重载、切换期间三个扩散位置、内置壁纸立即应用与持久化。固定帧结果不代表任意时刻的动画逐帧等同。

- OpenGL 固定回放第一次在资源加载期间退出（-1073741819），第二次通过。功能回放 glpixelParallel1 通过。
- Vulkan 固定回放一次通过。功能回放 vkpixelParallel1 打出完成标记后进程异常退出（-1073740940），不计通过。第二次在资源加载阶段失败（-1073740791），第三次 vkpixelParallel3 退出码 0。未取得能定位原因的 Java 转储。
- 功能回放与其他构建同时运行。第二次卡片切换时，有扩散绘制的帧中，OpenGL 11 帧，绘制耗时中位数 9.61 ms、最大 26.09 ms。Vulkan 16 帧，中位数 8.55 ms、最大 21.80 ms。该窗口整帧最长分别为 104.21 和 46.99 ms，包含读屏和其他绘制。两组都不能用来判定稳态性能达标。

## 停止测试前的候选版结果，仅适用于候选版

八端 12,116 项通过，78 项跳过，0 项失败。三个原生目标各 196 场景像素一致，40 张辅助图片与上一轮相同。该轮 清单 中的构建路径现由最终包使用，历史哈希仅指当时产物。1.21.1 Fabric 候选版 a7734d4d7cb8 在 定时回放 中对照 1.1.0。相同 AtomLib 0.10.0-hotfix、500 条消息、1600×900、每轮 10 次点击，旧新新旧共 4 个隔离进程。同期另有用户的 CCB 进程（关闭 AtomChat），未完成无重叠复测。按每轮去掉场景前 900 ms 后分别取分位数，再对两轮等权平均。单位 ms，越低越好。

| 1.21.1 整帧 | 1.1.0 P95 | 候选 P95 | 1.1.0 P99 | 候选 P99 |
| --- | ---: | ---: | ---: | ---: |
| 关闭 | 3.154 | 2.99 | 4.234 | 3.892 |
| 聊天 | 4.562 | 4.16 | 6.31 | 5.768 |
| 设置 | 5.6 | 3.487 | 7.796 | 4.405 |
| 外观 | 5.482 | 4.061 | 7.373 | 5.18 |
| 滚动 | 5.397 | 3.742 | 6.942 | 4.663 |
| 滚动后 | 6.074 | 3.998 | 7.94 | 5.226 |
| 连续切换 | 6.911 | 4.581 | 8.997 | 6.171 |
| 切换后 | 5.47 | 4.914 | 6.705 | 7.156 |
| 返回聊天 | 4.771 | 3.176 | 6.078 | 4.07 |
| 再次关闭 | 3.044 | 2.936 | 3.459 | 3.434 |

点击后的 430 ms 内每次最慢帧的中位数 80.15 → 21.22 ms，连续切换全阶段超过 33.33 ms 的帧数 20 → 0。首次聊天帧最长 341.20 → 412.22 ms。首次聊天长帧和静止 P99 有回退，不能判定全面达标。

26.3 两个后端各一对回放。OpenGL 先旧后新，旧包部分时段与日常游戏重叠。Vulkan 先新后旧，旧版首次启动退出 -1073741819 后重跑成功。以下为 JFR 记录的局部 P95，单位 ms。此处没有测自定义壁纸，两个后端均使用 BALANCED，卡片模糊强度为 0。不能拿局部绘制时间替代整帧或整合包性能。

| 26.3 路径 | OpenGL 1.1.0 → 候选 | Vulkan 1.1.0 → 候选 |
| --- | ---: | ---: |
| COLD_OPEN/settled_panel_after_key | 350.445 → 302.907 | 318.753 → 300.241 |
| HOT_OPEN/opening_layers_per_frame | 7.211 → 7.584 | 4.481 → 6.022 |
| HOT_OPEN/settled_panel_after_key | 265.491 → 268.067 | 264.763 → 265.195 |
| NAVIGATION/atomchat_layers_per_frame | 4.544 → 3.541 | 3.358 → 2.725 |
| STEADY/atomchat_layers_per_frame | 4.098 → 2.152 | 2.909 → 1.867 |
| MEDIA/atomchat_layers_per_frame | 1.774 → 2.004 | 1.678 → 2.193 |
| HUD/atomchat_layers_per_frame | 1.402 → 1.446 | 0.843 → 0.769 |
| EDITOR/atomchat_layers_per_frame | 7.535 → 7.421 | 6.098 → 5.643 |
| EDITOR/editor_drag_layers_per_frame | 11.975 → 12.848 | 10.455 → 9.938 |
| EDITOR/editor_move_layers_per_frame | 4.522 → 5.021 | 7.828 → 4.169 |
| EDITOR/editor_resize_layers_per_frame | 12.117 → 13.119 | 10.741 → 9.979 |

## 最终本地 1.2.0

用户要求停止测试并直接部署。最后增量把设置契约预热从字体、表情预热链中独立出来，表情扫描与栅格化共享一条可回收的后台线程。画布是否绑定 Surface 只在本帧首次需要时查询，每次绘制仍读取当前矩阵。最终包仅执行 assemble 和部署所需的包内容及哈希核对。没有沿用上面的测试结果为最终包背书。

以下是八端本地组装包的哈希，正式发布附件另按 CI 产物核对。

| 目标 | SHA-256 |
| --- | --- |
| 1.20.1-fabric | 31d4f46b8ebc4ba074bafc46540d79a8954525e19a26266bb8d80d22f64c8898 |
| 1.20.1-forge | 0d8dcc1963d873872ddf1f0a37676ed961d1f1887b779e309bf81624a71dff56 |
| 1.21.1-fabric | 2b5375914c6a85d20878ae96e7c84b0974420678240c80b9863a62defc6fcbe4 |
| 1.21.1-neoforge | e6f2dae409b4d8cedef014fb5250eef0c79749c755c5a418b8352e9d54f75c49 |
| 1.21.11-fabric | 0280762af68cab9f1dbbc0dc0e08b8cc4f4de1e5fd8f91a0f723c0f97c63d773 |
| 26.1.2-fabric | 2aeb14ebb39c2d437caa069ba13f72953f30433b4b12b35dda5d1e32e51edae0 |
| 26.2-fabric | 8049a4cda3ee313708ff038a88ebae354365d3f68012d4be915b3e66d58517d0 |
| 26.3-fabric | c2b3e315d99dbb460c91d12c165f0293c7c5c4847a33c19d210d88185dc74c51 |
