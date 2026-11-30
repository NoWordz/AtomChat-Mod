# AtomChat 与 AtomLib Fabric 26.x 移植实施计划

**目标**　依次交付 Fabric 26.1.2、26.2、26.3，每站产出一对可安装 JAR，完成客户端与独立专服验收后再进入下一站。

**架构**　从两仓 `main` 上已验收的 Fabric 1.21.11 接续。AtomChat 复用聊天、卡片、布局和界面逻辑，AtomLib 继续提供绘制、控件和原生依赖。Minecraft API、加载器、图形后端和窗口事件的差异在对应平台接缝处理，客户端和专服使用同一完整 AtomChat JAR。

**技术栈**　Java 25、无重映射 Fabric Loom、Fabric Loader/API、Mixin、Minecraft GUI 渲染接口、Skija/Yoga、Iris/Sodium。

## 范围与基线

- 严格按 **26.1.2 → 26.2 → 26.3** 推进，仅做 Fabric。两仓每站各有 `platforms/<版本>-fabric/`。后站以已验收的前站实现为起点，三站视觉统一对照 1.21.11。执行时整站改完后集中复核，同一任务最多一位子代理，子代理不得再委派。
- 普通客户端启动默认走原版 GUI 分层。已在背景上合成的像素以原值回传 RGBA，包含 Alpha 为 0 但 RGB 有效的像素。HUD、暗化、补全、模糊、物品图标、开关面板、默认和不透明主题、窗口与输入都是必验项。Iris 是每一站的必装光影兼容场景。
- 保持原版签名、确认与过滤链路。私聊和关联状态限原版实际收件人，分享 sidecar 先于对应原版聊天包。无配套能力的收件人仍收到一条原版聊天。保留现有设置、配置和历史读取能力。
- 性能按用户最新决定后置。保留已知即时关闭首帧和整合包切页数据，记录本轮发现及复现条件，帧时、吞吐和与旧版持平均不设放行阈值。持续缺图、输入中断、崩溃或资源生命周期错误按功能问题处理。 [即时关闭分段](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-default-layers-delivery/close-cost-followup.md) · [整合包切页记录](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-item-share/validation.md)

### 执行前固定 1.21.11 参照

- [ ] 在两份实施工作树记录分支、HEAD、暂存区、工作区差异和未跟踪文件，确认两仓 `main` 的 1.21.11 已验收实现包含在接续提交中。对照两仓 `docs/STATUS.md` 和 `versions/targets.json`，分别记录运行验收与构建矩阵状态。1.21.11 完整包已在本地交付，AtomChat 常规 CI 仍走专服候选，AtomLib 仍登记在 `candidateTargets`。
- [ ] 用最新整合包 [部署回执](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-theme-avatar/deployment.json) 读回两只基准 JAR，核对 AtomChat SHA-256 为 `f03a4709ea127fd9525869e1cedbb2ca17202517264ae1185cf2c0a7a381009a`，AtomLib 为 `f216c41ef138179bfcfa0f0b0b226f9599f6b564b0388bca113ce46384dc19b0`。在隔离副本保留这对 JAR、世界、配置、资源包及光影组合。基准包的隔离实测覆盖默认主题、青柠和零 Alpha，六个固定画面 RGB 零差。收口前的实机组合已由整合包用户复测确认所有主题开关正常。 [主题与头像验收](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-theme-avatar/validation.md)
- [ ] 复用 [完整移植验收](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-default-layers-delivery/full-port-validation.md) 的 13 个画面检查点、四连接专服回放及 [整合包聊天兼容回放](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-item-share/validation.md)。原报告使用各自阶段的安装包。以最新基准 JAR 重放比较所需帧，保留回执、固定时间点和原始图。三站复用同样的聊天输入、资源、分辨率、GUI 缩放、语言和动画采样时点。

### 工具链与实际后端

AtomChat 目标表的三个 Loader 都写为 `0.20.1`，Gradle 依次为 `9.4.0 / 9.5.1 / 9.6.0`，Java 均为 25。AtomLib 只登记了三站的计划版本。每站开工时用 [Fabric Meta](https://meta.fabricmc.net/) 和 [Fabric Maven](https://maven.fabricmc.net/) 核对该版正式游戏可用的 Loader、Loom 和 Fabric API，以实际解析、客户端及专服启动确认组合。目标表的 `official` 表示使用游戏自带的官方名称。26.x 采用 `net.fabricmc.fabric-loom`，按无混淆项目调整依赖、产包任务、Mixin 和访问扩展。 [Fabric 26.1 开发说明](https://www.fabricmc.net/2026/03/14/261.html) · [Fabric Loom 文档](https://docs.fabricmc.net/develop/loom/)

| 目标 | 已核对的版本事实 | 当站必跑客户端组合 |
| --- | --- | --- |
| **26.1.2** | 26.1 系列仍是 OpenGL。Fabric 26.1 指引为 Loom 1.15、Gradle 9.4.0、Java 25。 [Mojang 26.1.2](https://www.minecraft.net/en-us/article/minecraft-java-edition-26-1-2) · [Fabric 26.1](https://www.fabricmc.net/2026/03/14/261.html) | 默认 OpenGL。另启一套装 Iris + Sodium、实际打开光影的 OpenGL 实例。 |
| **26.2** | 正式版默认 OpenGL，Vulkan 为实验选项，选择后仍可能回退。Fabric 指引为 Loom 1.17、Gradle 9.5.1。本机已有实例在日志中报 OpenGL。 [Mojang 26.2](https://www.minecraft.net/en-us/article/minecraft-java-edition-26-2) · [Fabric 26.2](https://fabricmc.net/2026/06/15/262.html) | 默认 OpenGL、启用 Iris 光影的 OpenGL、原版 Vulkan。原版 Vulkan 使用支持该后端的机器，确认进世界后实际仍在 Vulkan。 |
| **26.3** | 正式版以 SDL3 接管窗口与输入。本机 `D:/Myworld/.minecraft/versions/26.3-Fabric 0.19.5/` 的启动 JSON 列出 `lwjgl-sdl`，日志同时记录 SDL 窗口和 OpenGL。SDL3 与图形 API 独立。Mojang 另列出 OpenGL/Vulkan 的 ShaderC 相关变化。Fabric 指引为 Loom 1.17、Gradle 9.6.0。 [Mojang 26.3](https://www.minecraft.net/en-us/article/minecraft-java-edition-26-3) · [Fabric 26.3](https://www.fabricmc.net/2026/09/15/263.html) | SDL3 + 默认图形后端、SDL3 + Iris 光影的 OpenGL、SDL3 + 原版 Vulkan。逐套记录实际后端，窗口与输入用真实键鼠和系统输入法复测。 |

截至 2026-11-29，Iris 官方发布项目的版本元数据列出了下表的 Fabric 候选和对应 Sodium 依赖。进站复查下载项、依赖和 JAR 内的 `fabric.mod.json`，记录实际装载的文件与 SHA-256。优先复用基准 Photon v1.4。若该组合在目标版自身无法启用，先用仅装 Iris/Sodium 的实例取证，再选能真正开启的同版兼容光影并保留独立的零 Alpha 对照。任何一站都需 Iris 加载、光影开启和实景截图三项证据。

| 游戏 | 已核对的 Iris Fabric 候选 | 该发布项指定的 Sodium |
| --- | --- | --- |
| 26.1.2 | [1.11.4+26.1-fabric](https://modrinth.com/mod/iris/version/sZbVsl2Q)，条目明确含 26.1.2 | `mc26.1.2-0.9.2-fabric` |
| 26.2 | [1.11.4+26.2-fabric](https://modrinth.com/mod/iris/version/gxZWWnKH) | `mc26.2-0.9.2-fabric` |
| 26.3 | [1.11.7+26.3-fabric](https://modrinth.com/mod/iris/version/vTN4NRGW) | `mc26.3-0.9.2-fabric` |

Iris 的 26.2、26.3 官方源分支均可见 `IrisRenderSystem.getGlDevice()` 对 OpenGL 设备的依赖。以上发布页可证目标游戏支持，实际加载与光影效果仍须实测。原版 Vulkan 与 Iris/OpenGL 各走一套实例。如果执行时 Iris 官方明确支持目标游戏的 Vulkan，再添加 Iris + Vulkan 联合回放，并以日志确认 Iris 光影和 Vulkan 同时工作。 [Iris 26.2 源码](https://github.com/IrisShaders/Iris/blob/26.2/common/src/main/java/net/irisshaders/iris/gl/IrisRenderSystem.java) · [Iris 26.3 源码](https://github.com/IrisShaders/Iris/blob/26.3/common/src/main/java/net/irisshaders/iris/gl/IrisRenderSystem.java)

## 复用与版本接缝

下表路径按各自仓库根目录解析。每站先在正式游戏源码或字节码里找到方法、描述符和调用时点，再调平台实现、资源及 Mixin。用真实客户端、专服入口验证关键注入发生。

| 职责 | 复用与改动落点 |
| --- | --- |
| AtomLib 构建与产包 | 以 `platforms/1.21.11-fabric/build.gradle`、`settings.gradle`、wrapper、`fabric.mod.json`、`atomlib.mixins.json` 为参考，在当站平台配齐。复用 `gradle/module-layout.gradle`、`gradle/atomlib-dependencies.gradle` 和 `gradle/render-adapter.gradle` 的模块、原生依赖、测试及本地 Maven 产包。按目标选生产任务，旧 Fabric 保持现有重映射路径。 |
| AtomChat 构建与产包 | 以 `platforms/1.21.11-fabric/src/main/` 和 `src/renderComparison/` 的完整客户端入口、资源以及现有服务器闭包为参考。接入 `gradle/atomchat-native-platform.gradle`、`gradle/atomchat-atomlib.gradle` 和现有共享层装配，保留正式设置资源和双语资源。新目标的默认产物即完整包。目标表、`versions/atomlib.json`、`tools/verify_targets.py` 和 `tools/frontend_contract_ci.py` 只在当站构建契约确需支持时扩展。 |
| AtomChat 协议与文本 | 复用 `shared/src/main/java/com/atom/chat/net/` 的编解码、`PlayerCardPairing`、`ConvertedSharePairing` 及反应配送。平台侧核对 `SendPipeline`、`ShareChatIntakeMixin`、`ReactionPrivateMessageMixin`、`ReactionServerSendMixin`、`CardCompanionServer`、`CardCompanionClient`、`MessageHandlerMixin`、`ChatHudMixin`。保留 `AtomChatCards.shareFromClient(ShareCard)`。头像对象只在 AtomChat 的富文本展示路径处理，保留原版组件、样式和交互。 |
| 原版 GUI 与渲染 | AtomChat 落点为 `NativeChatLayerPass`、`GuiDrawAccess`、`PanelBlurRenderer`、`GuiBlurProgram`、原版字体与物品适配、`shared/src/main/java/com/atom/chat/nav/PageTransitionComposite.java`。AtomLib 落点为 `MinecraftRenderBridge`、`GuiTextureLayer`、`VanillaItemPass`、`MinecraftItemIcons` 和 `platforms/shared/` 中的 Skija 绘制与图集代码。延续原版 GUI 中的提交位置、已合成颜色以无混合方式回传、借用资源当帧归还和离场快照拥有独立图标像素。 |
| 26.3 输入与窗口 | AtomChat 落点为 `AtomChatScreen`、`SuggestorWiring`、`MouseHandlerAccessor`、`DragDropPasteUpload`、`NativeDialogBridge` 和 `shared/src/main/java/com/atom/chat/util/WindowsFileDialog.java` 的宿主句柄接口。AtomLib 对应 `ControlInputAdapter`。控件继续消费已有逻辑键和修饰符。后台切换、文件拖放、窗口原生句柄、剪贴板和输入法集中在 26.3 平台适配。 |

## 阶段一 · Fabric 26.1.2

- [ ] 建立双方 `platforms/26.1.2-fabric/`，登记当站工具链和目标。先使 AtomLib 无重映射打包与本地 Maven 出包可用，再让 AtomChat 编译、测试依赖指向同一当站 AtomLib 安装包。用 JDK 25 核对编译和运行，沿用 Java 17 公共模块已有的兼容约束。按 26.1.2 的名称重查 Mixin、访问扩展、资源命名及启动入口。测试探针单独出包。
- [ ] 接通原版消息发送、接收、实际收件人配送及 sidecar 顺序。先跑签名分享、转换配对、反应、头像展示等现有回归，再运行下文专服矩阵。专服不装 AtomLib 的启动路径须通过。
- [ ] 在原版 OpenGL GUI 分层接通已验收的零 Alpha 回传、模糊、字体、图标图集与离场快照。复核普通启动选中分层，OpenGL 与 Iris 两种场景均执行完整客户端矩阵。
- [ ] 按交付步骤核验并落盘两只 26.1.2 JAR。客户端、专服和部署回执均为 Go 后，才开始 26.2。

## 阶段二 · Fabric 26.2

2026-11-29 确定按 GPU 优先的离屏方案推进，CPU 栅格用于对照。完整验收继续使用本文矩阵。 [26.2 Vulkan 细化方案](2026-11-29-fabric-26.2-vulkan-rendering.md)

2026-11-30 本机验收通过。普通 OpenGL、Iris + Photon 和 Vulkan 各有 13 个基准对照点，双向实机、NCR + Chat Heads、历史、只装 AtomChat 和配套专服的四连接均已实测。最终 AtomChat 和 AtomLib JAR 已落盘并安装到现有 26.2 测试入口，测试复用已有客户端。 [验收记录](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.2-fabric/validation.md) · [部署回执](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.2-fabric/deployment.json)

- [x] 以已验收的 26.1.2 实现建立双方 `platforms/26.2-fabric/`。映射到 26.2 的实际类和方法，先复测服务端协议和 OpenGL。核对现有直接 GL 调用尤其是 `GuiTextureLayer.copyMainColor()` 的 FBO 拷贝、`MinecraftRenderBridge` 里的 `GlDevice/GlTexture`、模糊状态及 `VanillaItemPass` 的图标绘制。
- [x] 在支持 Vulkan 的隔离客户端确认游戏实际选择的设备，核对 26.2 Blaze3D 颜色纹理、命令编码器、采样器、GUI 提交和物品渲染的公开接口。先用小探针验证获取正确宿主颜色、颜色格式与坐标、写入可采样纹理、按原版顺序回传 RGBA，以及同帧产出首次关闭用图标。探针需要跑在游戏的 Vulkan 设备上，并保留 PNG、纹理读回、设备类型与调用时点。GL 类型与调用保留在已确认的 GL 路径。
- [x] Vulkan 优先复用原版纹理复制、GUI pipeline 与原生物品绘制。Skija 若无法直接借用该设备的纹理，先验证可行的像素传递边界，例如由原版命令编码器读回/上传、Skija 在栅格面合成。仅在宿主取样、同帧图标、遮挡、模糊和原样 RGBA 回传全部满足时采用。若现有接口无法满足或需要替换渲染架构，保留探针与失败位置，提交已证实的选项与行为影响，26.2 保持 No-Go。
- [x] 同一对 26.2 JAR 通过默认 OpenGL、Iris 光影和真 Vulkan 客户端矩阵，以及本版专服矩阵。若选择 Vulkan 后日志显示回退，查驱动与硬件并在实际 Vulkan 环境复测。两只 JAR 核验、落盘和部署后才开始 26.3。

## 阶段三 · Fabric 26.3

26.3 候选已用 Gradle 9.6.0 干净构建。回放复用既有独立 QA 目录及新建的 `backend-world-26.3`，切换后端时复用同一个世界。原版 OpenGL 阴性对照复现缺少 Mojang 启动参数 `-XX:StackShadowPages=32` 的原生崩溃，补齐参数后原版和配套均进世界。实际 PCL2 和专服验收、临时部署与回退均已记录。[26.3 验收](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.3-fabric/validation.md)

2026-11-30 在 26.2 配对部署之后启动接口核查。原版 26.3 客户端缓存已用 Mojang SHA-1 `e877b6a07acd633fb3bb475002175cec036e7b87` 核对，Java 25，Fabric Meta 确认 Loader 0.20.1 可用。实际字节码提供 `Window.handle()`、`MouseHandler.onDrop(long, List<String>)`、`Minecraft.onTextInputFocusChange(GuiEventListener, boolean)` 和 `GuiEventListener.preeditUpdated(PreeditEvent)`。AtomChat 的图像拖放、文件选择父窗口、键鼠事件和 AtomLib 的 `ControlInputAdapter` 是 SDL3 入口。两种图形后端都需按 ShaderC 的显式输入输出位置检查原版 GUI 着色器。 [Fabric SDL 迁移说明](https://www.fabricmc.net/2026/09/15/263.html) · [Mojang 26.3](https://www.minecraft.net/en-us/article/minecraft-java-edition-26-3)

- [x] 以已验收的 26.2 实现建立双方 `platforms/26.3-fabric/`。核对正式版渲染接口和 ShaderC 下的顶点输入、采样器声明以及 Alpha 回传着色器。分别验证 OpenGL 和 Vulkan 的 pipeline 在实际游戏中编译、提交、恢复窗口后重建。专服回放显式设置且记录测试白名单和测试身份，26.3 默认启用白名单。
- [x] 替换生产路径和回放夹具里的 GLFW 事件、按键数值、鼠标按钮及窗口句柄来源。用 Minecraft 的 `InputConstants` 和屏幕事件区分物理键位与跟随布局的编辑快捷键。让自绘输入的焦点变化经过宿主 `TextInputManager`，按 26.3 的 preedit 事件验证候选、提交、取消和焦点恢复。核对屏幕文件投递、原生选择器父窗、窗口模式和缩放事件，确保切换后输入只处理一次。 [Fabric SDL 迁移说明](https://www.fabricmc.net/2026/09/15/263.html) · [Mojang 窗口与输入说明](https://www.minecraft.net/en-us/article/minecraft-java-edition-26-3)
- [x] 默认 OpenGL、Iris + Photon、原版 Vulkan 各完成 SDL3 和画面回放。实体键鼠、输入法和正版签名由用户通过既有 PCL2 入口完成。单包及配套专服、双真实客户端、第三方兼容和打包有独立证据，两只 JAR 已核验并落到各自 D 盘平台目录。PCL2 保留原设置，两只临时显示用 JAR 已回收。

### 三站本机交付

| Minecraft | 验收 | 交付 |
| --- | --- | --- |
| 26.1.2 | [本机记录](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.1.2-fabric/validation.md) | [部署回执](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.1.2-fabric/candidate-deployment.json) |
| 26.2 | [本机记录](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.2-fabric/validation.md) | [部署回执](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.2-fabric/deployment.json) |
| 26.3 | [本机记录](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.3-fabric/validation.md) | [交付回执](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.3-fabric/local-candidate-delivery.json) |

## 每站验收矩阵

### 客户端

| 用例 | 操作与通过证据 |
| --- | --- |
| 默认分层、HUD、暗化和模糊 | 用实际安装包普通启动，省略强制渲染模式参数。记录所选分层和实际设备，在进世界后捕获 HUD、快捷栏和消息的相对位置，面板开合、亮/暗背景、面板及卡片模糊、GUI 缩放前后。以 1.21.11 同场景和固定动画进度做叠图及差分。跨版本世界背景本身有变时保留整帧，同时用固定背景与 UI 区域确认层序、遮挡、边缘和颜色；可控像素样本沿用精确断言。 |
| 主题与零 Alpha | 默认毛玻璃与不透明的青柠捕获开场、关场、稳态及再次开启，记录实测面板不透明度和模糊设置。其他主题若进入不同的合成分支，补测该分支。复用 `probe/run.py` 与 `pixel-diff.json` 的控制变量做法，以同版本、同后端、同场景分别输入 Alpha=0 和 Alpha=1，在开启/关闭 42%、稳态面板、稳态 HUD、已关闭、再打开六处比较可见 RGB，差异像素须为 0。用实际回传纹理中已知非零 RGB 的零 Alpha 样本核对 RGBA 原值，无丢弃、预乘或混合。保存探针原始数据和真实 Iris 光影录像。 |
| 即时关闭与原版图标 | 先让旧的钻石斧或钻石可见，再经实际服务端分享收到不同的绿宝石。在绿宝石进入可见列表后的第一个常规绘制帧前用真实 Escape 关闭。记录接包、入列表、常规绘制帧数、关闭输入及退出首帧，核对离场画面已含绿宝石。另测进入设置再关闭且图集已被 HUD 更新时，老页仍画正确图标。抽样原版附魔或动画图标，确认原版图标材质和裁剪。 |
| 输入、补全与窗口 | 打开聊天、输入中英文本、命令补全上下选择/Tab/鼠标点击、Enter 发送、Escape 退回游戏。验证文本剪贴板、图片粘贴/拖放和文件选择器。切换焦点、全屏、窗口尺寸及 GUI 缩放并核对坐标与画面。26.3 增加系统中文输入法的预编辑、候选确认与取消、Alt-Tab 回焦、无边框/独占模式切换、物理键绑定与当前布局的编辑快捷键，记录测试 OS、窗口驱动和输入法。 |
| 聊天与兼容 | 两个真实客户端互发文字、物品、坐标和表情，确认面板与 HUD 的卡片、回执、原版文本和设置页实际可用。回放原版签名、系统/转换消息、改写前缀、遮盖正文、带玩家头像的成就消息和历史读回。复用 1.21.11 的 NCR + Chat Heads 场景，按目标版核对第三方文件；缺少相应版本时，用产生同类原版包与实际 HUD 投递的夹具验证协议，记录第三方组合实测范围。Iris 的实装验收必须独立完成。 |

### 专服

- [ ] 使用本轮完整 AtomChat JAR 在无窗口的 Fabric 专服启动一次，专服不装 AtomLib。再装入当站 AtomLib JAR 启动一次，检验客户端入口、图形和窗口依赖未被专服加载。留启动、连入和正常停止日志。
- [ ] 复用基准 `full-port-server-api/run.py` 和 `check.cjs` 的四连接角色及包日志断言，先校准该版协议。A 发件、B 收件、C 有能力的旁观者、D 无配套能力。公屏原版消息各到一次。A 用原版 `/msg` 向 B 发私聊，正文、相关回执和表情状态只到 A/B，C、D 收不到私聊及关联侧载，C 提交该消息的反应请求被拒。检查两端消息 ID 和重连后的订阅状态。
- [ ] 在公屏发物品和坐标分享，按每个连接的包序断言声明能力的合法收件人各有一个 sidecar，先于对应且唯一的原版消息。D 只收到一条原版消息。私聊保留现有分享入口的公屏限制。用签名消息与转换后的系统消息分别覆盖，测试重复、迟到或不匹配 sidecar、正文遮盖和取消投递均不会错误绑卡或恢复被遮盖的内容。保留逐连接 `packets.ndjson` 和原版/HUD 结果。
- [ ] 另用能实际签名的正版客户端和隔离在线验证专服，确认普通聊天和原版签名命令经现有连接发送并被原版接受，检查签名/确认行为、原版过滤和显示。离线四连接回环提供配送与顺序证据，签名验收另有有效签名的运行记录。再走服务端配置读写和权限拒绝、表情回执，以及已发布能力中通知、档案/头像、资源包与媒体的实际握手及最小往返。记录测试启用的能力和匹配的客户端结果。

## 每站构建、部署与回退

- [ ] 按当站记录工具链、两仓源码状态、实际命令和结果。用 JDK 25 先在 AtomLib 平台目录执行 `./gradlew.bat clean build verifyArtifact publishToTestRepository --no-daemon`，通过 `-PatomlibTestMavenRepo=<当站证据目录内的绝对 Maven 路径>` 隔离配套依赖。OpenGL 跑 `hiddenGlTest hiddenGlBrokenShaderTest`，Windows 保留 `-PatomlibTestFont=C:/Windows/Fonts/msyh.ttc`。Vulkan 和 SDL3 的原生行为用当站真实客户端补证。配套 Maven 主 JAR、平台发行 JAR 和客户端实际加载的 AtomLib 文件逐个校验摘要。
- [ ] AtomChat 在当站平台目录以 `./gradlew.bat clean build verifyAtomLibInput --no-daemon` 构建，传入 `-PatomlibMavenRepo=<上述绝对路径>`。复用现有 `versions/atomlib.json` 的配套依赖校验。保留基线的设置契约内容，核对实际包内 `META-INF/atomlib/frontend/atomchat-settings/3/design.fcl`、`manifest.fcl` 和设置页加载。兼容时跑现有 `frontendContractCheck`，并按所执行测试的覆盖范围记录证据。AtomChat 根目录运行 `python tools/gen_seams.py --check`、`python tools/verify_targets.py`、`python tools/verify_jars.py --profile atomlib-consumer platforms/<版本>-fabric`，两仓跑 `git diff --check`。
- [ ] 查包内 `fabric.mod.json` 的 Minecraft、Java 和 Loader 范围、客户端/专服入口、Mixin、访问扩展、资源和原生依赖。AtomLib 使用正式 `distributionJar`，AtomChat 使用完整安装包，检查两只包都可直接放进目标实例的 `mods/`。包内应有完整运行资源，测试探针、开发包、源码包以及重复的 UI/原生载荷不进入成品。
- [ ] 本机交付使用当站受测且摘要一致的两个 JAR。工作树原产物分别在 `platforms/<版本>-fabric/build/atomlib-consumer/libs/` 与 `platforms/<版本>-fabric/build/libs/`。镜像到 `D:/AtomChat-Main/platforms/<版本>-fabric/build/atomlib-consumer/libs/` 和 `D:/AtomLib/platforms/<版本>-fabric/build/libs/`。现有 `tools/frontend_contract_ci.py build-local` 仅接受旧目标和 Java 17/21，且要求已配置严格构建。26.x 初站按项目约定使用直接 Gradle 构建并镜像、核对内容。若当站已经接入 Java 25 和对应目标的 `build-local`，使用 `--target <版本>-fabric --delivery-root D:/AtomChat-Main` 进行本机交付。
- [ ] 用每站独立的隔离客户端实例和专服目录部署。停实例后归档旧包、`options.txt`、配置、Mod 清单和测试世界副本，按实际 Mod ID 检查重复包。两只 JAR 先暂存，校验后成对替换，使用 `Get-FileHash -Algorithm SHA256 -LiteralPath` 读回，记录工作树产物、D 盘交付、客户端和专服加载文件的对应关系。未通过的实例保留失败日志并恢复到上一次已验收配置。
- [ ] 回退时停客户进程和专服，按回执移走本次两只包并恢复同实例的旧包及受影响配置，核对恢复摘要。有世界升级的实例以备份副本恢复原游戏版本、Loader、整套模组和该版本的世界；用原版本实例复启确认。新建测试实例失败时保留隔离目录和证据，前站已验收实例继续作为使用入口。

## 每站 Go / No-Go

- **Go**　当站有两只经过包检查的安装 JAR，工作树、交付目录与实测文件可按摘要对应。该站所有必跑客户端组合与专服用例均有通过证据，默认分层、RGBA、签名、私聊和 sidecar 顺序逐项成立。部署回执能还原模组与测试实例。完成一次集中复核，更新两仓 `docs/STATUS.md` 与当站实际构建目标记录后，才推进后站。
- **No-Go**　缺少任一安装包、Iris 光影、应跑的真实后端、窗口输入、签名或专服收件证据，或者出现功能回归、错误递送、掉层、失图、配置/历史不兼容，停在本站。记录失败场景、实际后端、日志、影响范围和复测入口。修复后重验受影响用例，产物变化时核对新摘要及受影响的两端实测。
- [ ] 每站在 `D:/AtomChat-Backups/2026-11-29-fabric-26x-port/<版本>-fabric/` 归档工具链和 Mod 清单、测试命令与通过/失败/跳过统计、客户端原始截图和像素差分、后端及光影日志、SDL3 输入回放、专服日志与包观察记录、构建报告、部署与回退回执。分别写明已通过、已实现待验和受阻项。性能记录随证据保存，留给后续专轮。
