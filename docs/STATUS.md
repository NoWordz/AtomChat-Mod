# AtomChat 当前状态

## 2026-12-29 · 1.2.6 候选（八端源码已修复，待 CI 与实机验收）

- 版本升至 1.2.6，修复原版聊天信封被重复显示为正文的问题（以身份和原始正文证据精确剥离，不依赖 No Chat Reports）；补充原生文件选择器诊断与 SDL 最小化提示处理；修复图片发送能力协商、失败提示和托管上传回退行为。
- 新配置的图片上限默认为 8192 KiB（8 MiB），可配置上限仍为 16384 KiB（16 MiB）；已有明确配置值不强制覆盖。服务端待处理上传缓冲总量限制为 128 MiB。
- 八端均通过编译及针对性 JUnit：1.20.1 Fabric 106、Forge 122，1.21.1 Fabric 118、NeoForge 122，1.21.11 / 26.1.2 / 26.2 / 26.3 Fabric 各 45；合计 648 项，0 失败、0 跳过。
- 本地已校验 4 个候选 JAR（1.20.1 Forge、1.21.1 NeoForge、26.2 / 26.3 Fabric）；其余 4 端的最终打包或重映射受本地写入限制阻塞。完整测试先前另有 8 个文件链接/存储测试失败，尚未独立确认基线；上传失败相关测试已修复并通过针对性复测。
- 详细实施、验收记录和剩余风险见 [1.2.6 修复方案](plans/2026-12-28-v1.2.6-chat-picker-media-fixes.md)。Windows 选择器黑屏尚未实机确认消除，八端真实游戏回归及图片压力测试待做。本次不打发布标签、不覆盖本机实例、不推送商店；普通 Build CI 待提交推送后验证。

## 2026-12-24 · [1.2.5 已发布](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v1.2.5)，八端已部署到本机

- 标签指向 2d3b48a8。[正式工作流](https://github.com/NoWordz/AtomChat-Mod/actions/runs/51527744135) 14 项成功，GitHub 八个附件回读与 SHA-256 校验通过。CurseForge 接收 10569187–10569194，14:57 公开列表尚未显示；Modrinth 未配置完成，工作流跳过。未发布 AtomLib。

- 仅个人档案保留默认头像描边，保留扩展框。内置字体气泡和消息胶囊正文改用 400，其他常规文字和粗体保持 500/700。
- 只拦截本次会话中已确认的本人公聊、签名和展示内容均相同的重放。事发服务器未复测，无签名的系统消息不合并。[回显方案](plans/2026-12-23-atomchat-public-echo.md) · [AtomLib 手机端独立方案](plans/2026-12-23-atomlib-mobileglues.md)
- [八端验收](verification/2026-12-24-atomchat-v125-avatar.md)：12,607 项通过、78 项跳过，三个目标各 196 个设置页场景零差异。未启动游戏。

## 2026-12-23 · [1.2.4 已发布](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v1.2.4)，八端已实测字体和 HUD 缩放

- 八端同步：在线名册过滤空名和去掉格式码后为空的名字，避免返回会话列表时排序崩溃；指令候选跟随键盘选择滚动；HUD 编辑器拖聊天框四角可固定对角等比缩放（50%–200%，默认 100%），叠加原版 GUI 缩放。
- 六个 Fabric 端按 MiniHUD 左下信息行占位避让，1.20.1 逐行测宽。空间不足且缩到 50% 仍放不下时保留原位。设置面板仍可能被覆盖；Forge 和 NeoForge 未接入 MiniHUD 移植版。
- 中文 OpenGL 实测同装 Modern UI 时，外部字形首次上传把 GL_UNPACK_ROW_LENGTH 从 0 改为 10，绘制结束仍为 27。原先只保护头像上传（曾见 64），现在字形与头像共用像素解包状态恢复，Vulkan 旁路。聊天页对照后保留内置正文 500、粗体 700。
- [NCR #575](https://github.com/Aizistral-Studios/No-Chat-Reports/issues/575) 已提交，第三方服务器私聊、回显和装饰名识别仍待上游反馈。

12 月 23 日 14:30–14:32，八端 JUnit 共 1,605 项通过，0 失败、0 跳过，日志见本机 `build/v124-<target>-final.log`：

- Fabric 26.3、26.2、26.1.2 执行 `gradlew --offline build`（测试白名单，分别 348、384、343 项），1.21.11 执行 `test -PatomlibComparisonJar=…`（340 项）。
- 1.21.1 Fabric / NeoForge、1.20.1 Forge 各 47 项，1.20.1 Fabric 49 项。执行 `test`，按 `--tests` 选取 SuggestionGeometryTest、PlayerRefTest、ChatHudPlacementTest、NotificationHudEditor*、EditorReloadTest、AvatarReadbackWiringTest*。1.20.1 Fabric 的 Gradle 8.8 无法解析 LWJGL，使用临时 init 脚本映射本机同版本缓存。

14:33，26.3 Fabric 中文 OpenGL 隔离客户端同装 Modern UI、ImmediatelyFast、Iris、Sodium、MiniHUD，模拟仅含格式码的玩家名返回、连续 Tab 13 次、切换 MiniHUD 恢复位置、右上角拖到 125% 保存均通过，设置页未见横纹，回放退出码 0。截图见本机 `build/v124-input/build/verified124/`。仅部署到本机 26.3-Fabric。

14:48–15:33，Fabric 26.2、26.1.2、1.21.11、1.21.1、1.20.1，NeoForge 1.21.1 和 Forge 1.20.1 分别运行 `python build/v124-input/seven.py <key> <label>` 隔离回放，均正常退出。中文、Modern UI、OpenGL、1680×1050、GUI 3 下，七端设置页截图均未见字体横纹；拖动聊天 HUD 右上角从 100% 放大到 125%，左下角固定，保存重开及磁盘配置均为 125%。本机截图、环境和日志见 `build/v124-input/build/seven.html`。

回放预写的部分配置触发旧版迁移，圆角约 17.86、边框宽度 2；新建配置默认值为 25、4。截图不作为新装外观基线。Forge 回放从加载提示页进入测试世界，未验正常启动流程；1.21.11 使用 Fabric Loader 0.20.1。七端未逐端复测返回、候选翻页和 MiniHUD。原反馈服、完整整合包、Vulkan 和完整 196 项设置基线未验；本轮仅自审。

## 2026-12-17 · 1.2.3 本地测试，未发布

新增附属设置页快捷键，延迟创建默认标签图标。解绑聊天键后，通知 HUD 和编辑器只显示图标。[Java API 与附属开发](wiki/附属开发.md) 包含发送键旁按钮、设置和实时气泡示例。

Fabric 1.21.1 已通过 build-local 产物断言，已配对部署至本地 CCB（AC 6c2631ad，Voice 0.2.0 63130a32）。本次未逐端验证 HUD 和快捷键，实机待查解绑布局、输入时按 V 和设置页返回。

## 2026-12-16 · 语音附属界面（本地使用，未发布）

ComposerUi.Button.besideSend 支持发送键旁的靠右按钮和持续高亮。确认弹窗提供不再提醒、取消、确定三种操作。Fabric 1.21.1 build-local 通过，196 个设置页像素场景通过。CCB 已安装 AC 1.2.3（D1BBC6DD）和 Voice 0.1.0（8BB0DAFD）。语音波形已用 Skija 离屏验证，设置页测试未覆盖语音界面。新版完整游戏界面、真实声卡和多人联机待验。

## 2026-12-16 · 附属实时消息（未发布）

AC 1.2.3 新构建提供 LiveChannel、LiveBody、临时输入编辑器和确认弹窗。实时消息不进入公聊历史；服务端禁言集成可注册 LiveChannel.restrict。单包与多包历史交错接收有独立回归。八端编译，Fabric 1.21.1 build-local 及 196 场景像素回归通过。Voice 0.1.0 与 AC 已配对安装到本地 CCB。模拟测试覆盖三种语音路由，实际录音和多人界面仍待验证。

## 2026-12-16 · 1.2.3 本地交付状态

- 1.2.3 供本地使用，未发版。服务端设置分为消息、资源包和存储三栏，新增输入框与上下栏扩展接口，示例见 [ui-extension](../examples/ui-extension/README.md)
- 服务端公聊历史使用 JSONL，保存、分发、系统公开消息、分发上限、超过 100 条折叠和一次性合并加载均已实测
- 修复前的双客户端记录在首位进服断言失败；f796457e 后的新记录以 Alice 进服开头，七条事件 ID 各不相同
- Fabric 1.21.1 双客户端 Alice/Bob 回放通过：首位进服、后来加入分发、离服重进、ID 去重和历史顺序均通过
- 8 个目标端构建检查通过；设置界面像素回归 196 场景通过；Fabric 1.21.1 完整测试 2,797 项通过，21 项跳过
- 本地 Fabric 1.21.1 成品与 CCB 实例中的 atomchat-Fabric-1.21.1-v1.2.3.jar SHA-256 均为 D3D1A57048F1340ABB9989803BD155DDDA4DF42F626A61CA056250CDCBDD17E6
- 其他平台首位进服仅完成编译和静态检查，未分别完成多人实机回放；正版皮肤实时更换未实测

## 2026-12-16 · AtomChat 1.2.2 已发布

- [v1.2.2](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v1.2.2) 指向 `1bffcfb4`，北京时间 00:10 成为 GitHub Latest。八个附件已下载并核对 SHA-256、归档完整性和加载图标接入。
- [主线构建](https://github.com/NoWordz/AtomChat-Mod/actions/runs/49579271127) 12/12 通过。[发版工作流](https://github.com/NoWordz/AtomChat-Mod/actions/runs/49579271565) 16/16 通过。Forge 1.20.1 Linux 首轮在原生字形测试初始化 GLFW 时失败，同一提交重跑通过。
- [CurseForge 独立发布](https://github.com/NoWordz/AtomChat-Mod/actions/runs/49586189116) 已接收八个文件。回执及八个公开 CDN 下载的 SHA-256 均与 GitHub 一致。商店详情 API 本机返回 403，未确认列表展示。Modrinth 未配置。

| 目标 | CurseForge | 正式附件 SHA-256 |
| --- | --- | --- |
| 1.20.1-fabric | [10332566](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10332566) | `664d28d91b5b8d869bf4cc1345b0e7a98edd55f8c870d2919b4d4103663f7c2c` |
| 1.20.1-forge | [10332567](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10332567) | `3a41858f3f16996d5cd10168277f90a2ed80b29a13516a52927aa0212afdaba5` |
| 1.21.1-fabric | [10332568](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10332568) | `67f8a787faadb80c6143d08d45ef37d3133684e3a4bd3bfbe6cfdf758fa4bbc0` |
| 1.21.1-neoforge | [10332569](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10332569) | `5ee5ef28353e576dc0849cf56307b59fcc972de8dc035f8cf53bff4adbf978a9` |
| 1.21.11-fabric | [10332570](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10332570) | `9ff86df2b65bfcff03108427b64accf87e0024a3b82b4e4429b813a7aa1b3aaa` |
| 26.1.2-fabric | [10332571](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10332571) | `14aa058bc551f5dd0a3620481d3e389f2113c66148a822fa8b760aa66dbe4e1d` |
| 26.2-fabric | [10332572](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10332572) | `0290e8b83bb1887029527d716fdfc64373a7df4802a5ac62c8a2f07b2af50d97` |
| 26.3-fabric | [10332573](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10332573) | `ebfd57bc9262a640766ee0904eebd325746bc390587727019b57ec62aa0d45b4` |

## 2026-12-15 · AtomChat 1.2.2 验收通过

- 基于 [v1.2.1](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v1.2.1)（`a8ea9791`），复用消息筛选、折叠和历史排版结果，图片气泡改用环形加载图标。详见[性能方案](superpowers/plans/2026-12-15-atomchat-v122-performance.md)。
- 八端构建并部署至原实例，用户确认验收通过。本地测试 12,349 通过、78 跳过、0 失败。未做跨版本性能对比，不量化帧率收益。

## 2026-12-13 · AtomChat 1.2.0 已发布

- 正式标签 [v1.2.0](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v1.2.0) 指向 `a30624c5`。北京时间 00:08 发布为 GitHub Latest，八个安装包都已下载并核对 SHA-256、版本及关键类。
- [主线构建](https://github.com/NoWordz/AtomChat-Mod/actions/runs/48993430522) 12/12 通过，[发版工作流](https://github.com/NoWordz/AtomChat-Mod/actions/runs/48993950480) 16/16 通过。首轮独立编译夹具缺少 EdgePixelGrid，补入真实源码和画布接口后两套映射通过。首轮 Forge Linux 的 GLFW 初始化失败在后续构建中未复现。
- [CurseForge 独立发布](https://github.com/NoWordz/AtomChat-Mod/actions/runs/48995907816) 使用 GitHub 发布附件，八个文件均已公开，CDN 下载内容全部与 GitHub 一致。Modrinth 未配置，未发布。
- 下表为正式附件。下方验收记录中的本地组装包和性能样本另有哈希，不用于核对商店下载。

| 目标 | CurseForge | 正式附件 SHA-256 |
| --- | --- | --- |
| 1.20.1-fabric | [10249281](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10249281) | `0951e0a6dd5be050f18e859e4a6eb15fdb9e9b6126d5fc3eff9ef8d2b354a233` |
| 1.20.1-forge | [10249282](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10249282) | `a4be9d3dad89922fd35516a9773afdf379d2bac5b053128c2ec7ea6451e68ff6` |
| 1.21.1-fabric | [10249283](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10249283) | `bcc3a75600f3c3893db2882bc0db590cfdf392dac7931649a2718efe70567bf5` |
| 1.21.1-neoforge | [10249284](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10249284) | `52a75f16fcf3fa53aaa015db67da1e1de86821615082badb6ef05a99b96b9c54` |
| 1.21.11-fabric | [10249285](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10249285) | `11e2849ead492d22753dd52fc2dadb78ac7169a25acd3544629b1383832b7962` |
| 26.1.2-fabric | [10249286](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10249286) | `0e2622f8a4faa8fc036b3632ab1ea113f387efaa87769750708b21069eab4d62` |
| 26.2-fabric | [10249287](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10249287) | `ff78e51bd3065a6bd6076eb29682a98446ac4c6b93f1160ed3660d6615f582fd` |
| 26.3-fabric | [10249289](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/10249289) | `4f037168c742de13a453f3738b4d5d4598c8624b73464cec3b6d4800427ff9ca` |

## 2026-12-12 · AtomChat 1.2.0

- 八端统一到 1.2.0，保留 AtomLib 0.8.0 最低要求。新增预设与配置热重载、主题扩散、即时内置壁纸、系统字体选项和桌面原生选取器，包含 PR #6 的服务端清理优化。[更新说明](../RELEASE_NOTES.md#v120)
- 修正原生库准备前读取预设壁纸引发的启动崩溃。Sway 对归属可核验的 GTK 门户请求自动聚焦，无法匹配时保留手动聚焦。[启动与选取器记录](verification/2026-12-12-atomchat-v120-ccb.md)
- 八端本地包完成组装。最终增量包括独立设置预热、后台表情扫描和帧内画布查询复用。此前候选版实测切换长帧减少，首次聊天、媒体页及部分编辑器操作仍有回退，26.3 隔离回放存在偶发异常退出。未证实最终版所有场景都快于 1.1.0。[第一轮审计](verification/2026-12-12-atomchat-v120-performance.md) · [第二轮审计](verification/2026-12-12-atomchat-v120-parallel.md) · [性能优化实践](PERFORMANCE.md)
- 早期平台验证包括 Windows 前台、Linux X11 和 Wayland 及 [macOS 双架构挂窗](https://github.com/NoWordz/AtomChat-Mod/actions/runs/48961540137)。Android 保留兼容路径，未覆盖所有启动器。[早期验收](verification/2026-12-12-atomchat-v120.md)

## 2026-12-10 · 原 1.1.1 计划（已并入 1.2.0）

- PR #6 已合入 `main`（`588f4a67`）。专服清理托管图片和头像时，一次读取每个文件的大小与修改时间，排序时复用。已经验证的合并文件树在 NeoForge 1.21.1 通过 103 项网络测试，在 Forge 1.20.1 通过 7 项清理测试。合并后的主线 Build 12/12 通过。 [PR #6](https://github.com/NoWordz/AtomChat-Mod/pull/6) · [主线 Build](https://github.com/NoWordz/AtomChat-Mod/actions/runs/48481634955)

- 原计划的图片缓存清理、服务端表情单图预览和个人资料图片配额优化已纳入 1.2.0。 [实施方案](superpowers/plans/2026-12-10-atomchat-v111-disk-io.md)

- 本轮将隔离回放的运行副本、下载与打包副本和 PR 审查构建缓存共 832 项移入 Windows 回收站，包含 24,872 个文件，约 18.39 GiB。原有回收站条目和 46 个交件、构建输入及验收证据已核对。两个测试库因 Windows 路径过长，缩短目录名后回收，本地回执记录恢复所需的原路径。清理回执位于 `build/closeout-20261210/`。

## 2026-12-10 · AtomChat 1.1.0

- GitHub 与 CurseForge 已公开八个安装包。标签 `v1.1.0` 指向 `293f9377`，主线 Build 12 项通过。八个下载包均与 GitHub 成品 SHA-256 一致。发版和 CurseForge 工作流按用户要求取消时，GitHub 已建发行页，CurseForge 已接收全部八个文件。 [GitHub Release](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v1.1.0) · [主线 Build](https://github.com/NoWordz/AtomChat-Mod/actions/runs/48477201532) · [CurseForge 文件](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/all)
- 独立的映射分歧审计仍有 283 项未归类和 11 条陈旧记录。该结果与八个分发包的编译、专项测试和读回校验分别记录。
- 分发矩阵包含 Fabric 1.20.1、1.21.1、1.21.11、26.1.2、26.2、26.3，Forge 1.20.1 及 NeoForge 1.21.1。Fabric 1.20.1 纳入正式标签构建。 [更新日志](../CHANGELOG.md#v110)
- Fabric 26.2 的 Auv52 隔离实例复验了 NCR、No Chat Restrictions、Chat Heads、回显、私聊历史和微软拼音。可信作者的箭头公聊在收件人同名和旁观两种视角中都保留公聊，真实 TrChat 跨服监听逐字保留。管理员在服务端设置从粘贴样例生成模板并下发，真实收包按模板提取装饰名和正文。Youer 1.21.1 已验证原生 CHAT 与插件 RAW 类型的本人回显。Paper 自定义公聊的 `paper:raw` 回显回退在发版复核中修复，真实游戏注册表夹具覆盖了旧版直接取值、新版 Holder、未知类型与队伍消息。最终增量的 26.2 全套及七端专项共 314 项通过，独立复核核对了 1.20.1 实际收包的注册表查找。本轮验证范围为注册表回归，Paper 插件真实收包另待复验。
- 12 月 10 日的最后一轮本地检查中，26.2 全套 173 项和其余七端 380 项定向回归均通过。八端交件检查和独立复核通过。游戏验证集中在 26.2，其余目标各自的覆盖以构建与专项结果为准。
- WSL Fabric 1.21.1 在同一场景复验 OpenGL 视口，修复前后的 621 次取样中，最大相邻 RGB 均值跳变由 123.06 降至 1.00。Android 真机日志中发现的 Windows 启动拦截已通过成品启动对照复核。实际 Android 和 macOS 世界画面仍待验证，包括旧 Android 模拟器的 GL4ES 崩溃。

## 2026-12-09 · Preview.r4 已推送，未发布

- 本轮仅修跨平台启动检查、原生库下载期间的延迟初始化与失败恢复，版本为 `1.0.0-Preview.r4`。八端沿用 AtomLib 0.8.0 编译接口和最低依赖；Android 运行需同游戏版本、同加载器的 AtomLib 0.8.4 或更新版本。
- 本地八端最终 `assemble` 与 `NativeStartupRecoveryTest` 均通过（2026-12-09 00:17 完成）。回归覆盖临时下载失败不缓存、同进程恢复，以及资源重载清理不提前初始化原生绘图对象。沿用 12 月 8 日至 9 日三端各 196 个零容差设置场景的最终成功记录；先前 Forge/NeoForge 场景超时及 Forge Gradle TLS 失败均在原规则下重跑通过。
- Android 16/API 36 x86_64 模拟器、ZalithLauncher 2.9.2、Fabric 1.21.1、AtomLib 0.8.4 实测：冷缓存自动下载成功；断网失败仍进入主菜单并保留原版路径；失败页可重试，恢复网络后用户在同一进程下载成功。此结论不涵盖 ARM64 真机或 16 KiB 页设备。
- **未解决：Android 进入世界渲染崩溃。** 两次均为渲染线程 `GL11C.glDrawElements` 在 `libng_gl4es.so+0x3326fa` 触发 SIGSEGV。第二次模拟器已分配 6 GiB、游戏堆 2 GiB，崩溃时 Java 堆约 607 MiB、系统仍可用约 2.19 GiB；加内存没有消除崩溃。尚未完成移出 AtomChat 的同环境对照，不能归因于启动器或 AtomChat 任一方。用户决定停止继续排查，保留此已知问题。
- 新原生启动恢复测试已接入八个目标。Linux/Windows 构建和隐藏 OpenGL 验证以本次 GitHub Actions 的实际结果为准，不能替代 Android 进世界实机验收。macOS 和 ARM64 实机未覆盖。结构双生检查保留基线已有的 265 项未归类分歧、11 项陈旧声明，本轮新增三项平台别名差异已分类，不能将该检查报告为全绿。
- 实现提交 `28c7962a` 已推送 main；源码独审与发行接线增量审查未发现新增阻断。Build 的 12 项、标签工作流的 13 项均通过，覆盖八端分发构建和三端 Linux 验证。此结论限于受测构建、自动化行为和隐藏 OpenGL 场景，不代表 Android 世界渲染通过。 [Build](https://github.com/NoWordz/AtomChat-Mod/actions/runs/48233033228) · [标签工作流](https://github.com/NoWordz/AtomChat-Mod/actions/runs/48233084303)
- 用户随后改为只推送、不发布。标签工作流曾自动建立 r4 GitHub 发行页，已连同本次标签撤下，main 提交保留。CurseForge 仅执行 `DRY_RUN: true` 预检，未派发正式上传；公开发行仍为 r3。 [CurseForge 预检](https://github.com/NoWordz/AtomChat-Mod/actions/runs/48234705344)
- WSL Ubuntu 24.04 的 Prism Launcher 唯一 Fabric 1.21.1 实例已部署 AtomChat r4（SHA-256 `02122a369dd668357844139e770a85864496d83740fd25e427ef216f9180b137`）和 AtomLib 0.8.4（`fd95ceb7d630af4a90a781e86dbcf58680d138fbc64a73f45adf52740cd8372b`），其余 22 个模组摘要未变；后续游戏日志确认实际载入这两版。使用 `QT_QPA_PLATFORM=xcb` 后启动器窗口可见，已同步到当前用户 Linux 桌面入口和 Windows 的 WSL 专用快捷方式；未改 Windows 原生 Prism 入口。未代测 Linux 世界画面。
- 临时与备份文件共 56 项、5,440 个文件、2,159,963,183 字节移入 Windows 回收站，逐项核对原路径消失与回收内容存在，包含 `D:/AtomChat-Backups`、本轮测试暂存、撤销发布时的附件下载和 WSL 的旧 AtomChat 备份。必要日志压缩保留约 328 KiB；源码、正式构建输入、当前安装包和运行中的 Prism 日志保留。回执在本轮工作树 `build/release-r4/`。

## 2026-12-08 · Preview.r3 八端已发布

- GitHub 已发布 `v1.0.0-Preview.r3`，发布提交为 `52f005ab`。共八个安装包：Fabric 1.20.1、1.21.1、1.21.11、26.1.2、26.2、26.3，Forge 1.20.1，NeoForge 1.21.1。SHA-256 与发布工作流产物一致。Release 的 NeoForge Linux 隐藏窗口项重跑通过。 [发行页](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v1.0.0-Preview.r3) · [Build](https://github.com/NoWordz/AtomChat-Mod/actions/runs/48009818945) · [Release](https://github.com/NoWordz/AtomChat-Mod/actions/runs/48009818954)
- 新建外观预设可命名，预览显示已保存的壁纸。壁纸的横竖构图独立保存，裁切可调整选区宽高。头像和壁纸支持右侧连续缩放。表情与常用语每格滚轮滚动一行，各滚动区域采用聊天页动画。
- 自定义壁纸 100% 不透明度显示原图，降低时变暗。点击空白关闭指令补全后可继续输入。「聊天与通知 → 高级」的 Markdown 模式默认关闭，开启后覆盖面板、历史和 HUD。
- Vulkan 模糊在尺寸稳定时复用临时渲染目标。OpenGL 模糊减少重复恢复帧缓冲和视口。局部性能和像素对照以各自受测场景为准，未完成八端全场景整帧复测。 [版本日志](../CHANGELOG.md#v100-previewr3)
- 客户端最低前置仍为同加载器和游戏版本的 AtomLib 0.8.0。Forge 和 NeoForge 配装 AtomLib 时推荐 0.8.3，以获得专服 Yoga 加载修复。本机八端安装属于较早的候选批次，最终 GitHub 包未在这一轮覆盖本机实例。本轮发布范围为 GitHub。 [AtomLib 0.8.3](https://github.com/NoWordz/AtomLib-Mod/releases/tag/v0.8.3)

## 2026-12-05 · Preview.r2 八端已发布

- `1.0.0-Preview.r2` 已接入八个构建目标。聊天框与横幅共用 HUD 布局编辑器，聊天 HUD 进入右半屏时自动镜像。同步更新账号表单、会话卡片高亮、跳转与传送图标、面板动效和外部释放行为。
- 关于页的「点击跳转」改为开口圆角框与右上箭头。链接值跟随强调色，整行继续可点击。传送与分享坐标共用定位针。
- 面板保留原有描边。按用户最新决定撤掉音量键和电源键装饰。
- 客户端最低依赖为同 Minecraft 版本和加载器的 AtomLib 0.8.0。最终候选 `6897db48` 的 Windows 三端各通过 196 个零容差设置场景，完整八端 CI 在重跑后 12 项均通过。 [AtomLib 前端契约锁](https://github.com/NoWordz/AtomLib-Mod/actions/runs/47325459823) · [八端构建与三端回放](https://github.com/NoWordz/AtomChat-Mod/actions/runs/47487409145)
- 最终候选已部署到八个测试目标并核对安装包摘要。CCB 使用 AtomLib 0.8.1，26.2 使用独立的 `26.2-AtomChat-Preview-r2` 实例以保留 IRC 联调环境。
- GitHub 预览版 `v1.0.0-Preview.r2` 已公开。Release 工作流重跑 NeoForge Linux 验证后通过，从发布页下载的八份 AtomChat 和八份配套 AtomLib 0.8.0 均与构建产物的 SHA-256 一致。 [GitHub Release](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v1.0.0-Preview.r2) · [Release 工作流](https://github.com/NoWordz/AtomChat-Mod/actions/runs/47491506705)
- Fabric 1.21.1 OpenGL 的隔离性能组合搭配 AtomLib 0.8.1 性能候选。两轮共 12 对比较，HUD 平均 FPS 提升 34.25%，聊天面板提升 14.41%，两项 p95 帧时均下降。文字面板、媒体面板和聊天 HUD 的固定画面逐像素一致。
- 26.3 已实测原版 Vulkan 的 HUD、面板和窗口缩放恢复。配 AtomLib 0.8.0，六对 r1/r2 测试中 HUD 和面板的 95% 置信区间均跨零。该后端的帧率收益尚未证实。

## 2026-12-04 · Windows 三端恢复打包

- 移除了 AtomChat 对旧界面方法快照和独立审定提交的依赖。设置设计和运行时清单继续使用 AtomLib 0.8.0 的格式，三端新生成的两份资源均与已发布 r1 包中的字节一致。
- Forge 1.20.1、Fabric 1.21.1、NeoForge 1.21.1 定向 Windows 构建、安装包检查和每端 196 个零容差设置场景通过。主线完整 Build 亦通过。 [Windows 定向构建](https://github.com/NoWordz/AtomChat-Mod/actions/runs/47263708380) · [主线构建](https://github.com/NoWordz/AtomChat-Mod/actions/runs/47263707557)

## 2026-12-03 · Preview.r1 与 Fabric 1.20.1

- 八个目标的 AtomChat 版本为 `1.0.0-Preview.r1`。Fabric 1.20.1 客户端配套 AtomLib 0.8.0，专服可单装 AtomChat 与 Fabric API。
- BBS 用户确认 HUD 布局编辑器背景闪烁已解决。WATUT 周期截图的离屏绘制不再向游戏主画面重复叠加暗层。双缓冲区测试在 720p 和 1440p 均复现旧缺陷并验证修复。
- Fabric 1.20.1 与 Forge 1.20.1 的十个固定渲染场景逐像素一致。回环专服验证公私聊、消息守卫、回显、分享、权限、资源及媒体，另测 No Chat Reports 及 Paper 上的 TrChat、EssentialsXChat 和 AntiPopup。未配套 AtomChat 的部分聊天插件会产生发送者即时气泡与服务端系统回显并存的情况。
- GitHub Release 采用七个 `f91531a1` 已验收安装包和 BBS 确认的 Fabric 1.20.1 安装包。四个新版 Fabric 的 CI 构建和三个旧端的 Linux 验证通过，旧端的 Windows 打包检查报告界面契约记录与变更后的方法不同步。CurseForge 取 GitHub 的同一批安装包。 [构建记录](https://github.com/NoWordz/AtomChat-Mod/actions/runs/47066720152)
- GitHub 已公开 `v1.0.0-Preview.r1` 预览版，八个 AtomChat 安装包和 Fabric 1.20.1 配套 AtomLib 的附件摘要均已核对。CurseForge 八个平台文件已公开并核对加载器、Minecraft 版本、环境与依赖，Fabric 1.20.1 的 AtomLib 0.8.0 也已公开。 [GitHub Release](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v1.0.0-Preview.r1) · [CurseForge 文件](https://www.curseforge.com/minecraft/mc-mods/atomchat/files/all) · [发布回执](https://github.com/NoWordz/AtomChat-Mod/actions/runs/47071588968)

## 2026-11-30 · Fabric 四目标同版补发

- AtomChat 沿用 1.0.0-Preview。已在现有发行页补发 Fabric 1.21.11、26.1.2、26.2、26.3，并各自配对同 Minecraft 版本的 AtomLib 0.8.0。四个完整包的本机构建、测试及包检查通过。 [安装包](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v1.0.0-Preview)
- 26.3 使用本次补发 JAR 重跑专服四连接，验证公聊、私聊、分享卡顺序、配置读写及权限、档案和通知。真实聊天插件与 NCR 的组合仍待联测。 [配套 AtomLib](https://github.com/NoWordz/AtomLib-Mod/releases/tag/v0.8.0)

## 2026-11-30 · Fabric 26.3 本地验收通过

- 已移植到 Java 25、Fabric 0.20.1、SDL3 与 RenderPearl。聊天编辑快捷键跟随布局，打开聊天的绑定保留物理键位。聊天与自绘编辑框接入原版输入法焦点，文件拖放走屏幕事件，Windows 选图通过 SDL 窗口获取 HWND。
- 同一配对可重现构建摘要，58 项 AtomChat 测试通过。普通 OpenGL、Iris + Photon 与原版 Vulkan 实测即时关闭图标和设置切页。真实 OpenGL 与 Vulkan 两客户端通过回环专服互发文字、坐标、附魔物品和表情。测试复用既有 QA 目录与新的 26.3 合成世界。[验收记录](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.3-fabric/validation.md)

- 最新候选通过单包及配套专服四连接、NCR + Chat Heads 与历史读回、24 对零 Alpha 逐像素核对及三后端各 13 帧基准对照。三套 SDL 输入回放通过预编辑、提交、取消、回环拖放、无边框全屏及焦点回调。用户已在既有 PCL2 入口完成 Windows 实体桌面验收，开启安全验证的配套专服确认公聊与 /msg 完成签名。两只同摘要安装包已交付到 D 盘平台目录，PCL2 原配置已恢复。 [本地交付](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.3-fabric/local-candidate-delivery.json)

## 2026-11-30 · Fabric 26.2 本地验收通过

- 已建立双方 26.2 平台。AtomChat 构建、54 项测试、访问扩展与配套输入检查通过。同一对本地包在默认 OpenGL 和实际 Iris + Photon 的主世界打开了 AtomChat 面板。
- 2026-11-30。实际 Vulkan 的 GPU 离屏探针通过独立快照、同帧原版物品、零 Alpha 颜色回传及模糊。两仓已接入正式分层，Vulkan、默认 OpenGL 及 Iris + Photon 均实测即时关闭图标。仅装 AtomChat 与配套专服的四连接回放、正版公聊与私聊签名通过。
- 用户确认普通 OpenGL、Iris + Photon 和 Vulkan 的桌面验收通过。Vulkan F11 崩溃源于主画面变更尺寸后仍使用旧 GUI 层，已在同一窗口重现旧包崩溃并验证新包全屏往返。修复候选通过全屏原生选图与 Alt+Tab 回焦，用户确认操作和画面正常。 [探针与实机记录](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.2-fabric/validation.md)
- 最终候选通过实际双客户端互发、两种专服的四连接、No Chat Reports + Chat Heads 与历史读回。画面对照修复 Vulkan 灰色头像，三种后端各核对 13 个检查点。测试复用既有目录。两只安装包已放入 D 盘交付目录与现有 26.2 PCL2 测试入口并核对 SHA-256。 [部署回执](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.2-fabric/deployment.json)

## 2026-11-29 · Fabric 26.1.2 本地验收通过

- AtomChat 与 AtomLib 配套包已构建并安装到隔离 PCL2 实例。默认原版分层、实际 Iris + Photon、零 Alpha 回传、设置页、配套专服和正版签名均有同包证据。安装包与 D 盘平台目录已读回核对。
- 已补齐 26.1.2 新增的聊天许可、消息来源和系统包转换适配。普通客户端、No Chat Reports 与 Chat Heads、即时关闭图标、两客户端互发及四连接专服均有回放。
- Windows 11 上的普通客户端与 Iris + Photon 均通过剪贴板、全屏中选图、F11 与 Alt+Tab 回焦。普通客户端验证了剪贴板位图，Iris 验证了剪贴板里的图片文件。两种模式均确认回焦后输入和渲染正常。 [验收记录](D:/AtomChat-Backups/2026-11-29-fabric-26x-port/26.1.2-fabric/validation.md)

## 2026-11-29 · Fabric 1.21.11 成就头像与主题动画

- 用户在整合包里复测确认所有主题的开关动画正常。Fabric 1.21.11 的客户端和专服代码已收口，各平台目录提供配套可安装 JAR。本地完整包沿用已验证的 AtomLib 构建输入和设置契约，常规 CI 构建专服候选。
- 页面离场的物品图标录制由 1.21.11 平台处理。旧版共用过渡通过 Fabric 1.21.1 前端源码检查和原有过渡用例。1.21.11 配套实测覆盖 Photon、零 Alpha 和切换到设置后关闭面板时的图标保留。
- 成就等系统消息、聊天历史和引用改为通过统一的富文本显示路径略过原版玩家头像对象，保留原组件、文字、颜色和交互。核对了 Chat Heads 在 1.21.1 与 1.21.11 的两种画法。
- 搭配 AtomLib 的纹理回传修复，Photon 下的青柠主题开关动画通过。固定场景把宿主 Alpha 设为 0 时，开关中段和稳态共六张与不透明宿主参照的 RGB 像素差为零。隔离客户端还通过默认主题和当帧关闭绿宝石卡片。两仓 JAR 已同步平台产物和报告问题的整合包。 [验收记录](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-theme-avatar/validation.md) · [部署回执](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-theme-avatar/deployment.json)
- 后续按 Fabric 26.1.2、26.2、26.3 的顺序移植。每版验证 Iris 和实际画面回传，再交付配套 JAR。性能调优继续后置。 [移植方案](superpowers/plans/2026-11-29-fabric-26x-port.md)

## 2026-11-29 · Fabric 1.21.11 整合包聊天兼容

- 修复 No Chat Reports 与 Chat Heads 同时启用时物品分享卡变成普通消息。原版放行并把消息交给 HUD 时接续已配对的卡片，正文被遮盖时保留遮盖结果。AtomChat 的玩家名去掉重复的原版头像占位符，保留姓名颜色和原版聊天组件。
- 使用整合包内的相关模组和正式两仓 JAR，在隔离世界验证了雨伞卡的面板与 HUD、Fabric 消息事件装饰及遮盖、玩家名和模拟 TPA 卡。47 项测试和四连接专服回环通过。修复版已同步到平台产物和用户报告的整合包。真实插件的 TPA 操作仍待联机。 [验收记录](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-item-share/validation.md) · [部署回执](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-item-share/deployment.json)

## 2026-11-29 · Fabric 1.21.11 本机测试实例

- 完整客户端默认走原版分层。补齐消息与表情回执、转换分享卡的客户端配对，恢复公开 `AtomChatCards.shareFromClient`，并带入已发布的设置契约。实机回放以公开 API 发送钻石和绿宝石，验证表情回传并打开设置页。原场景与即时关闭边界合计 13 处固定全帧零像素差。 [画面与功能验收](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-default-layers-delivery/full-port-validation.md)
- 同一完整 AtomChat JAR 在无 AtomLib 的 Fabric 专服通过四连接回环。私聊及表情状态只送双方，第三者操作被拒绝，分享卡先于原版聊天包，无配套能力的连接只收到一条原版聊天。 [后端实测](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-default-layers-delivery/full-port-server-api/run.log)
- 两仓已交付到 D 盘平台和独立的 `1.21.11-AtomChat-Fabric` 测试实例，已读回摘要。性能调优按用户要求后置。 [部署回执](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-default-layers-delivery/full-port-deployment.json)

## 2026-11-29 · Fabric 1.21.11 默认分层候选

- 客户端省略渲染模式 JVM 参数时实测走原版分层。首次收到绿宝石就按 Escape 时，退出画面会保留图标。公屏切去设置时关闭，图集被 HUD 更新后旧页仍显示钻石。原场景及新增边界合计 13 处固定检查点与发布版 1.21.1 零像素差。 [画面与真实启动](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-default-layers-delivery/validation.md)
- 热开 p95 为 3.94–3.98 ms，参照 6.08–6.28 ms。即时关闭首帧为 11.88–14.16 ms，参照 8.93–9.16 ms。客户端与默认专服候选构建通过，各 44 项测试。两仓实测候选已核对并归档，正式 D 盘平台交付待首帧达标。 [候选回执](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-default-layers-delivery/candidate-receipt.json)

## 2026-11-29 · Fabric 1.21.11 修复后复测

- 两条接法的 10 个固定检查点都和发布版 1.21.1 全帧零像素差，包括 HUD、暗化、原版补全、模糊、关闭的钻石图标和 GUI 缩放。另测了副手钻石的快捷栏遮挡。慢点集中在 1.21.11 移植的模糊状态保护和物品准备，分别改用窄范围状态保护和静态原版物品纹理复用。 [复测记录](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-render-comparison/retake.md)
- 1.21.11 选用原版分层作为后续方向。热开整帧 p95 4.91–5.16 ms，参照 7.53–7.69 ms。分层冷首帧 154.76–170.50 ms，参照 162.85–174.26 ms。比较 JAR 保留两路参数，启动分层用 `-Datomchat.renderComparison=layers`。双仓测试通过并交付同批 JAR，覆盖范围限隔离的 1.21.11 Fabric 场景。 [配套安装包](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-render-comparison/retake-delivery.json)

## 2026-11-29 · Fabric 1.21.11 首轮聊天渲染对比

- `platforms/1.21.11-fabric` 接入本地客户端比较构建，使用 `-PatomlibComparisonJar=<同版本 AtomLib JAR>`。同一个比较包可用 `-Datomchat.renderComparison=tail` 或 `layers` 启动。44 项构建测试通过，比较包使用已通过回环验证的专服源码。
- 以发布版 1.21.1 为参照，在隔离世界跑通 HUD、原版命令补全、模糊、钻石分享卡、开关过渡和 GUI 缩放。保留原始截图，再用相同底图固定画面输入。两种接法的热态帧耗均高于参照，渲染方案待定。 [实测对比](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-render-comparison/comparison.md) · [构建日志](D:/AtomChat-Backups/2026-11-29-fabric-1.21.11-render-comparison/workspace-client-build.log)

## 2026-11-28 · Fabric 1.21.11 移植检查点

按 1.21.11 → 26.1.2 → 26.2 → 26.3 推进。新平台代码从发布提交 `f100dbe6` 开本地分支 `codex/fabric-1.21.11`，入口是 `platforms/1.21.11-fabric`。目标表已登记四个 Fabric 版本。每一站需要 AtomChat 和同版本 AtomLib 的可安装 JAR、协议验证和客户端验收。

- 专服候选用 Java 21、Fabric Loader 0.20.1 与 Fabric API 0.141.6+1.21.11 构建。44 项测试通过。实装候选的隔离专服只装 Fabric API 和 AtomChat，四个回环连接中，私聊原版包、回执、反应快照仅到双方，第三个连接即便持有消息 ID 也无法反应。公屏位置卡片在声明能力的连接先于原版聊天包，无能力连接只收到一条原版聊天。 [构建日志](D:/AtomChat-Backups/2026-11-28-fabric-1.21.11/server/build-delivery.log) · [四连接实测](D:/AtomChat-Backups/2026-11-28-fabric-1.21.11/server/verified-delivery.log)
- 原版 ACK 校验仍在原处。服务端把随后要执行的聊天任务与 Fabric 卡片意图放进同一包队列，再沿原版验签、过滤和广播路径执行。本地 RSA 签名及正文篡改两项用例通过。Mojang 认证会话、在线 secure profile、实服过滤和 signed command 尚未实测。 [签名测试](D:/AtomChat-Backups/2026-11-28-fabric-1.21.11/server/TEST-com.atom.chat.net.SignedShareTest.xml)
- 首轮客户端编译探针确认旧物品渲染、模糊、输入事件和字体接缝仍需移植。专服候选面向回环及专服验证，客户端入口和调试命令随客户端移植接回。 [客户端编译探针](D:/AtomChat-Backups/2026-11-28-fabric-1.21.11/client-compile-probe.log)
- 本地专服 JAR 位于 D 盘平台交付目录。正常构建工作流已接入独立候选构建，发行矩阵保持原有三个正式目标，远程 CI 尚未运行。 [专服候选](D:/AtomChat-Main/platforms/1.21.11-fabric/build/atomlib-consumer/libs/atomchat-Fabric-1.21.11-server-candidate-v1.0.0-Preview.jar)

## 2026-11-28 · 1.0.0-Preview 收尾

- Fabric、Forge、NeoForge 客户端要求同端 AtomLib 0.8.0 或更新版本。Fabric 保留客户端启动校验，Forge 与 NeoForge 用各自加载器的客户端必需依赖声明。候选三端本地试装均使用完整 0.8.0
- CCB 22:00 的用户测试确认加载 AtomChat 1.0.0-Preview 与 AtomLib 0.8.0。重复设置转场的面板绘制 P95 为 8.34 ms，最高 13.07 ms。首次聊天转场出现 348.59 ms 绘制，整帧探针最高 517.09 ms。该会话没有同负载对照，用户主观感受接近上一版
- 保留外观预设行布局复用、异步点击诊断和 OpenGL 查询复用。现场长帧仍作为后续性能问题跟踪，本轮按用户决定结束性能排查
- [本版发布页](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v1.0.0-Preview) · [配套 AtomLib 0.8.0](https://github.com/NoWordz/AtomLib-Mod/releases/tag/v0.8.0)

## 2026-11-28 · CCB 长帧复现与诊断优化

- 完整隔离 CCB 逐帧记录确认点击诊断同步写入卡住渲染线程，并在切页中捕获已完成 GL 查询的删除和 Skija 提交长帧。三端已把点击及反馈诊断挪到后台，GPU 计时复用已读的查询对象
- 2560×1600 实机回放的快速切设置最长帧从 37.195 降到 24.679 ms。现场 712 ms 尖峰的原生提交原因仍待确认，继续保持 `main` 和正式实例原状态
- 三端正式构建 7,524 项通过、59 跳过，各 196 个场景通过。三个 JAR 分别交付到 D 盘对应 `libs`。 [逐帧、验收与交付](verification/2026-11-28-ccb-motion-and-main-audit.md)

## 2026-11-28 · 1.0.0-Preview 配色、渐隐与本地交付

- 构建修订 `8fad2a3c`。Windows 三端正式构建、包内资源和依赖核对通过，7,512 项通过、59 项跳过、零失败，各 196 个正式场景。三个 JAR 已分别放到 `D:/AtomChat-Main/platforms/<目标>/build/atomlib-consumer/libs/`。 [构建回执](D:/AtomChat-Backups/2026-11-28-v100-preview-followup/build-delivery.json) · [交付路径与摘要](D:/AtomChat-Backups/2026-11-28-v100-preview-followup/platform-libs-delivery.json)
- 15:43 备份并替换 CCB、Forge 主实例、NeoForge 航空学的 AtomChat 安装包。安装包与交付目录逐端读回摘要一致，配套 AtomLib 和配置读回一致。 [部署回执](D:/AtomChat-Backups/2026-11-28-v100-preview-followup/deployment/20261128-154306-550532/deployment.json)
- 调整六套不透明主题的表面对比，重选主题时生效。中英文案按项目契约省略末尾单句号。设置、聊天等滚动卡片和消息在上下视口边缘渐隐，抵达端点时恢复该端。
- 两位 GPT‑6.2‑Astra High 完成性能审计，516 的转场、空闲 HUD、消息接收与存盘均有可独立复测的候选。持续实机性能和 AtomLib 反哺按报告取证。 [审计与验收](verification/2026-11-28-v100-preview-followup.md)

## 2026-11-28 · 1.0.0-Preview 三端本地部署

- 13:26 备份并安装 Fabric 1.21.1 CCB、Forge 1.20.1 主实例、NeoForge 1.21.1 航空学。六个活动 JAR 的 SHA-256 均与已验收候选一致，原 AtomChat、AtomLib 及 AtomChat 配置已备份。AtomChat 源码为 `e586d360`，配套 AtomLib 0.7.1 图标优化源码为 `bfcca160`。三端使用原固定 AtomLib 编译输入和已配套实测的优化运行包。 [部署与回滚回执](D:/AtomChat-Backups/2026-11-27-v100-preview/regular-deployment/20261128-132627-760949/deployment.json)
- 516 原服由用户实发坐标和主手物品，面板及 HUD 每次各一张卡。临时安装已恢复旧配套。隔离验证覆盖 Paper、Youer、已有插件桥接和 Fabric 的 NCR 开关。 [分享及兼容回执](verification/2026-11-27-v100-preview-baseline.md#516-原服复测与现场问题)
- 三端候选各通过 196 个正式设置场景，常规用例共 7,497 项通过、59 项跳过、零失败。11 套内置主题已做三端双语回放，配色和材质按本轮定稿。 [三端验证记录](verification/2026-11-27-v100-preview-baseline.md#11-月-28-日补验)
- 516 重载环境仍有明显切页卡顿，需同负载分段对照。客户端另记录一次 `Connection reset`，原因待查。 [现场性能与断连记录](verification/2026-11-27-v100-preview-baseline.md#516-原服复测与现场问题)
- 已移入 Windows 回收站 112 个临时路径、20,118 个文件、约 2.20 GiB，逐项核对回收站条目。候选包、回滚备份和验收证据均通过清理后读回检查。 [清理回执](D:/AtomChat-Backups/2026-11-27-v100-preview/regular-deployment/20261128-132627-760949/cleanup.json)
- 当前为本地预览分支，公开发行另行安排。预览卡片和更多附属接口继续按正式版后计划跟进。 [扩展计划](superpowers/plans/2026-11-27-post-1.0-appearance-extensions.md)

## 2026-11-27 · 0.9.8 本地收尾

- 交付代码 `15645ecb`，分支 `codex/atomchat-v0.9.8`。三端测试实例已于 14:41 备份替换并核对 SHA-256，分别为 Fabric 1.21.1 CCB、NeoForge 1.21.1 航空学、Forge 1.20.1 主实例，均沿用各自的 AtomLib 0.7.1。本版本尚未合入或推送 main，上一份核实的公开发行是 0.9.7。 [部署回执](D:/AtomChat-Backups/2026-11-27-appearance-api/closeout/15645ecb/deployment/20261127-144135-734038/deployment.json)
- 已修复通知横幅过期后残留命中区域拦截点击。隔离客户端的真实输入和日志覆盖了横幅显示在服务端配置页、过期、退出后再点公屏卡片与设置页签的组合。 [输入诊断](D:/AtomChat-Backups/2026-11-26-v098-input-diagnostics/server-banner-red-green-comparison.txt)
- 附属气泡和头像框已接入聊天面板与 HUD，共用设置；附属未提供 HUD 气泡画法时回退内置。隐藏尚未接入绘制的附属面板轮廓和动态壁纸，兼容读取旧配置和预设，现有静态壁纸入口可用。隔离真实客户端每端 17 项外观检查通过，产物与部署包摘要相同。 [三端实机记录](D:/AtomChat-Backups/2026-11-27-appearance-api/closeout/15645ecb/real-entry.json)
- 审定提交三端各跑 `clean build frontendContractCheck --offline`，共 7,392 项通过、59 项跳过、零失败。每端 196 个原有设置场景通过。归档回执记录审定提交，JAR 内构建戳的 `git_commit` 仍为 `unknown`。 [构建与场景回执](D:/AtomChat-Backups/2026-11-27-appearance-api/closeout/15645ecb/verification.json)
- Fabric 历史性能回放未复现外观切页持续变慢，冷开仍捕获过 267.45 ms 的首个游戏循环间隔。该样本来自收尾前的 `dd142886`。以最终 `15645ecb` 包重新采集前后端性能基线属于下一轮工作。 [外观性能记录](verification/2026-11-27-appearance-phase2-performance.md)
- 已将 131 个临时路径移入 Windows 回收站，涉及 14,139 个文件、约 5.35 GiB。清理后回读验收图、测试结果、三端安装包及回滚原包，保留性能原始数据、固定 Maven 输入和复跑母本。已减去运行副本的隔离案例仍可核对原证据，重跑时重新准备客户端。 [清理回执](D:/AtomChat-Backups/2026-11-27-appearance-api/closeout/15645ecb/cleanup.json)

## 2026-11-26 · 0.9.7 正式发布

- GitHub Latest 已更新至 `v0.9.7`，标签指向 `406f4cb7f6a628e3e3a339616b0a7a5bad67053e`。附带 Fabric 1.21.1、NeoForge 1.21.1 和 Forge 1.20.1 的 AtomChat 与 AtomLib 0.7.1 配套包。六个附件的公开摘要、中英发布正文和构建戳均已核对，三端共 3,436 个 AtomChat 类与测试实例验收包逐字节一致。 [正式发行](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v0.9.7)
- 主线 CI 7 项通过，首次 NeoForge Linux 的 GLFW 初始化失败在同提交重跑后通过。三端标签构建及 Linux 测试通过。自动创建 Release 时，附件上传报错，随后从同一标签流水线的归档补齐六个附件并公开。Modrinth 与 CurseForge 未配置凭据，上传任务已跳过。 [主线构建](https://github.com/NoWordz/AtomChat-Mod/actions/runs/45647010958) · [标签构建](https://github.com/NoWordz/AtomChat-Mod/actions/runs/45647524570)
- 本版加入位置和物品分享、三档画质及教程，调整按下触发、遮罩、面板和 HUD 消息标记，修复设置语言切换。消息通知使用 Rhea 和手机震动，戳一戳和操作 Toast 使用 0.9.6 通知音，发送使用 0.9.6 发送音。三端各 196 个设置场景已回放验证，定稿音效的三端 228 项定向测试通过。 [发布说明](../RELEASE_NOTES.md#v097) · [兼容验证](verification/2026-11-24-v097-compatibility.md)
- 可选 TrChat 2.5.2 桥接提供只读频道。跨服权限、撤权及密钥不一致时的拒投通过两个隔离后端验证。新桥接的 Youer 实机以及 Forge、NeoForge 频道界面的实机操作仍待覆盖。真实 No Chat Reports 转换在 Fabric 实机验证。 [桥接指南](TRCHAT_CHANNEL_BRIDGE.md)
- 42 个临时项目已送入 Windows 回收站，含 7,120 个文件和可从 `34299d29` 重建的 0.3.2 对照工作树。保留发布产物、构建依赖、回滚备份和在用 Git 仓库。

## 2026-11-24 · 0.9.6 正式发布

- GitHub Latest 已更新至 `v0.9.6`，标签指向 `f550c4ebb2268b744a00c144bb722341d83da0c5`。双语正文与仓库版本段一致，六个公开JAR均已下载并核对公开摘要；三端共3053个AtomChat类与本地实机验收包逐字节一致，配套AtomLib0.7.1摘要与固定输入一致。 [公开发布](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v0.9.6) · [发布核验](D:/AtomChat-Backups/2026-11-24-v096-release/release-verification.json)
- 主分支Build 7/7、正式Release 11/11通过，包含Windows严格构建与Linux真实OpenGL测试。商店步骤因未配置Modrinth/CurseForge凭据而跳过，不能把作业成功当作已上架商店。 [主线CI](https://github.com/NoWordz/AtomChat-Mod/actions/runs/45351581802) · [发布CI](https://github.com/NoWordz/AtomChat-Mod/actions/runs/45351581986)
- 用户确认本轮实测正常，授权提交、推送与正式发布0.9.6。Modern UI 下正文、名字和数字全变方框的回归已修复并获现场确认，未损坏聊天记录。 [字体回归与验证](verification/2026-11-24-v096-font-regression.md)
- 本版包括 HUD 按 GUI 缩放避让原版快捷栏、单行省略，紧凑单尖气泡四状态普通圆弧，富文本名字和字体、原版消息标记与撤回同步，以及原始消息500条容量和绘制分配优化。CLASSIC/ROUND造型保持原样；移动或加宽快捷栏模组、阿拉伯/希伯来双向排版不在本版范围。 [需求与验收](verification/2026-11-23-v096-progress.md)
- 本地验收依据为11月24日13:32核对的三端严格构建结果：6,980项测试含56项既有跳过，6,924项实际通过、零失败/错误，各196个正式设置场景；19项字体定向回归全部通过。独立审查及旧实现失败、新实现通过的证据保留。后续发布只调整测试的语言资源设置和验收文档，未改变已验收的行为代码。 [冻结证据](D:/AtomChat-Backups/2026-11-24-v096-font-hotfix/verification.json)
- 13:31/13:34三端修复包已部署，CCB `62b6ae65a444`、Forge主实例 `bbd900eb29f7`、NeoForge航空学 `becc1c0287c1`，均配原AtomLib0.7.1。 [部署回执](D:/AtomChat-Backups/2026-11-24-v096-font-hotfix/deployment-readback.json)
- 图片上传故障仅完成静态归因，未取得故障服现场证据；Modern UI 私有字体集合的特殊图标仍未完整适配。游戏帧时及未单列的资源包/Shift/原版Tag专项不以自动化绿灯冒充实测。正式0.9.6已由既有CI生成并公开。
- 首次发布CI的Linux字体首帧用例失败，已在本地Mesa/Xvfb复现：缺少模组语言表时，原始翻译键宽397.14，右对齐到340后把待检查的彩色字形挤出画布。用例现显式加载真实中英语言资源，保留首帧着色和两帧像素一致断言；修后Linux实际运行通过。NeoForge另一次GLFW初始化失败未在本地同层300轮复现，同提交对应CI作业重跑已通过，未跳过OpenGL测试或修改产品字体实现。
- 本轮176个临时路径最初被迁入归档；用户明确要求回收站后，已将这批7123文件、约814MiB送入Windows回收站并核对条目。两个子代理工作树已由应用归档移除，固定Maven输入与正式产物保留。 [回收站回执](D:/AtomChat-Backups/2026-11-24-v096-release/cleanup/recycle-receipt.json)

## 2026-11-23 · 0.9.5 正式发布

- GitHub Latest 已更新至 `v0.9.5`，标签指向 `9bbd098d3f3aa4241211bedea210bd7cb9f931e5`。双语发布说明和 6 个公开附件均已核对。三份 AtomChat 附件的构建戳指向发布提交，关键渲染与兼容类同本地验收包一致，三份 AtomLib 附件的摘要与固定输入一致。 [公开发布](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v0.9.5) · [发布回执](D:/AtomChat-Backups/2026-11-22-v095-release/release-verification.json)
- 主分支构建 7/7、标签发布流水线 11/11 通过，覆盖 Windows 和 Linux 的 Fabric、Forge、NeoForge。仓库未配置商店发布凭据，Modrinth 和 CurseForge 上传步骤跳过。 [主分支 CI](https://github.com/NoWordz/AtomChat-Mod/actions/runs/45044799139) · [标签发布 CI](https://github.com/NoWordz/AtomChat-Mod/actions/runs/45045842561)

- 最终版恢复上下栏 0.9.3 双层软阴影，设置页与底导航的选中、悬停胶囊统一采用普通圆弧并随全局圆角调节，发送按钮保留连续曲率。最终包离屏核对了栏角、两态胶囊与阴影。 [外观对照](D:/AtomChat-Backups/2026-11-22-v095-chrome-followup/chrome-unified-final.png)
- 本地三端 `clean build frontendContractCheck verifyAtomLibInput` 通过，各 196 个设置场景，合计 6,801 项测试中 54 项跳过、零失败。11 月 22 日 23:46 安装与读回完成。Fabric CCB `ba9046a0436e`、Forge 1.20.1-main `2a5bc2d39e41`、NeoForge 航空学 `0d8d2566433f`。 [构建记录](D:/AtomChat-Backups/2026-11-22-v095-chrome-followup/verification.json) · [部署回执](D:/AtomChat-Backups/2026-11-22-v095-chrome-followup/deployment-readback.json)
- GitHub Actions 此前在下载 AtomLib 0.7.1 构建输入时返回 404。下载地址改为 AtomChat 配套构建输入附件，ZIP 和三端配套 JAR 沿用已验收的内容摘要。
- NeoForge 的 Linux 验证随后发现 Gradle 配置缓存无法读取任务执行阶段的依赖范围。依赖声明任务改为捕获配置阶段确定的版本和范围。配置缓存冷跑、重用均已通过，产物内的版本和范围保持一致。
- 清理和回读 191 个测试目录、83 个生成的日志及缓存文件和 2 个临时解包目录。 [清理回执](D:/AtomChat-Backups/2026-11-22-v095-release/cleanup/summary.json)

## 2026-11-22 · 0.9.5 恢复上下栏的 0.9.3 半径

- 21:53 的 CCB 截图显示，上一版圆弧上下栏仍使用连续曲率时期的半径限幅。用当时的实装包和相同配置复测，上栏和下栏半径分别从 `18.24 / 19.90` 恢复到 0.9.3 的 `24.87 / 27.98` 界面单位。恢复滑块到 25 时的栏位半径上限，极窄栏以短边的一半为上限。 [圆角对照](D:/AtomChat-Backups/2026-11-22-v095-bar-radius/bar-corners-093-095-fixed.png)
- 三端通过 `clean build frontendContractCheck verifyAtomLibInput`，各 196 个正式设置场景，合计 6,792 项测试中 54 项跳过、零失败。最终 Fabric 包按截图档位和滑块 30 档离屏比对 0.9.3 半径。 [构建记录](D:/AtomChat-Backups/2026-11-22-v095-bar-radius/verification.json) · [产物实测](D:/AtomChat-Backups/2026-11-22-v095-bar-radius/package-geometry.log)
- 22:41 完成三端测试实例替换与读回。Fabric CCB `231b278340e0`、Forge 1.20.1-main `f1baf140d363`、NeoForge 航空学 `ec7a14bc2a12`。 [部署回执](D:/AtomChat-Backups/2026-11-22-v095-bar-radius/deployment-readback.json)

## 2026-11-22 · 0.9.5 首次改回圆弧

- 面板上栏、导航底栏、输入栏、服务器配置底栏和设置页签采用普通圆弧。发送按钮、底栏的选中胶囊和其余连续曲率部件沿用原形状。轮廓的抗锯齿、描边、阴影、点阵和模糊同时匹配。 [设置原尺寸对照](D:/AtomChat-Backups/2026-11-22-v095-final/settings-history-1x.png)
- 三端 `clean build frontendContractCheck verifyAtomLibInput` 全部通过。各端 196 个正式设置场景中 140 张像素发生预期变化，状态、观测和音效一致。全量 6,792 项中 54 项跳过、零失败。审定 `77d93a52f274c23eefa9d18bc6988d158efe7dc5`。 [验证记录](D:/AtomChat-Backups/2026-11-22-v095-final/verification.json)
- 21:45 三个本地测试实例已安装并读回。Fabric CCB `30624b8beb5f`、Forge 1.20.1-main `c58ff34cd7c9`、NeoForge 航空学 `186c582db78e`。旧包和配置已备份，配套 AtomLib 0.7.1。 [部署回执](D:/AtomChat-Backups/2026-11-22-v095-final/deployment-readback.json)

## 2026-11-22 · 0.9.5 圆角与聊天 HUD 修正版（20:48 基线）

- 连续圆角的 45° 切入加深约 8.6%，沿用原延伸长度和栏位。次级胶囊背景最低不透明度降至 70%，更高自定义值按原值使用。 [设置页原尺寸对照](D:/AtomChat-Backups/2026-11-22-v095-followup/settings-history-1x.png)
- 滚动玩家菜单及图片边缘改为局部覆盖。GPU 测得连续裁切与圆形图片的候选边缘误差分别为 0.89 与 1.07，图标覆盖保持一致。最低测试半径和未投影回放仍有覆盖残差。 [量测与参考](D:/AtomChat-Backups/2026-11-22-v095-followup/aa-edge-results.json)
- 旧 Forge 包的 Yoga DLL 报错在目前三端未复现。三端的实装 20:01 包、原生库及真实加载器已分别核对。NeoForge 隔离复现了 Gnetum 缓存帧缓冲导致的原版 HUD 回退。修复把聊天层放回主帧缓冲，开关面板及原版输入验证通过。心自安然的原服务器未连接。 [三端 Yoga](D:/AtomChat-Backups/2026-11-22-v095-followup/yoga/verification.json) · [HUD 逐帧记录](D:/AtomChat-Backups/2026-11-22-v095-followup/hud/trial-frame-counts.json)
- 三端正式源码与各 196 个场景通过。全量 6,786 项中 54 项跳过、零失败。审定 `71c3158238af9aae39fcedd1c078cdfab2394812`。 [构建核验](D:/AtomChat-Backups/2026-11-22-v095-followup/verification.json)
- 20:48 部署到 Fabric CCB `89b413d7dd8c`、Forge 1.20.1-main `62b4c8010ed8` 和 NeoForge 航空学 `afd095b5415a`。旧包和配置已备份，新包逐端读回。 [部署回执](D:/AtomChat-Backups/2026-11-22-v095-followup/deployment-readback.json)

## 2026-11-22 · 0.9.5 恢复 0.9.4 圆角并保留抗锯齿（20:01 基线）

- 用户撤回 0.9.5 的圆角形状、半径映射与上下栏间距修改。以上皆回到已验收的 0.9.4 `f167a31a`，0.9.5 只保留局部抗锯齿升级。沿原有 Skija 曲线取像素覆盖，保留设置胶囊、线框图标、形状填充和描边、局部裁切、聊天气泡及 OpenGL 模糊遮罩的抗锯齿。 [原尺寸离屏对照](D:/AtomChat-Backups/2026-11-22-v095-aa-only/settings-history-1x.png)
- 关闭本轮 Skija 局部抗锯齿时，Fabric 的 196 个设置样本与 0.9.4 的参考逐像素一致。开启后，三端的设置回放彼此逐像素一致，场景观测和音效与旧参考一致。三端执行 `clean build frontendContractCheck verifyAtomLibInput`，6,786 项中 54 项跳过，零失败。正式审定 `20d9ff6a97fd0175dcf7ec68ac48a6ba4d5dc594`。 [离屏对照记录](D:/AtomChat-Backups/2026-11-22-v095-aa-only/settings-parity.json) · [构建回执](D:/AtomChat-Backups/2026-11-22-v095-aa-only/verification.json)
- 20:01 三端部署并读回。Fabric CCB `7c3a2a8e263c`、Forge 1.20.1-main `c5899494bc71`、NeoForge 航空学 `be4079ec2cff`。旧包与配置均已备份，原 AtomLib 0.7.1 继续配对。测试实例未启动。 [部署回执](D:/AtomChat-Backups/2026-11-22-v095-aa-only/deployment-readback.json)

## 2026-11-22 · 0.9.5 圆润连续曲率修正版（已替换）

- 连续圆角采用 2.5 次幂轮廓。短边空间有限时，同一曲线按实际尺寸拟合。Skija 矢量、局部覆盖和通知模糊遮罩沿用对应轮廓。 [原倍率轮廓对照](D:/AtomChat-Backups/2026-11-22-v095-rounder-continuous/continuous-corners-1x.png)
- 三端重跑 `clean build frontendContractCheck verifyAtomLibInput`，6,801 项测试中 56 项跳过，零失败。各端通过 196 个正式设置场景。Fabric 两项 OpenGL 专项另跑通过。审定为 `112f433a73b4ced1950f1f9c700e540f12bdafa9`。 [三端构建记录](D:/AtomChat-Backups/2026-11-22-v095-rounder-continuous/verification.json) · [Fabric OpenGL 结果](D:/AtomChat-Backups/2026-11-22-v095-rounder-continuous/gpu-straight-results.xml)
- 19:12 三个测试实例的活动包已通过读回。Fabric CCB `9a33b92c9015`、Forge 1.20.1-main `8529b9b78dc0`、NeoForge 航空学 `9e67f6354016`。旧包和配置备份已核对，原 AtomLib 0.7.1 继续配对。主实例未启动。 [三端部署回执](D:/AtomChat-Backups/2026-11-22-v095-rounder-continuous/deployment-readback.json)

## 2026-11-22 · 0.9.5 首轮包已部署到三个测试实例

- 设置胶囊默认使用局部像素覆盖 AA。上下栏和托管保存栏的面板侧圆角从面板轮廓向内推导，直边留白统一。导航、教程和输入借用态使用同一栏面轮廓。面板通知横幅与列表共用起点。 [原尺寸 CCB 对照](D:/AtomChat-Backups/2026-11-22-v095-rendering/ccb-chrome-1x.png)
- 三端配 AtomLib 0.7.1 重新执行严格构建及设置契约，各回放 196 个样本。全量 6,786 项含 56 跳过，零失败。三端隔离实机进入世界并打开面板和设置。最终 Fabric 包在隔离 CCB 上做 AA 开关四轮对照。 [验证与帧时](handoff/2026-11-22-v095-rendering.md#生产实现与三端部署)
- 14:24 安装到 `1.21.1-CCB`、`1.20.1-main` 和 `Mechanomania-航空学`，AtomChat 指纹分别以 `1171ba329aeb`、`bda692a73109`、`52053a367825` 开头。三端配对 0.7.1，活动包和备份都已独立回读。 [部署回读](D:/AtomChat-Backups/2026-11-22-v095-rendering/deployment-readback.json)

## 2026-11-22 · 0.9.5 图形首轮复测

- 从 `f167a31a` 开始 0.9.5 开发。隐藏 OpenGL 同位置、同配置半径的设置胶囊对照中，普通圆弧、原生连续曲线、局部 AA 连续曲线的覆盖误差均值分别为 2.51、17.89、1.76。局部 AA 已加入隔离原生测试。隔离 CCB 选中稳态的两对 p50 方向不同，当前包采用原生 Skija AA。 [复测与原图](handoff/2026-11-22-v095-rendering.md#095-首轮复测)
- 上下栏与圆弧面板的轮廓不等距。圆角设置为 29 时，上栏到面板外轮廓的 45° 间距约 9.7 逻辑像素，同布局普通圆弧约 13.3。面板侧角可沿内轮廓作同心圆弧。 [轮廓示意](D:/AtomChat-Backups/2026-11-22-v095-kickoff/header-gap.png)
- 本轮用归档 AtomLib 0.7.1 重跑三端 Windows 严格构建和设置契约，6,777 项含 56 项跳过，零失败。三端各 3 项局部覆盖测试通过。CCB 当前安装为已验收的 0.9.4。 [本轮验证](D:/AtomChat-Backups/2026-11-22-v095-kickoff/verification.json)

## 2026-11-22 · 0.9.4 功能验收完成

- 用户确认本轮功能正常。当前版本仍为 0.9.4，下一版 0.9.5 聚焦图形问题追踪和抗锯齿升级。接手顺序、对照方法和归档入口见 [0.9.5 图形交接](handoff/2026-11-22-v095-rendering.md)。
- 本轮收口包括面板材质和点阵、关于页横向组件列表、聊天与 HUD 的重复消息计数、性能模式及胶囊圆角修复。交付包默认开启 Skija 抗锯齿，局部覆盖率试验另有归档。
- Fabric、Forge 和 NeoForge 配 AtomLib 0.7.1 已完成 Windows 严格构建。每端设置契约 v3 回放 196 个场景样本，合计 6,768 项测试，56 项跳过，零失败。11:24 安装的 CCB 包 `f5937b43105f` 与隔离实机对照包字节一致。
- 本轮交付到源码主线，公开发行仍为 0.9.2。GitHub Actions 需要可下载的 AtomLib 0.7.1 固定构建输入及对应的已审契约修订。本地已验证输入、安装回执和实机样本见交接。

## 2026-11-21 · 0.9.4 开发候选

- 面板的上下栏、卡片、消息组件和面板浮层采用短软轮廓影。聊天 HUD 恢复旧版单层接触影。透明附件保留干净边缘。
- 发送按钮共用上下栏的细高光、暗边和短接触影，窄布局的绘制、hover、ripple 与点击使用同一个布局矩形。已确认的 30 项更新为 Tabler 路径。
- 三端执行 `test build verifyAtomLibInput`，共 6680 项含 56 跳过，零失败。短浮层收尾由 NeoForge 全量覆盖，Fabric 与 Forge 各补跑 141 项，零失败。Fabric 的 NVIDIA 隐藏 OpenGL 像素测试实际执行。目标矩阵、裸值和 JAR 结构通过，164 张历史参考图按原字节恢复。 [构建和测试清单](C:/Users/NIUQU/.codex/worktrees/atomchat-v093/AtomChat-Main/build/v094/artifacts.json)
- 01:21 已将 Fabric 候选 `733e704f` 安装到 `1.21.1-CCB`，配 AtomLib 0.7.0 `f106089b`。独立核对活动包、CRC 和四份备份，部署前后 752 个其他 mod／配置文件的大小和时间戳一致。开发构建跳过两项正式设置契约任务。 [部署回执](D:/AtomChat-Backups/2026-11-21-v094-ccb/20261121-012157-443811/deployment.json)
- RTX 5060 Laptop 上的隔离 CCB 全整合包已用固定超平坦场景对照 `437a610a` 和 `733e704f`。两轮交替顺序下空聊天 p50 改善 0.20–0.30 ms，文字变化 −0.024 至 +0.053 ms，图片 p50 增加 0.072–0.262 ms，图片 p95 方向不一致。史料约 80–83 FPS 未在该场景重现。 [配对数据](C:/Users/NIUQU/.codex/worktrees/atomchat-v093/AtomChat-Main/build/v094/performance/historical-093/paired-deltas.json) · [实机面板](C:/Users/NIUQU/.codex/worktrees/atomchat-v093/AtomChat-Main/build/v094/native-visual/CCB-candidate/text.png)
- 图片页另以同一候选做两轮反序开关，单独切换每帧 5 处图片轮廓影。共采 24,391 帧，关影的相邻段 p50 变化中位数为 −0.009／−0.023 ms，单段有升有降。部署包保留完整阴影。 [阴影单变量数据](C:/Users/NIUQU/.codex/worktrees/atomchat-v093/AtomChat-Main/build/v094/performance/historical-093/README.md#图片外轮廓影单变量)
- 用户实机验收通过，认可本轮阴影档位。低帧现象无法复现，按用户决定结束本轮掉帧排查。Skija 清晰度审计已确认静止外框的内外缘相位不一致，并通过双候选包核对 SVG 抗锯齿。下一步优先试外框双边对齐的原生 AA 描边。 [清晰度审计](audits/2026-11-21-v094-skija-clarity.md)
- 已实现面板试验包的内外直边设备像素对齐，底板、裁切和预模糊采集共用宽度，圆角仍采用 AA。三端专项各 30 项通过。隔离 CCB 试跑 `943263ca`，同进程四对 p50 中位差约 0 ms，末两对约 ±0.012 ms。气泡、上下栏、头像和新版图标均已抓部件 1:1 单变量图。全局连续曲率路径试样同页代价约 +0.54–0.69 ms，已保留独立对照。 [实机截图与开销](audits/2026-11-21-v094-skija-clarity.md#外框试做与-ccb-实机对照)
- 14:16 连续曲率与清晰度候选 `ea121f9b` 已备份装入 CCB。三端已经构建；全量 6,687 项含 56 跳过，5 项测试夹具问题修正后专项复测全过。隔离 CCB 一组对照中，文字 p50 +0.950 ms、图片 +0.213 ms、关面板 +0.314／+0.546 ms，静态图片内取样一致。 [实机对照和数据](audits/2026-11-21-v094-skija-clarity.md#连续曲率构建候选) · [部署回执](D:/AtomChat-Backups/2026-11-21-v094-continuous-ccb/20261121-141614-920684/deployment.json)
- 15:04 将阴影降耗候选 `3d541f82` 备份装入 CCB。静止且对齐的面板复用设备像素尺寸的阴影覆盖，保留连续曲率和抗锯齿。最终包隔离 CCB 同进程 A/B 共 9,953 帧，文字 p50 减少 0.29–0.41 ms，图片减少 0.34–0.82 ms，图片内容取样一致。三端全量加专项合并 6,693 项含 56 跳过，零未解决失败，三端均完成开发构建。 [稳态审计](audits/2026-11-21-v094-skija-clarity.md#连续曲率的稳态帧耗时) · [部署回执](D:/AtomChat-Backups/2026-11-21-v094-shadow-ccb/20261121-150458-326560/deployment.json)
- 18:12 将点阵优化包 `bf40ad1f` 备份装入 CCB。同配置对照连续曲率前包，文字 p50 从 3.302 到 2.672 ms，图片从 2.869 到 2.567 ms。面板点带使用设备像素 A8，折叠标题用静止回放矩阵对齐列方向，1.25× 实机确认两处标题命中。三端构建与受影响复测通过。 [点阵实机核对](audits/2026-11-21-v094-skija-clarity.md#点阵降耗与像素对齐) · [部署回执](D:/AtomChat-Backups/2026-11-21-v094-dots-ccb/20261121-181204-166273/deployment.json)

- 20:25 已备份部署 AtomChat `ffb7f18b` 和 AtomLib 0.7.1 `f36d5596`。连续线宽、旧隐私和屏蔽图形、30 px 上限、两处文字软影及性能模式即时切页已进入候选。三端配同一版本的最终 AtomLib 通过构建与实机。NeoForge 原版 0.9.2 与当前包均可进历史设置，Forge 同时验证 Yoga DLL 的真实加载。最终同场景 29,810 帧，文字／图片 p50 增加 0.135／0.086 ms，设置增加 0.597 ms。性能模式的页签首帧偏离从 10/10 到 0/10。 [图像与帧时](audits/2026-11-21-v094-clarity-motion-compatibility.md) · [部署回执](D:/AtomChat-Backups/2026-11-21-v094-followup-ccb/20261121-202546-968412/deployment.json)

## 2026-11-20 · 0.9.3 开发候选

- 加入固定头栏内容淡出淡入、时钟设备像素对齐、消息模板新手教程。模组列表沿用原简介，统一署名、鸣谢和仓库链接。
- 三端构建输入换用公开 AtomLib 0.7.0。模组本身采用该库下限，有对应的兼容检查和客户端提示。
- Fabric 模糊程序在资源重载时释放，隐藏 GL 复测 20 次。贴纸目录延后扫描，缩略图读取有上限。Emoji 选择器前两屏在开启模组时后台预热。
- Windows 隔离 Fabric 客户端采集冷开、热切、长历史滚动、贴纸和 GIF HUD。WSL 单独验证 AtomLib 0.7.0 空缓存启动、离线重启及软件渲染。 [性能审计](audits/2026-11-20-v093-render-performance.md)
- AtomChat 0.9.2 发布包内的设置配置只与 AtomLib 0.6.0 配对。0.9.3 已准备与 AtomLib 0.7.0 配对的第 2 版设置契约，三端候选源码验证通过。420 张场景样本与原参考的像素和交互观测一致。正式分发待审定。
- 14:36 将 Fabric 开发候选安装到 `1.21.1-CCB`，沿用已安装的 AtomLib 0.7.0。旧包和两份配置已备份，安装包 SHA-256 以 `b4c2b1a1` 开头，已独立回读。 [部署回执](D:/AtomChat-Backups/2026-11-20-v093-ccb/20261120-143629-879296/deployment.json)
- CCB 实机反馈。用户报告卡片比面板模糊设得更高时反而更清晰，以及聊天 HUD 胶囊可读性问题，要求 HUD 补单行引用胶囊。用户确认其他验收项无问题。
- 实机反馈收尾加入共享 Kawase 强度、面板与 HUD 通用的次级胶囊底色下限、单行 HUD 引用和完整第三方署名。Windows x64 的系统文件选择器通过独立父窗口探针，用户也确认 CCB 全屏操作通过。
- 16:06 收尾候选安装到 `1.21.1-CCB`。AtomChat SHA-256 以 `b0d1d729` 开头，沿用 AtomLib 0.7.0。三端共 6605 项测试，46 项跳过，零失败，部署及备份均独立回读。 [部署回执](D:/AtomChat-Backups/2026-11-20-v093-ccb/20261120-160635-969205-closeout/deployment.json)
- 后续反馈修复两处：返回底部按钮恢复 0.8.0 之前的右下边距，阴影仍使用自己的绘制留白。HUD 通知同帧共用一次 GLSL 背景模糊，逐卡按实际位移、缩放和透明度合成，保留帧缓冲 alpha。面板通知的逐卡裁切和淡出通过离屏像素检查。
- 16:47 将 `e474320a` 安装到 `1.21.1-CCB`，已回读新包和备份。三端专项共 317 项，5 项可选 GPU 用例跳过，零失败。Fabric 隐藏 OpenGL 加测了三卡间隙、圆角、淡出和混合状态恢复。新包完整游戏画面待重启试用。 [部署回执](D:/AtomChat-Backups/2026-11-20-v093-ccb/20261120-164709-147181-banner-and-jump/deployment.json)
- 聊天 HUD 追加轻软阴影试用，气泡、胶囊、图片和头像复用外轮廓阴影，名字与引用的静态光栅结果在淡出和 GIF 播放期间复用。快捷图标和键位一起缓存，并跟随游戏 HUD 的缩放和平移。暂停和背包保留快捷提示，原版聊天输入和 F1 延续原有处理。
- 17:16 将 `b4a56a0f` 安装到 `1.21.1-CCB`，已回读新包和备份。三端各 40 项专项，各跳过两项可选基准和预览，零失败。Fabric 已单独运行基准并产出亮暗背景预览。暂停、背包和真实 Ok Zoomer 交互仍待 CCB 试用。 [性能审计](audits/2026-11-20-v093-render-performance.md#聊天-hud-阴影与游戏坐标) · [部署回执](D:/AtomChat-Backups/2026-11-20-v093-ccb/20261120-171613-661968-hud-shadows-and-zoom/deployment.json)
- 用户实机验收 HUD 阴影、暂停和背包显示以及 Ok Zoomer 缩放，确认 HUD 阴影转正，并报告游戏中可能掉几十帧。面板的名字、头像、气泡、引用、时间、系统消息、图片和加载更多按钮开始试用缓存软阴影。透明 PNG 和带透明帧的 GIF 在面板与 HUD 省略图片外框阴影。
- 关于页「诊断与维护」加入默认关闭的性能模式。开启时跳过模糊、软阴影、装饰动效，受控选项显示关闭或 0% 并锁定。关闭即恢复保存值，图片、头像和 GIF 正常显示。
- HUD 静态内容切换为同上下文的有界 GPU 缓存，隐藏 OpenGL 冷静态图片绘制提交 p95 由 5.503 降为 2.265 ms。同步等待尾部波动较大。220 条面板混合列表的软件光栅滚动 p95 为标准 5.639 ms、性能模式 0.949 ms。完整 CCB 帧率待实机对照。
- 22:13 将 `c75c8d7a` 安装到 `1.21.1-CCB` 并回读 JAR、备份及 752 个其余 mod 和配置文件。三端全量 6651 项含 56 跳过，单跑 6 项隐藏 GL 与透明图测试，零失败。三端设置设计 v2 候选检查已通过，420 个现有场景零像素和观测差异，正式审定待批。 [部署回执](D:/AtomChat-Backups/2026-11-20-v093-ccb/20261120-221303-762415-performance-mode-and-transparent-images/deployment.json)
- 视觉复核将面板与 HUD 消息改为卡片和上下栏阴影体系下的轻双层。玩家名恢复单层且按主题选取强度。HUD 跟随紧凑分组设置，原组首离场后补回最早可见消息的头像和名字。浅色填充从不透明描边的外缘退入半个描边宽度，修复圆角亮边。
- HUD 缓存按目标物理像素相位生成，缩放和滑动改为直绘。2.5× 同坐标字形对照通过原生栅格和隐藏 OpenGL，整套 CCB 的实际锐度与帧率待用户复验。Tabler Outline 的 58 个通用操作图标提供同屏对照，实装待选。
- 23:28 已将 `437a610a` 安装到 `1.21.1-CCB`。三端常规 6666 项含 56 跳过，零失败。已独立回读活动 JAR、4 份备份及 752 个其他文件。本轮为开发构建，正式前端契约检查仍待审定。 [部署回执](D:/AtomChat-Backups/2026-11-20-v093-ccb/20261120-232827-799452-visual-followup/deployment.json)
- 后续实机反馈记录在当前候选。浅色主题下，系统胶囊的背景阴影比蓝色聊天气泡更明显。用户观察到面板稳态约 80 FPS，待同设置分项采样。已保存截图、逐项图标选择依据、三端候选和原始验证记录。 [本地证据归档](D:/AtomChat-Backups/2026-11-20-v093-ccb/checkpoint-and-next-round/archive.json)
- MuoniumPlayer IRC 合作分工待双方确认，0.9.3 的计划以本体体验与依赖验收为主。下一阶段 1.0.0-preview 优先做配置升级与实服聊天兼容。

## 2026-11-20 · 0.9.2 已发布

- **实机**。用户验收通过时，`1.21.1-CCB` 使用 Minecraft 1.21.1、Fabric Loader 0.18.2、AtomLib 0.7.0、Windows x64。该 AtomChat JAR SHA-256 为 `d57d68eaa51d2766d8b356e34af998a8e5399ae7b498831969999104e2ab9dcb`。
- **本版**。设置重分类、独立配色页、卡片模糊、带头像与 GIF 的聊天 HUD、全屏新年烟花和七张原有壁纸微调已收口。HUD 气泡与快捷图标间距由 21 降至 6 个 GUI 像素。 [双语更新说明](../RELEASE_NOTES.md#v092)
- **三端检查**。11 月 20 日的最终候选构建和 HUD 专项，Fabric、Forge、NeoForge 各通过 20 项、跳过 1 项可选基准，零失败。本轮重查三个 JAR 的版本、资源与客户端依赖，目标矩阵和裸值检查也通过。
- **UI 契约**。在 `main` 的 `d41d4b24` 更新三端审定配置。以验收版重采历史与托管页各场景，每端 140 个离屏样本零容差通过。Windows 严格分发检查与 Linux 构建测试均通过。 [构建 CI](https://github.com/NoWordz/AtomChat-Mod/actions/runs/44666257046)
- **发布**。`v0.9.2` 从同一提交发布为 GitHub 最新正式版，包含三端 AtomChat 和对应的 AtomLib 0.6.0。商店发布任务跳过缺少凭据的上传。 [GitHub Release](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v0.9.2) · [发布 CI](https://github.com/NoWordz/AtomChat-Mod/actions/runs/44667469550)
- **验证范围**。早期 Fabric 候选按原路线复测，外观设置首帧在卡片模糊 0% 和 300% 时分别为 11.36 ms 和 11.64 ms，随后各观测到一帧超出 16.67 ms。Forge 和 NeoForge 的本轮证据为本地测试和产物检查。 [功能验证](verification/2026-11-19-v092-functional-verification.md) · [切页实测](verification/2026-11-19-v092-navigation-frame-times.md)

## 2026-11-18 AtomChat 0.9.1 候选收口

- 根版本统一为 0.9.1，使用归档的 AtomLib 0.6.0 候选输入。
- 发送者组件的点击范围可以包含冒号，冒号后的括号、标点及样式保留为正文。绑定账号与实体 UUID 发生冲突时停止该条消息的身份归属。
- 复用引用和名称布局、待处理图片任务、反应投影和移动点阵缓冲。页面录制离屏测量未支持调整转场合成。 [性能探针与范围](verification/2026-11-18-v091-performance-probes.md)
- 守卫与模板收口。服务端预览和客户端配置共用字段及冲突规则，模板保留正文和富文本，缺独立身份显示「身份未知」。私聊和回显需要独立身份依据，回显还要能关联唯一待确认发送。TrChat 与 Velocity＋Youer 的组件夹具在矩阵中各有一节。 [组件夹具与历史样本](verification/2026-11-18-v091-message-matrix.md)
- 独审发现项已修正并复核。最终 `test assemble verifyAtomLibInput` 三端通过，Fabric 2148 项含 14 跳过，Forge、NeoForge 各 2131 项含 12 跳过，零失败。三份 0.9.1 JAR 的元数据、依赖、内容断言、CRC 与复制后 SHA-256 已核对。 本地构建和校验归档位于 `D:/AtomChat-Backups/2026-11-18-atomchat-v091/closeout/`。
- 目标矩阵和裸值扫描通过。TrChat 和 Velocity＋Youer 已做组件夹具回放，两套插件/代理实服测试留待后续。
- 15:45–15:46，用户在 NeoForge 航空学实例的单人世界实测。装饰名保留金色称号，公屏回包只有一个气泡，服务端模板保存后正确拆分服标和正文。无身份的系统消息显示「身份未知」及占位头像。 [实机与夹具记录](verification/2026-11-18-v091-message-matrix.md#neoforge-单人实测)
- AtomLib 性能分支 `codex/atomlib-performance` 的 `5e91ab1` 完成第 7 节十项源码联审并修复旧票据重复转交导致已持有资源被关闭的问题。已有性能机制沿用，长期原生内存与整帧对照待测。库主线 `d7145ea` 保留前端契约检查点和既有工作区改动。双向反哺迁移留到下一轮。
- AtomChat 源码推送目标为 `origin/main`。公开构建需要未发布的 0.6.0 候选输入，本轮以本地构建与安装记录为候选验证。
- 2026-11-18 15:14 完成三实例本地部署。`1.20.1-main`、`1.21.1-CCB`、`Mechanomania-航空学` 均配对 AtomChat 0.9.1 和同加载器 AtomLib 0.6.0 候选。旧 AtomChat 和旧库均已备份，独立回读核对唯一活动副本和新旧 SHA-256，其他 mods/config 文件分别 1624、743、825 个在部署时未变化。 [备份与部署回执](D:/AtomChat-Backups/2026-11-18-atomchat-v091/20261118-151326-7650) · [分环境实测步骤](verification/2026-11-18-v091-message-matrix.md#实服回归步骤)

## 2026-11-18 AtomLib 前端契约锁试点检查点，未完成

本轮随 AtomLib 收口保存，停止继续实施；不替代下方 0.9.1 消息兼容主线，也不改变此前用户对原设置页外观、交互和音效的认可。

- 本地构建输入改为未发布的 AtomLib 0.6.0 候选，三端摘要及获取工具已接线；无公开下载地址，构建需显式提供候选 Maven 输入。
- 设置历史页与托管页的选定路由接入 Yoga 行布局。托管开关适配与时钟接缝已有集成测试，但严格组件尚未由真实页面路由调用；完整两页契约、输入／音效及生产检查门未完成。
- 沿用对应候选的三端 Lib 构建、消费者及像素／组件验证，不冒充本轮重跑、整个 AtomChat 新包验收或实机听感。没有据此重建并部署 AtomChat 游戏包。
- 本次只提交前端契约锁试点文件；头像、图像、ReactionChips、性能实验及其他原有 WIP 保留，不纳入此提交。没有推送、发布、部署或启停游戏。

续作依据位于 AtomLib 仓库 docs/verification/2026-11-18-frontend-contract-lock-delivery-checkpoint.md；本机候选及记录归档 D:/AtomLib-Backups/2026-11-18-fcl-closeout/。用户重新授权后先完成实际页面生产接入，不用已通过的小场景替代完整试点。

## 2026-11-17 用户已验收UI；0.9.0消息兼容主线仍未完成

> 用户要求本轮提交收口，**下一版目标改为0.9.1**；当前已验证测试包身份仍为0.8.0。接手先读[本轮交接与0.9.1待办](handoff/2026-11-17-v091-next.md)，区分UI已验收、识别基础已实现与插件90%/陌生跨服身份头像未完成。临时build证据提交后移入回收站，完整最终候选另存交接中所列本地归档。

- 用户明确“ui这一块我验收过了”，按用户验收记录关闭本轮UI观感事项；不据此推断所有性能、IME或联网场景通过。
- 当前源码确有结构/组件身份优先、冲突终止、UNKNOWN翻译键、确认格式学习、按服持久化、私聊/稳定气泡回显与服务端下发模板，非仅实现界面。核心实现记录见[识别实现](verification/2026-11-16-v090-implementation.md)。
- 尚未完成代表性插件/发行版本/场景分母及自动识别≥90%验收；未有实际TrChat/Paper/Youer/NCR组合回归。跨服首次陌生在线/离线玩家完整识别及正确头像仍非已通过项；纯文本且无资料的陌生玩家仍可能不能归为玩家消息，学习层依赖已确认Seen资料，不能解决首次缺数据。手工/服务端配置模板补救不能计入自动成绩。
- Paper/Youer配套插件原已明确延期，不列为本版漏交。下一步回到自动识别主线，先明确目标版本/场景及关键路径客户端可见事实，再补实现与验证；不能以UI或单测总数替代生态兼容通过率。

## 历史：2026-11-17 实机否决后，按当前设置前端共用实现重做

> 新候选已整批实现、完成首轮主审三项修正并冻结待复审；用户明确“部署”后，三端测试实例已安装并独立回读。当前设置与服务端共用实际组几何/折叠/卡片/stagger/chip/hover，三端宿主补齐完整tab生命周期与固定区输入；普通键不读剪贴板，长文本自适应1至4行后内滚。首轮意见已补普通滑条/颜色原高度、server按词折行、tab/内部返回方向。三项修正后曾以Fabric2097/Forge2080/Neo2080完成首轮部署并回读；16:37追加服务端点击音效后，最新完整build为Fabric2098（跳12）、Forge/Neo各2081（跳10），0失败/错误，并以批次`20261117-163726`重新部署回读。不把旧261/253/253或窄筛选XML冒充最终总数。并排图和动态帧为同候选软件离屏production链，未冒充实机。证据`build/v090-shared-frontend/`，[实施记录](verification/2026-11-17-shared-settings-frontend-implementation.md)。Lib/版号不变，未起停游戏。

- 12:46候选被用户实机否决：服务端所有输入卡顿、卡片间距、分组折叠/tab缺退出、消息格式内文偏移、旧预览与实际渲染条件不同。此前限定静态审查不能支持整体前端通过，已撤回该结论。
- 16:37追加服务端点击音效修正：tab实际切换、内部返回/“完成”、托管总开关和模板启用开关各补一次`BUTTON` cue；文本/数字输入仍静音。三端受影响类7/7，完整build Fabric2098（跳12）、Forge/Neo各2081（跳10），0失败/错误。次要胶囊经复核使用`cardCutout`与`onAccent(surface)`派生，未新增固定颜色。批次`20261117-163726`已备份旧包及配置并部署，独立回读通过；其他mods/config仍1625/744/817。实际游戏内音效未试听，主代理尚未复审。
- 用户已批准共用当前设置真实布局/折叠/出入场/hover/press/ripple/滚动；设置页只调整紧凑数值框和框外单位。长文本自适应1至4行，之后框内滚动；原草图只保留信息结构。
- 同一唯一实施代理继续重做，主代理不并行生产改码。用户后续明确部署；旧包和各自2个AtomChat配置已备份，新包SHA与最终候选一致，其他mods/config文件数1625/744/817保持不变。未起停游戏、未升级Lib/版本。输入剪贴板热路径、32高多行框首行中心偏5单位、宿主bodyVariant不跟踪服务端tab均已静态取证，性能需测量后定论。
- 首轮主审三项P2已修正：非历史数字滑条/颜色恢复额外`SETTINGS_VALUE_BAND`并以真实测量回归；server行使用已有`wrapWords`且测量/绘制同源，280/420中英`MiB`与英文词完整；server tab索引和内部编辑/返回接同一composite，补0→2→0、2→1及内部返回动态帧。主代理尚未复审通过，实机未验收。
- 部署批次`20261117-160428`：Forge1.20.1-main SHA `9cc911125ce1…`、Fabric1.21.1-CCB `274f5f33faf6…`、NeoForge航空学 `a34e79f9c760…`；旧包及2个AtomChat配置备份在`D:/AtomChat-Backups/2026-11-17-v090-shared-frontend/20261117-160428/`。独立进程回读唯一AtomChat/CRC/SHA/1625/744/817受保护文件均通过。
- [实机否决及新边界](verification/2026-11-17-server-config-rejection.md) · [重做计划](superpowers/plans/2026-11-17-server-config-shared-frontend.md)

## 历史：2026-11-17 12:46 逐页纠偏已复审、展示原生图并部署测试

- 主代理已核对资源、常用语列表/单编、模板列表/字段/预览与窄浅状态，限定增量未见阻断；重新核对归档134/129/129专项、三包SHA/CRC及JAR断言。业务测试沿用12:37最终记录，未新跑游戏。
- 用户最新“没问题就部署”条件授权后，先展示本轮原生图再部署Forge1.20.1-main、Fabric1.21.1-CCB、Neo航空学。CCB原无AtomChat为补装；其他两端旧包已备份。独立进程核对三包、备份及1625/744/817个其他mods/config不变；Lib未改，0.8.0版号不变，需重启客户端加载。证据见[逐页复审和部署](verification/2026-11-17-v090-list-editor-review.md)。

## 历史：2026-11-17 常用语与模板逐页纠偏候选，待独审及用户看图确认，未部署

- 已按认可草图修正标题区新增、文字编辑、语义垃圾桶/排序、单编计数、字段实测流排、样例/结果独立卡和预览状态层级；未为已撤回的红X“消失”判断改绘制管线。
- 三端相关test build Fabric134/Forge129/Neo129全部通过；每端137张原生图，新56张分段均为280/420宽、820高面板真实滚动。证据 `build/v090-list-editor-review/`；[逐页对照记录](verification/2026-11-17-v090-list-editor-review.md)。
- 必须主代理复审后先展示原生图、待用户确认才部署，本轮未部署。只读所见Forge/Neo仍00:02旧包，CCB暂无匹配AC文件，未擅自补装。实机及消息身份/90%等原限制保留。

## 历史：2026-11-17 服务端资源与列表视觉纠偏候选，未部署

- 主代理撤回上一批资源/列表视觉通过判断。本轮恢复资源根页命名缩略、直接导入/预览/移除与独立常用语卡片；列表操作改用设置行紧凑原语，移除显示危险色，协议/事务未改。
- 相关 test build：Fabric132、Forge127、Neo127，全0失败/错误/跳过；每端89张原生图。新候选在 `build/v090-visual-correction/`，上一批00:02部署继续保留；主代理复审放行后才部署。[本轮记录](verification/2026-11-17-v090-server-config-visual-correction.md)。

## 历史：2026-11-17 00:02 服务端配置第二轮候选已部署测试

- 已实施托管/资源包/消息模板、现有设置族群与轻底细边输入、总草稿、常用语管理、表情包预览/导入/删除、真实模板预览与按服下发、保存后在线同步/重试。
- 三端完整 test build 通过；最后界面/模型专项各92项0失败、0错误、0跳过后重新构建。完整批次 Fabric2072（12跳过）、Forge/Neo各2055（10跳过）；GPU/GL/性能等跳过不计通过。
- 已备份并原子替换三个授权测试实例，另进程回读通过；其他mods/config分别1625/744/817文件不变。版本仍0.8.0，AtomLib未动；航空学仍0.3.1-shadowcache，正在运行的游戏需重启加载。
- [实施与验证记录](verification/2026-11-16-v090-server-config-revision.md)。独审交由主代理后续集中执行；未启动游戏/提交/推送/发版。原孪生台账仍33未归类/8陈旧，日志出口31处范围外遗留未扩修；真实90%及缺资料的首次陌生离线身份/皮肤未验收。

> 20:06 实机反馈：服务端配置页的卡片动效、图标分组栏、说明、输入框及保存区未达到现有设置页族群要求；常用语流程和资源归属需重做，服务端模板尚未实现。第二轮[族群审计与 grill](verification/2026-11-16-v090-server-config-family-audit.md)已完成并更新方案；当前安装包未再改变，修订尚未实施。

## 2026-11-16：0.9.0 兼容与服务端配置页开发候选

消息接收已收敛为结构/身份依据优先，加入冲突结果、按服确认学习、皮肤属性保存和稳定气泡回显校正；命令直达的服务端配置页已融入现有面板，使用共同草稿、固定保存与原聊天返回。原 CPU/GPU 实验 WIP 保留，没有接管或回退。

实现、检查范围、独审修正与未满足项见 [本轮记录](verification/2026-11-16-v090-implementation.md)。尚无真实故障服，不能报告自动兼容率达到 90%；冷启动跨服离线玩家缺少身份/皮肤资料的关键要求仍未满足。版本号仍 0.8.0；19:57 经用户明确要求已备份部署三个测试实例，独立回读通过，未启动游戏、提交或发布。航空学保留旧 AtomLib 0.3.1-shadowcache，运行组合待实机确认。


> 2026-11-16：用户决定终止 CPU/GPU 消息缓存实验。活动源码已定向恢复 0.8.0 原 GPU 路径，保留通用反应悬停修复、用户调研及实验档案；未部署。原实验记录为历史，回退前备份位于 `D:/AtomChat-Backups/before-revert-experiments-20261116-152452/`。回退后的验证结果以本次交付报告为准。


回退后验证：2026-11-16 三端各执行 `test` 定向用例及 `assemble`，Fabric 13 项、Forge 4 项、NeoForge 4 项，均 0 失败/跳过；不是全量测试。`verify_targets.py`、`gen_seams.py --check`、`bare_scan.py` 与 `git diff --check` 通过。独立复核确认生产 GPU 路径回归基线；24 张历史证据图片相对基线存在像素差异，来源未确定，按回退前原样保留。CCB 安装包未改变，历史实验部署状态不等于源码状态。

2026-11-16 临时清理：CPU 三轮实验、GPU 生命周期探针、旧 0.7.0 探针及两批 2026-11-13 验证构建目录、4 个 CPU 日志移入回收站；原内容 1,589 文件共 453,202,743 字节，逐文件 SHA-256 与 ZIP CRC 校验的副本及清单位于 `D:/AtomChat-Backups/temporary-cleanup-20261116-153229/`。Fabric 旧 JVM 崩溃日志另复制验哈希后移入回收站。历史文档指向上述 `build/` 路径时，请从该 ZIP 按同路径取回。实验档案、部署备份、离线依赖和本轮三端构建结果保留。

## 历史：2026-11-16 0.8.1 GPU 缓存候选（已撤下）

- Fabric 聊天页已接入可选稳定正文纹理缓存；默认仍为 GPU，旧 Lib 不具备所需生命周期接口时回退 GPU。AtomLib 本地新增桥关闭前监听，确保先清理 Picture 和纹理再关闭 context；独立版本候选尚未安装或发布。
- 工作区与 CPU 实验档案保留，局部撤下 CPU 路径后未整仓回退。短文本走 GPU 直画，六行及以上的稳定正文才尝试缓存，裁剪边缘及运动期间直画。混合消息五场景三轮复测中，静止提交中位数均小幅下降、停滚 p95 均下降，但连续滚动 p95 三轮略高；动态表现尚不能确认达标，未部署或扩迁。当前源码相关 Fabric 回归 32 项全过，孪生差异报告 32 未归类/2 陈旧未过；此前三端全量测试/构建与 JAR 属于改动前版本。详见 [缓存验证](verification/2026-11-16-v081-gpu-cache.md)。未启动游戏。

## 历史：2026-11-15 0.8.1 GPU 基线

- 当前实验工作区已完整归档并校验；CPU 专用路径定向撤下，调研、历史证据和已验收 GPU 功能保留。旧 CPU 配置运行时迁移 GPU；`GPU_CACHED` 未实现，当前警告并回退 GPU。
- Fabric GPU 基线包已构建；专项与隐藏 GL 探针通过。固定聊天列表的离屏数据及范围、已恢复的九张历史点阵图、孪生 21 未归类/2 陈旧等限制详见 [基线验证](verification/2026-11-15-v081-gpu-baseline.md)。
- 同桥 GPU 图片经 600 帧、invalidate 和 FBO resize 的探针通过。正常退出顺序已有字节码依据，但 AtomLib 无桥关闭前观察者，直接关闭/替换桥时的纹理释放契约未证明；尚未实现聊天缓存或实机 A/B。未启动游戏或部署。

## 历史：2026-11-15 0.8.1 GPU 消息缓存方案

- 用户全量 CPU_RETAINED 实测：面板静止帧率能触顶，但操作和动画会使帧率骤降；停止继续全量 CPU 迁移。原 GPU 稳态帧率仍不理想，具体瓶颈尚待分段测量，不能仅凭现象归因。
- 三问确认：保留 Skija GPU 桥，首个小样选聊天页；稳定内容 GPU 纹理缓存、滚动/入场复用、动态局部直画。目标为静止明显提速、操作至少保持原 GPU 流畅度，保留画质与动画。
- 根 `gradle.properties` 已升为 `0.8.1`；本轮仅版本和方案文档，未实现 GPU 缓存、未构建或部署。CCB 仍安装下述 0.8.0 CPU_RETAINED 实验包，未改变其配置。
- 上一轮代码本轮先保留；实施时先备份当前未提交工作区，再定向撤下 CPU 专用路径，从 GPU 行为基线接入新缓存。不整仓回退，不删除用户调研与已验收功能；历史 CPU 包和证据保留归档。
- [实施方案、缓存契约、阶段与验收](superpowers/plans/2026-11-15-v081-gpu-message-cache.md)。以下 CPU 部署与自动化数据为历史，不能替代此次用户实测结论。
- 本轮版本继承与文档自查通过；targets 首次因上轮新增测试未同步接缝而失败，重新生成接缝文档（甲146/乙103）后通过。未运行 Java 测试/构建，历史孪生失败状态未作为已修复。

## 2026-11-15 22:36 全自绘CPU版本实验已部署CCB

- 用户确认第二轮HUD流畅，授权全体CPU继续对比；CCB现为 `CPU_RETAINED`，版本先检查再预画，静态命中跳过painter/Picture录制/序列化/光栅化/上传。无面板仍走小HUD；其他自绘界面已接CPU，MC合成和共同GPU效果保留，代码默认仍GPU。
- `CPU`别名指向新方案；第一轮算法仅 `CPU_LEGACY`显式可选。GPU和CPU_SAMPLE均可配置重启对照，main未合并实验。
- 三端完整test/build2039/2014/2014，0失败/错误，各10旧skip；最后Fabric-only动态模型增量12专项+build通过。独审6个P2已逐项修复并限定复核，唯一代理关闭；原有/实验孪生报告仍71未归类/5陈旧，未通过。
- 600帧真实设置＋空层painter1次/上传1次、无Skija GPU桥；最后CPU提交p50 .129ms/p95 .282ms，冷帧114.7ms/max18.2ms，非游戏FPS且不代表全场景。
- 22:36仅CCB备份部署SHA1a8a05d9…，CPU_RETAINED；第二轮包/配置备份 `D:/AtomChat-Backups/2026-11-15-cpu-retained-all/20261115-223628`。独立回读通过，Lib和其他76顶层mods/其他配置值不变，未起游戏/提交/推送/发布。
- [实现、失败/跳过/限制及实机步骤](verification/2026-11-15-cpu-retained-all.md)、[证据与回执](evidence/2026-11-15-cpu-retained-all/)。以下第二轮为历史。

## 2026-11-15 21:10 第二轮小样已部署，GPU 主线保留

- CCB选择 `CPU_SAMPLE`，仅快捷键HUD与设置首页四卡片使用版本先行CPU素材缓存／MC合成；外壳、导航与其他界面继续GPU，默认配置仍GPU。未启动游戏，尚无实际FPS或兼容胜负结论，暂不扩迁移。
- 受控CPU提交p50：HUD GPU0.203→小样0.075ms，设置页0.210→0.050ms；静止零新增预画／页合成／上传，冷帧另列。三端完整test/build Fabric2031、Forge／Neo各2009，0失败／错误，各10旧skip；预算预检修正后9专项+build通过，独审唯一P2已解决。
- 原GPU包与配置备份 `D:/AtomChat-Backups/2026-11-15-cpu-samples-v2/20261115-211045`；实验SHA70c670f4…，独立回读通过，Lib和其他76个顶层mod文件不变。未提交／推送／发布。跨端孪生报告仍有既有和本轮Fabric实验差异，未通过，不能宣称可合并主线。
- [范围、计时、失败／跳过与实机步骤](verification/2026-11-15-cpu-samples-v2.md)、[部署与审查证据](evidence/2026-11-15-cpu-samples-v2/)。以下20:08及19:53为历史。

## 2026-11-15 20:08 CPU 实验实机否决，CCB 恢复 GPU

- 用户反馈 CPU 实验严重卡顿，未开面板也卡；当前 AtomChat 继续采用原 GPU 方案。20:08 已从部署前备份恢复验收过的 Fabric 0.8.0 原包，SHA `34352728204d1a13c1caefd75eb0c9dd3f5d40f2d9640e307543fdf3fec821f6`，独立回读通过；只剩一个 AtomChat JAR，Lib／76 个其他顶层模组文件及其他配置值不变。未启动游戏复测恢复效果。
- 实验源码与包保留，不再作为当前使用版本；本轮未改生产代码或运行构建。用户日志显示稳态 HUD 总耗时中位约4.5ms，5400帧缓存全命中且零重建／上传，录制／序列化／比较路径仍平均1.92ms/帧。这证明实验实现存在常驻额外成本，不能泛化为CPU预画必然更慢。
- [实机反馈与源码对照](verification/2026-11-15-cpu-ui-experiment.md)、[恢复回执](evidence/2026-11-15-cpu-ui-experiment/restore-gpu.json)。以下19:53为历史部署记录。

## 2026-11-15 CPU 预画实验版（Fabric／CCB）

- 实验分支 `codex/cpu-ui-experiment`，基线 `720d20d5`；保留0.8.0正式号，未提交／推送／公开发布实验版。GPU／CPU同包启动配置切换，重启生效。
- 全自绘UI走CPU图层缓存和MC合成；共同GL模糊保留，全屏特效及通知局部高斯交给MC。不降低物理分辨率／动画频率，输入及立即关屏行为保留；实机效果待用户确认。
- 三端本批全量test/build：Fabric2026、Forge／Neo各2007，0失败／错误、各10既有跳过；最后仅Fabric修正后的29专项+build全绿。集中独审及受影响增量复核无剩余确定P1/P2；没有游戏FPS胜负结论。
- 19:53仅CCB备份部署实验包并独立回读，配置设为CPU，其他配置及76个其他顶层mod文件不变，Lib0.4.0保留。备份 `D:/AtomChat-Backups/2026-11-15-cpu-experiment/20261115-195304`；未启动游戏。
- [切换、范围及验证](verification/2026-11-15-cpu-ui-experiment.md)、[部署与独审证据](evidence/2026-11-15-cpu-ui-experiment/)。用户原调研不动，24张测试重画历史图已归档并恢复原字节。

## 2026-11-15 0.8.0 GitHub 正式版已发布

- [AtomChat 0.8.0](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v0.8.0)已公开并标为Latest，标签 `v0.8.0` 指向已验收提交 `1267625a`；没有移动标签。GitHub正文为对应双语版本说明，反应同步须两端升级。
- 6份公开JAR已下载回读：三端AC0.8.0与配套Lib0.4.0，GitHub SHA-256/长度/ZIP CRC均一致；AC版本、clean构建戳及Mixin引用类正确，Lib与锁定依赖一致。
- [发布工作流](https://github.com/NoWordz/AtomChat-Mod/actions/runs/43700002313)首轮Neo字体全局计数用例一次失败，仅重跑失败任务后构建与创建Release通过。没有跳过测试，也未宣称已修复该计数用例的Cleaner时序问题。
- 第二次尝试最终全部任务success；三端商店任务日志均确认两家上传SKIPPED，商店未上架。完整工作流与上传状态已入发布证据。
- 仓库无商店密钥，本地无对应token，Modrinth项目为UNSET；商店上传未完成，不能将商店任务的构建成功视为上架。
- [发布验证](verification/2026-11-15-v080-release.md)、[附件回读](evidence/2026-11-15-v080-release/release-readback.json)。原UI调研文档仍保留在提交之外，实例及AtomLib源码未改。

## 2026-11-15 0.8.0 验收通过

- 用户已验收当前候选，授权提交、推送、更新状态及将本轮临时文件移入回收站。功能范围包括独立消息反应、Toast/FAB、主题材质、固定设置标题栏、缩小 HUD、精确撤销公共限宽及关闭即恢复控制。
- 沿用下述三端测试、独审、产物与部署记录；本轮只整理交付。用户验收不等于已测得整帧 FPS 收益，整体性能主因和历史偶发输入/薄暮锁定/白屏问题仍保留原结论。
- 当前开发版本 0.8.0；本次提交推送不包含打标签或公开发布。原有 UI 调研文档继续保留在提交之外。
- 主体提交 `2a51e7ee` 已推送 `origin/main`；[构建 CI](https://github.com/NoWordz/AtomChat-Mod/actions/runs/43699168087)矩阵与三端 test/build、构建戳及产物检查全部成功。
- 33 个临时目标共95文件（8,834,398字节）归档逐项校验后已用 Windows 回收站 API 移入回收站；备份 `D:/AtomChat-Backups/2026-11-15-v080-accepted/20261115-172621/temporary-evidence.zip`。最终JAR、AtomLib离线输入/依赖、部署备份、旧产物保留。记录见 `docs/evidence/2026-11-15-v080-accepted/`，旧 build/v080-followup 路径内容可从归档找回。

## 2026-11-15 15:25 0.8.0 实机反馈候选已部署

- 九轮 grill 已确认：HUD 全档缩小约20%；撤销公共限宽、保留设置方卡上限；仅开合/HUD改为240/180ms无回弹，切页手感保留；关闭立即交还键盘/鼠标，剩余画面由非交互HUD退场；新配置/动画重置默认SLIDE，保留已保存选择。
- 联合检查 AC 调用与 AtomLib 桥；点阵批量提交在 CPU/GPU 受控对照中保持原像素，组件 CPU 中位数约改善5–6%。新增HUD独立CPU桶与关闭捕获JFR。没有证据将CCB整体掉帧单独归给AC或Lib，不宣称游戏FPS已提升。
- 本轮完整 test/build：Fabric2010、Forge1995、Neo1996，零失败各10skip；后计数增量的三端最终专项各70项零失败/错误/跳过并build通过。独审与限定复核无确认P1/P2，targets/seams146/90、最新JAR/资源/bare425/diff通过。
- 15:25 仅AC三实例备份部署并独立回读，AtomLib及配置不改；安装SHA前缀 Forge `1a3fa4d5bda8` / Fabric `34352728204d` / Neo `e6618fda62a1`。备份 `D:/AtomChat-Backups/2026-11-15-v080-followup/20261115-152516/`，其他217/435/239文件元数据不变。
- 未启动游戏、commit/push/release。main仍bb1448c2，包含前轮0.8.0和本轮WIP；用户UI调研文档保留，24张测试重绘历史PNG归档并恢复原字节。CCB即时控制/退场资源/5×观感与整帧A/B仍待实机。
- [验证与部署](verification/2026-11-15-v080-followup.md)、[性能报告](audits/2026-11-15-v080-render-performance.md)、[独审](audits/2026-11-15-v080-followup-review.md)。

## 2026-11-15 13:23 0.8.0 开发候选已部署

- 重复消息的反应改为独立服务端编号，延迟回调、权威回声和多目标私聊保持绑定；v2 可选频道需要两端更新。
- 修正 Toast/FAB 阴影边界、长文排版与 FAB 上沿材质；宽面板的栏位/内容居中限宽，设置方卡有上限；玻璃预设卡片透明并提高低对比配色，已保存自定义主题不自动重套。
- 设置 tab 栏固定，仅内容参与切换动画；HUD 为纯白三孔气泡+实际键名，跟随原版 GUI scale、F1 隐藏、开合互补动效，并补图标/文字柔影。
- 集中独审 1P1/3P2 已修正，限定复核通过；Forge/Neo 各1984全量0失败9skip，Fabric1998项仅探针解码失败，修正后85专项0失败1测量skip。最后审查修正后 Forge40/Fabric29/Neo40专项及三端build全绿，无skip；JAR/资源/targets/bare425/diff通过。额外日志格式扫描29项均为既有，本轮新增0。
- 13:23 仅 AtomChat 三实例备份部署、独立回读通过，AtomLib不变；其他217/435/239文件name/size/mtime不变。备份 `D:/AtomChat-Backups/2026-11-15-v080/20261115-132324`，安装SHA前缀Forge aa2e5b9fd836 / Fabric b23b8f684b95 / Neo bf3ef34ff1cd。
- main仍bb1448c2，本轮未提交/推送/发布。未启动Minecraft；新网络Mixin启动、真实多人联机、原版GUI缩放/F1和整合包观感待实机确认。第三方绕过标准广播需单独接入，不能以文本推断身份。
- [验证与部署](verification/2026-11-15-v080.md)、[审查](audits/2026-11-15-v080-review.md)、[原生预览及回执](evidence/2026-11-15-v080/)。用户原有UI调研文档保留未跟踪，21张重跑历史图已归档并恢复原字节，16份旧构建产物留在build/v080/previous-artifacts。

## 2026-11-14 23:19 0.7.1 验收通过，已推送，CI 全绿

- 用户已明确验收通过，授权提交、推送、临时文件移入回收站及 README/项目状态更新。上述验收不等于已复现并解决所有历史多人服偶发问题。
- README 已整理安装入口、功能与通知说明、布局和配置表格，移除过时的主题数量、固定第三方保留时长和冲突的平台支持描述。
- 沿用21:56交付前的集中独审和测试；本轮先完成文档收口，随后修正CI暴露的确认框换行缺陷。最终本地Fabric14项专项+build、Forge/Neo各1967项全量+build通过（各9跳过），未把此前结果冒充新跑。
- 两批共93个临时文件（4,932,323字节）先归档校验再移入Windows回收站；最终JAR、AtomLib构建输入、截图及长期验证记录保留。测试重新生成的15张历史PNG已另行归档，并恢复提交中的原始证据字节。无关UI调研文档保留未提交。
- `b0514f60`（0.7.1主体及README）、`4a3395f1`（确认框修复）已推送 `origin/main`（`NoWordz/AtomChat-Mod`），此前已验收的 `20df2ab8` 一并推送。未打标签、创建Release或发布商店。
- [最终CI](https://github.com/NoWordz/AtomChat-Mod/actions/runs/43608399703)全部通过：矩阵与三端测试/构建、干净构建戳和产物内容检查均成功，三份AC+AtomLib配对产物已上传。这里只证明CI产物与默认测试，不扩大为所有整合包实机验收。
- 确认框修复包已备份同步三个测试实例并独立回读，未改AtomLib或配置。记录见[CI修复部署](evidence/2026-11-14-v071-audit-fixes/verification/ci-fix-deployment.json)与[回读](evidence/2026-11-14-v071-audit-fixes/verification/ci-fix-readback.json)。

### CI 跟进

- `b0514f60` 已推送，连同此前已验收的 `20df2ab8`；[首次CI](https://github.com/NoWordz/AtomChat-Mod/actions/runs/43606084185)矩阵通过，三端各4项确认框渲染测试失败，已进入实际测试，与上一轮软件源DNS失败不同。
- 根因是 `ConfirmationText.wrap` 为平衡单字中文末行而修改渲染器返回的不可变列表；Linux字体度量触发该分支。现在只复制为可变列表再调整，仍保留共享缓存的只读契约。
- 新增按实际字宽构造的回归，在Windows也先得到相同 `UnsupportedOperationException`，再修复通过；同时验证缓存内容未变，不跳过原失败用例。局部自审确认其他换行消费者只读，不扩大改渲染器缓存契约。
- Forge首次单独选择UI测试未初始化原版注册表；补选另一个初始化用例仍未改变实际执行顺序，因此改跑完整套件，通过后才推送。两次局部夹具失败没有当作产品修复失败或测试通过。
- [本地增量/全量范围](evidence/2026-11-14-v071-audit-fixes/verification/ci-fix-local-tests.json)、[首次失败回执](evidence/2026-11-14-v071-audit-fixes/verification/ci-first-run.json)、[最终成功回执](evidence/2026-11-14-v071-audit-fixes/verification/ci-final-run.json)、[首批回收](evidence/2026-11-14-v071-audit-fixes/verification/cleanup.json)、[CI临时文件回收](evidence/2026-11-14-v071-audit-fixes/verification/ci-cleanup.json)。

## 2026-11-14 21:56 审计建议落实并部署

- 已落实上传连接/原草稿隔离、取消与队列/分片限额、失败与容量反馈，主题暖绘制不查磁盘、未变配置不重写、后台有界历史和图片缓存维护。
- 集中独审3项P2均修正；随后只复核受影响边界，最后补齐文件检查前固定epoch、客户端线程原子准入，限定范围无未解决P1/P2。
- 三端完整test/build为Fabric1978/Forge1963/Neo1963，0失败各9skip（7旧+2显式测量）；之后每端63项上传/历史专项+build通过且无skip。CPU/GPU显式测量通过，数据未支持额外改动画算法/画质。
- 21:56仅更新三个测试实例AtomChat，旧包备份 `D:/AtomChat-Backups/2026-11-14-v0.7.1-audit-fixes/20261114-215645-954/`，独立回读通过。AtomLib/配置未动，未启动游戏/提交发布。
- 输入失效、薄暮锁定与白屏未实机定位；已补有界debug诊断，不能把本次确定修复称为四症状共同根因。真实HTTP取消、MC整帧FPS与慢盘单文件删除延迟未验。
- [最终验证与部署](verification/2026-11-14-v071-audit-fixes.md)、[首轮审计](audits/2026-11-14-v071-performance-multiplayer.md)、[独审及限定复核](audits/2026-11-14-v071-fixes-review.md)。两个代理均已关闭。

## 2026-11-14 18:53 0.7.1 复测续作

- 描边改为柔和反光，默认黑边不再大幅提亮；原色、宽度与轮廓保持。原生默认/深/浅主题预览已检查。
- 高度上限已按窗口/界面缩放动态计算，非固定834；1080p以上设计像素上限可能相同，物理高度仍随窗口变化。新增36组缩放组合核对通过。
- 未发现现役G2曲率实现；普通RRect、模糊圆角距离场和旧cornerStyle配置迁移保留。标题点阵已走共享缓存，真实页稳定30帧无需重建；小标题Picture缓存与大面积图片缓存不混称。
- 三端串行完整test/build：Fabric1908/Forge1893/Neo1893，0失败/错误，各7旧skip；targets、JAR、资源、bare433、diff通过。前轮孪生历史台账未全绿状态保持披露。
- 已仅更新三实例AtomChat并独立回读，备份 `D:/AtomChat-Backups/2026-11-14-v0.7.1-followup/20261114-185304-507/`；未启动游戏/提交/发布。
- 用户指定gpt-6-astra high只读审计已完成：优先修上传连接/草稿生命周期及静默失败，再处理渲染热路径同步I/O；动画/模糊先测量。输入失效、薄暮锁定、白屏未定位，专项生产修复暂不实施。[审计报告](audits/2026-11-14-v071-performance-multiplayer.md)
- 详见[续作验证](verification/2026-11-14-v071-ui-regressions.md#1853-复测续作描边高度圆角与标题点阵)。

## 2026-11-14 0.7.1 UI 回归修复

- 菜单族恢复原面内明暗与柔影；设置内部 tab 接入全局可打断动画；浮窗按钮补反馈音；描边渐变、列表右影裁剪、中点文案、作者/UUID 悬停及 UUID 复制按压已实现。
- 默认面板按实际参考比例适配视口，宽高显示设计像素 px；旧布局保留，新安装/恢复调整默认才应用；宽高自动状态独立，独审发现的半屏预设高度覆盖 P2 已修复并有限复核。
- 三端串行 test build：Fabric1905/Forge1890/Neo1890，0失败/错误，各7旧skip；成品、资源、targets、bare、diff通过。额外孪生台账扫描仍有16未归类/1陈旧，未冒充全绿。
- 17:32已仅替换三实例AtomChat，旧包备份 `D:/AtomChat-Backups/2026-11-14-v0.7.1/20261114-173241-155/`，独立回读通过。未启动游戏/提交/推送/发布；实机观感及听感待复测。
- 用户第7项性能专项、第8项多人偶发无法输入/图片、薄暮锁定、白屏/不渲染明确延期，只记录。
- 详见 [0.7.1验证与部署](verification/2026-11-14-v071-ui-regressions.md)、[grill方案](superpowers/plans/2026-11-14-v071-ui-regressions.md)。

## 2026-11-14 会话收尾

- 用户已自行游戏测试，要求提交与临时文件移入回收站；15:34新报告排查停止，没有据此修改代码或补装依赖，未标记解决
- 关键审查/构建/部署记录转存 `docs/evidence/2026-11-14-editor-grill/verification/`，临时目录与私有错误包归档见 `docs/evidence/2026-11-14-session-close/archive-index.json`；仅本轮临时产物移入Windows回收站
- 生产代码与15:12–15:19通过三端测试构建的候选一致，复用已有结果；本轮targets/bare再次通过，实机验收由用户进行

## 2026-11-14 grill功能（独立复审通过，三端已备份部署）

- 现役约定：八向边框缩放、顶部独立MOVE胶囊与固定九锚点；当前页签65字段恢复；调整恢复成功按用户A方案结束编辑器；警告红图标/红确认/灰取消，教程例外强调色；图标tight bounds及Path generation缓存。
- 用户已撤回SHA/trust/hook/readonly门控。仅本轮新增实施已精确备份清除，普通回归与像素检查保留。
- 本轮三端test build全通过：Fabric1894/Forge1879/Neo1879，0失败/错误，各7既有skip；每端45个原生图标样本通过。主代理已独立复审放行，本次15:29新备份部署完成、另进程回读通过；其他217/434/239项和562源不变。CCB此前28项外部目录减少单独留档，未由本代理删除。旧12:28receipt不作新部署证据。
- 新receipt与独立回读在build/editor-grill-20261114，备份D:\AtomChat-Backups\2026-11-14-editor-grill\20261114-152929-912953；完整记录docs/verification/2026-11-14-editor-grill.md。未启动游戏/生产改动/提交发布，实机待验。


## 0.7.0 回退基线后的面板修订（2026-11-13 22:29）

- 前轮 DeepSeek / HUD 手机与新动画改动已由用户回退。本轮基于干净 `513f1942`；默认边框保留原色 #14161B、默认 4px/上限6，未恢复已删 HUD 图标或改旧动画。
- 已修 Toast 多行自适应、共用浮层软阴影、关于页调试入口说明；新增真实面板编辑器（外观 → 调整），手柄移动/改宽高、独立内容缩放、九宫格吸附与保存/取消。
- 主题预览内滚轮卡顿根因是 hover 命中循环反复触发预设磁盘路径检查，已收敛；CPU 离屏对照 64.638→5.102ms，非游戏 FPS / GPU 成绩。
- Terra medium 实施，429 退出后主代理完成集中复审和坐标/输入修正；三端1828/1813/1813零失败，各7跳过；备份换包与独立回读通过，其他mod不变。
- 未启动游戏、未提交发布；实机仍待验收。入口：[验证记录](verification/2026-11-13-panel-followup.md)。旧章节保留为历史，勿视为当前候选身份。


## v0.7.0 当前收口状态（2026-11-11 20:03 实机反馈后）

- **未通过实机验收**：用户反馈效果不好；错误包确认页面过渡调用中的原生崩溃，现场Paint指针为0。当前版本只保存为已知问题检查点，后续先查资源生命周期，再处理观感。
- 关闭后返回同一Screen的复用风险有源码依据，通知HUD编辑器返回路径是候选复现；此次具体操作链尚未证实，不标记为已修复。
- [错误包分析与接续任务](handoff/2026-11-11-v070-error-analysis.md)记录脱敏证据、性能长尾、输入/教程/动画未验收项；旧离屏测试结果不能替代本次实机反馈。
- 代码版本仍为0.7.0，推送目标origin/main；正式发布留待后续验收。桌面原始错误包与三个实例的部署备份保留。
- 收口时临时工作目录、测试日志和Python缓存移入Windows回收站；先归档证据，构建输入与最终产物不清理。归档及回收清单见交接文档的“收口与证据保留”。


## v0.7.0 教程与渲染反馈（2026-11-11 19:45，已部署待实机验收）

- 修正背景/描边圆角细缝，3逻辑px宽度已量测；聊天内两行/表情变化不再叠加导航弹簧，页面切换轻弹性保留。
- 默认配色采用已确认CCB快照（面板约70%/卡片约60%），新圆角25、描边3；已有配置不覆盖。
- 新老用户首次面板二选一教程，独立本地记录；16步目标批注、内存演示真实控件、外观自主搭配可跳过、关于页从头重播。
- 最终三端build1812/1797/1797，均0失败/错误、各7既有skip；中英文GL176帧各通过，点阵/中断/压力/产物烟测通过。源码838份冻结哈希一致。
- 已备份替换原三实例，AtomLib和其他mod不变；备份 `D:/AtomChat-Backups/2026-11-11-v070-20261111-194553/`。未启动游戏或提交发布。
- 完整证据：[教程、渲染与部署](verification/2026-11-11-onboarding-render-and-deployment.md)；[第三方组件比较](verification/2026-11-11-phone-components-comparison.md)。冷启动与真实游戏性能限制详见记录，不能将稳定GL数据当作游戏FPS。


## v0.7.0 实机反馈修复（2026-11-11 17:17，已重新部署）

- 壁纸完整复用主题卡片规范，新默认无壁纸；石墨预设替换为钴蓝叠面，旧图保留高清且不自动重绘。
- 底栏放缓并加入轻微弹性，恢复全页错峰及逐项绘制命中；恢复右键菜单高光、底栏点阵与原遮挡层次，运动点阵不创建缓存 Picture。
- 默认冷灰黑／石板灰透明层次、#14161B 边框；补齐三端中英语言键，面板描边只保留最后一次。
- 三端完整 build：Fabric 1795、Forge 1780、NeoForge 1780，失败／错误均0，各7个既有skip。真实GPU点阵、错峰中断及压力检查、成品断言通过；孪生原有14残差无新增。
- 原三实例已备份部署，安装哈希一致、AtomLib与其他文件不变。备份 `D:/AtomChat-Backups/2026-11-11-v070-20261111-171732/`；回执 `.work/v0.7.0-feedback/deployment-receipt.json`。
- 未启动游戏或公开发布。已有配置需主动应用默认主题才能查看新版配色，壁纸独立选择。真实游戏FPS和操作手感待用户验收。完整证据见 [反馈复核与部署](verification/2026-11-11-v070-feedback-review-and-deployment.md)。

## v0.7.0 动画、壁纸与主题专项（2026-11-11，已部署待实机验收）

- 真实页面同时入退场、连续中断，绘制与命中使用同一帧几何；输入框与底栏形变，具体设置页收拢，设置首页保留底栏。空状态图标、文字、点阵随页过渡，含旧实现复现红测与真实生产绘制绿测。
- 默认黑色 50% 不透明底保留蓝色强调；七色静态 SkSL 壁纸独立选择，后台合并生成、稳定物理尺寸适配，新预设生成／解码上限 4096；边框 0–4 逻辑像素，新默认 3，旧配置保留粗细或 0。
- 修复回底按钮、灰化会话卡片硬裁阴影，增加手机及半屏边缘软阴影并接预热；普通帧不再新增 GL 状态借用，快照只在中断溢出时按实际密度压平。
- 最终完整 build：Fabric 1780、Forge 1765、NeoForge 1765 项测试，失败／错误均 0，各 7 个既有 skip；隐藏 GL、制品断言通过，孪生既有 14 个残差无新增。
- 已备份部署三实例 v0.7.0，AtomLib 和其他文件哈希不变。备份 `D:/AtomChat-Backups/2026-11-11-v070-20261111-122827/`；回执 `.work/v0.7.0/deployment-receipt.json`。
- 未启动游戏、提交、推送或公开发布；真实整合包 FPS、连点手感、亮暗壁纸观感待用户验收。完整范围、预算降级与证据见 [复核与部署](verification/2026-11-11-v070-review-and-deployment.md)。

## PBO 冷尖峰与 About 静态层（2026-11-05，已部署待统一验收）

- 个人页首次皮肤读回改为有界 PBO + fence 异步轮询；8 个/96MB、2 秒过期、零等待读取，PENDING 不再写永久失败。隐藏 GL 正常/HD/满载/遗弃队列与状态恢复 8 项通过。
- About hero 大面积点阵改为 4x 静态 Image，8 条有界 LRU；真实隐藏 GL 同场景 p50 `0.910 -> 0.072ms`，面板样背景最大差 1/255。小区域仍走逐字节一致路径。
- 真实 GL A/B 同时确认阴影缓存稳定 key=1，但 `0.096ms` 缓存与 `0.097ms` MaskFilter 基本持平；保留 stage5 修复，不把 CPU 光栅收益误报成 GPU/FPS 收益。
- 三端最终 `build` 全绿；候选包含新 PBO 与 HaloKey class，已备份部署 AtomChat，配对 AtomLib 不变。回执 `build/muonium-followthrough-20261105/deployment-receipt.json`。未启动游戏、提交或发布。
- 完整会话、七项判定、GPU A/B 与仍未测的 AC 背景 blur GPU 成本见 [Muonium 对照落地](verification/2026-11-05-muonium-followthrough.md)。

## GPU 阴影与关于页续修（2026-11-05，已部署待实机验收）

- 修复关于页“清理图片缓存”每帧重新扫缓存目录；图片缓存大小改为 1 秒展示缓存，并由加载器写入/清理立即刷新。
- 设置页无参数翻译按资源代缓存，资源重载清空；离屏同页分配下降约 30–44%。
- AtomLib 卡片阴影改为按尺寸/圆角/blur/颜色预烘焙后贴图；60 个阴影离屏 p50 从 1.154ms 降到 0.138ms，最大像素差 1/255，入场阴影尾影回归通过。
- 干净三端源码全量测试：Forge 1654、Fabric 1669、NeoForge 1654，失败/错误均 0，各 6 个既有 skip；目标检查和三端产物断言通过。
- 已备份部署三端 AtomChat 与配对 AtomLib 0.3.1-shadowcache，回执 build/stage5-ac-20261105/deployment-receipt.json。部署前目标实例均未运行；未启动游戏、提交、推送或发布。
- 当前日志、MuoniumPlayer 对照与剩余 GPU 风险见 [GPU 阴影与关于页性能续修](verification/2026-11-05-gpu-shadow-and-about-performance.md)。

## 设置页文字密集页续修（2026-11-05，已部署待实机验收）

- 抓到设置页 `rowRect`/`rowExpansion` 的重复前缀扫描：80 行旧路径每帧做 `3,240` 次文字块测量，现由线性行几何降为 `80`；同帧 `CompactText` 也按行复用。
- `wrap`/`wrapWords` 增加有界 LRU；超过塑形缓存上限的文本不再创建每帧无法回收的原生 `TextBlob`。
- 三端隔离源码全量测试：Forge `1653`、Fabric `1668`、NeoForge `1653`，失败/错误均 `0`，各 `6` 个既有 skip；产物断言和目标检查通过。
- 已备份并部署三端新包，回执 `build/stage3-ac-20261105/deployment-receipt.json`。目标实例当时均未运行；检查中存在的另一个无关 MC 实例未被替换。未启动目标游戏、未提交、未推送、未发布。
- 用户日志、MuoniumPlayer 对照、离线基准和剩余 GPU 风险见 [设置页与文字密集页性能审计](verification/2026-11-05-settings-text-performance.md)。

## 面板切页性能续修（2026-11-05，已部署待实机验收）

- 修复 AC 重复文字塑形/二次测量、设置页同帧重复构建行模型、头像名每帧正则；保留页面入场和各卡片 alpha 图层动画。
- 三端隔离源码构建与全量测试通过：Forge 1651、Fabric 1666、NeoForge 1651，失败/错误均为 0，各 6 个既定诊断 skip；产物级检查通过。
- 已备份并部署三端 `atomchat-*-v0.5.0.jar` 新包；回执 `build/stage2-ac-20261105/deployment-receipt.json`。未启动游戏、未提交、未推送、未发布。
- 旧 JFR、分段分析与隐藏 GL A/B 证据见 [切页性能审计](verification/2026-11-05-panel-transition-performance.md)。部署后 CCB 实时窗口随切页从 panel p50/p95 `2.14/3.47ms` 到 `2.49/5.43ms`，聊天帧间隔 p50/p95 保持 `3.32/4.73ms`；max `44.20ms` 冷长尾仍在。首次 PROFILE 皮肤读回和外部 EMF/Sodium/Iris 成本仍是已知边界。

## AtomChat 0.5.0 三实例候选（2026-11-03）

`3af3412b` 已推送，0.5.0 三端已替换到 Forge 1.20.1-main、Fabric 1.21.1-CCB、NeoForge Mechanomania-航空学，继续配对各端 AtomLib 0.3.0；部署前 0.4.0 旧包与哈希记录在 `D:/AtomChat-Backups/2026-11-03-atomchat-050/20261103-172920-374156/deployment.json`。部署包来自提交前的隔离源码构建，构建戳不等同于干净提交构建。

三端离线全量测试分别 1610、1625、1610 项，各跳过 4 项，制品检查通过；未启动游戏。推送后云构建的 Linux 系统使接口预检测试先命中 Windows 平台守卫，已将 API 测试与平台测试隔离，并在 Windows JVM 模拟 Linux 属性复现和修复；Forge 云端另遇 ForgeGradle 插件解析失败。修复后的远端构建结论以 Actions 为准。

## AtomLib 0.3.0 三实例配对候选（2026-11-03）

本地 AtomChat 0.4.0 候选与 AtomLib 0.3.0 已分别部署到 Forge 1.20.1-main、Fabric 1.21.1-CCB 和 NeoForge Mechanomania-航空学。旧包及部署哈希见 `D:/AtomChat-Backups/2026-11-03-atomlib-030/20261103-170157-794/deployment.json`；Forge 之前没有可见的 AtomLib JAR，本次补装。

AtomChat 仍以公开 beta3 坐标及哈希编译，三端测试额外加载相应的本地 AtomLib 0.3.0 JAR 通过关键 API 预检；Forge、Fabric、NeoForge 全量测试分别为 1610、1625、1610，各 4 项跳过，零失败/错误；三端制品检查通过。实际游戏启动、5× 缩放、图标和 FPS 尚未验证；以上是当时的候选状态；提交与推送情况以 Git 为准。

## AtomLib 能力诊断与图片预算修复（2026-11-03，本地候选）

- 客户端仍接受任意 AtomLib 版本号；启动时额外检查一组直接使用的核心 API，缺失时给出类和成员诊断。这不是所有 API 或行为的完整兼容证明，真实客户端与专服尚未启动验证。下方 11-02 条目中“未增加完整 API 能力预检”是历史检查点；本轮增加的是限定范围预检。
- 图片缓存修复了超预算淘汰返回已关闭图像；在可准确预知最终尺寸的情况下，提前跳过无法缓存的派生图。离屏证据、可重复探针和测量范围见 [图片预算记录](verification/2026-11-03-oversized-image-budget.md)。
- 此前本地 AtomLib 0.2.0 隔离配对的三端定向测试、构建和制品检查通过；当时未改公开 beta3 编译锁、未部署或提交。后续 0.3.0 部署见本文件顶部；实际游戏、5× 界面观感和 FPS 待验收。

> 以下保留 2026-11-02 及更早检查点；提交及推送事实以 Git 查询为准。

## AtomLib 运行时版本约束调整（2026-11-02，本地候选）

- 根据用户要求，三端运行时不再按 AtomLib 版本号精确匹配：Forge 客户端依赖使用空范围，NeoForge 客户端依赖使用 `*`，Fabric `suggests` 使用 `*`，客户端启动检查仍要求已安装 AtomLib 和受支持的 Windows JVM 架构。编译输入仍固定 `0.1.0-beta` 及 SHA；接受版本号不代表任意版本的 API 都兼容，也未增加完整 API 能力预检。
- 先在旧实现上复现不同版本被拒绝，再更新代码；新检查覆盖缺失、空版本、多个不同版本与不受支持架构。三端完整构建通过：Forge 1596、Fabric 1611、NeoForge 1596 项，各 0 失败/错误、4 skip；`tools/test_verify_jars.py` 17 项通过，三端消费者制品检查及 `tools/verify_targets.py` 通过。
- 三端旧版 AtomLib beta3 与本地 `0.2.0` 的字节码接口比对：Forge 与 NeoForge 各 68 个公开类及 884 项公开/受保护成员与类层级标记，Fabric 69 个公开类及 889 项，均未发现缺失或标记差异；这不是 MC 内运行或行为兼容验证。NeoForge 本地候选 Jar 与 AtomLib 0.2.0 已按用户要求复制到桌面并校验 SHA-256，未启动游戏或部署实例。AtomChat 修改当前位于工作区，Git 状态以实际查询为准。
- 2026-11-07 更新：编译输入锁由 `0.1.0-beta` 同步为 `0.4.0`，`versions/atomlib.json` 的三端 SHA-256 与 `input_archive` 指向新的 `atomlib-input-0.4.0.zip`（挂在 AtomLib v0.4.0 Release）。运行时版本约束保持任意版本（`compatibility_range = "*"`、Forge 空范围、Fabric `suggests: "*"`），启动检查仍只校验已安装与 API 符号。三端在不跳过 `verifyAtomLibInput` 的情况下构建通过。

## 转场动画：单时间戳架构 + 六轮打磨（2026-11-01 ~ 11-02，0.4.0 内，**已提交已推送**）

- 版本仍是 `0.4.0`；本轮只动观感与动效，零功能改动。提交 `222c7483..59c966a7` 已推到 `origin/main`，三端 jar 各实例已替换。
- **架构反转**：删掉 `PageTransitionDirector`（两页同时绘制 + 交叉淡入），改为单时间戳语义——每帧只画到达页，一个 `UiStagger.Entrance` 驱动整页包络与逐项入场。中断不再是特例，只是用同一组数字重新打戳。
  - `PageTransitionComposite` 拥有唯一的到达戳；根页是卡片列表，用 `Host.arrivalStaggersSurfaces()` 跳过整页包络，改跑自己的逐项错峰（一帧只有一个动效）。
  - 顶栏是 chrome，最后绘制且**不做变换**——这是"切页时上栏会动"的根因修复。
- **样式区分**：`PageNavAxis` 是配置→运动轴的唯一解析点（SLIDE=水平、ZOOM=垂直）；五个站点与底栏都读它，不再各自 `if (ZOOM)`。条目级也吃样式分量：SLIDE 纯水平漂移 24px，ZOOM 上浮 18px + 0.97→1 缩放。
- **六轮的具体修复**（每轮都有 `docs/verification/` 记录与逐帧实测数字）：
  1. 入场修复：顶栏固定、slide 幅度 28px、透明度延迟 26ms 淡入。
  2. 逐项错峰：可见槽位索引，滚动不回放进场；折叠与入场共用一层。
  3. 中断打磨：打断即重打戳，无退出相位。
  4. 样式轮：页面进度改 `easeOutQuad`（原 cubic 起步速度为 0，读作"没曲线、生硬"）；半屏宽度加 `halfScreenWidthCustomized` 标记，不再读手机宽度的残留值。
  5. 阴影/贴合/轴向轮：入场 `saveLayer` 是硬裁切，补齐阴影外扩量（`CardShadowReach`，实测尾迹 13px、pad s(12)）；`AvatarRing` 让描边同心跨在位图边缘（上一轮为清晰度加的 `halfDevicePx` 圆心偏移是缝隙元凶）；`UiStagger.Axis` 删掉 SLIDE 的垂直腿。
- **清晰度与玻璃**：`UiPixelSnap` 把面板边、卡片边、头像描边对齐设备像素网格；面板磨砂加 `glassMaxLuma` luma 上限（只压 RGB，不碰 alpha），亮背景下白字仍可读。
- 验证：Fabric **1601** / Forge **1586** / NeoForge **1586**，0 失败，各 4 skip。孪生守卫未归类块 10（全部既存于 `SkiaGraphics` / `NotificationHudOverlay`）、陈旧台账 0；裸值棘轮收紧到 441/441。
- 部署：三实例已换 `2026-11-02-shadow-rim-axis` 那版（Forge `9747498f…`、Fabric `57ee7966…`、NeoForge `3bcd1ac7…`），备份在 `D:/AtomChat-Backups/2026-11-02-shadow-rim-axis/20261102-134853/`。
- **用户已实机验收通过**；仍未做：ARM64 与专服启动验证，未发版。

## 渲染锐度定因 + 性能/内存审计（2026-11-02，0.4.0 内，**已提交已推送；实例仍跑 `2a25c5a3`**）

- 提交 `74033973..b611a70e` 已推 `origin/main`，三实例已换 `2a25c5a3` 新包。详细证据：`verification/2026-11-02-render-quality-and-caching.md`（定因 + 改法）与 `verification/2026-11-02-render-quality-deployment.{md,json}`（部署）。给接手 agent 的坑位清单与优先级：[HANDOFF-render-sharpness-and-panel-perf.md](HANDOFF-render-sharpness-and-panel-perf.md)。
- **部署口径**：`7f9aa424`（图片预处理门槛 2×→3×）、`97d57817`（边缘探针）、`b611a70e`（交接文档）只提交未部署，三实例仍是 2× 门槛那版。
- **"糊"的定因是三把离屏探针给出的，不是猜的**：
  - **文字已在物理底线**。会话真实密度 1.4815、`FONT_BODY` 25px → 37 设备像素，10%→90% 过渡宽度 2.112px，而 4× 超采样理想值是 2.086px（差 1.2%）。开 hinting + 关亚像素定位只把它压到 2.085px（0.03px，不可见），却让字形误差从 2.10 翻到 4.86 —— **字体设置一项都不改**。
  - **色彩空间/亚像素 AA 无收益**。legacy（无色彩空间）surface 与 sRGB 给出同一组像素；开亚像素 AA 反而更糊（2.095→2.281px）。
  - **图片降采样是真凶**。缓存解码到 256–1024px，实际画在 40–90 设备像素，GPU 的 2×2 双线性只取 4/9–4/64 个纹素。128→40 的误差：直绘 23.96，缩到 2× 目标再交给 GPU **3.06**。机制是 **GPU 双线性在恰好 2 倍时精确**，其他比例只是近似 —— 所以换更"好"的采样模式没用，必须在 CPU 端先落到刚好 2×。
- **锐度改动**：新增 `ImageQuality`（MITCHELL 反复对半到 >4× 之后，再一次精确落到 2×目标；派生副本弱引用键控源图、4M 像素上限、淘汰即 close）与 `SkiaImages`（唯一入口），**14 个绘制点全部迁移**；三加载器的资源重载都调 `release()`。守卫 `ImageQualityTest.everyImageDrawSiteGoesThroughTheDecimatingWrappers` 扫全树，新增裸调用点即失败。
- **性能改动**（真机基线 panel p50=4.6ms / 95–190KB 每帧）：消息列表每帧把折叠窗口测两遍（测量一遍、绘制找首行一遍）→ 内容高度按「不可变快照实例+宽度+折叠点+布局位+表情版本」缓存，测量顺带记录每行偏移供绘制跳读；表情 chip 的 SHA-256 按 message id 缓存；时钟 formatter 静态化；换行 key 补上字号（原先换字号复用旧换行是正确性 bug）；`ChatStore`/`PrivateChatStore` 发布不可变快照不再每帧复制。**A/B 实测 500 条消息中段滚动：p50 2.191→1.313ms（-40%），每帧分配 200.7→33.1KB（-84%）**。
- **内存改动**：回退字体缓存（2048 项）、表情图缓存（256 项，淘汰即 close）、皮肤三表（各 256 项，淘汰即 close）全部封顶；`ImageUploader` 改进程级单例（原先每次开屏/改窗口大小泄漏一个 HttpClient + 线程池）；屏幕 `removed()` 释放裁剪器位图与表情网格。
- **顺带修三个既存测试缺陷**：`CompatibilityRegressionSourceTest`、`NavInterruptWiringSourceTest`、`InputWiringSourceTest` 直接拿 CRLF 工作副本匹配含 `\n` 的多行片段（`git stash` 验证过 HEAD 上同样失败），改为读后归一化行尾。
- 验证：三端全量 test 绿 —— Fabric **1610** / NeoForge **1596** / Forge **1596**，0 失败，各 4 skip；`verify_targets.py` 通过；`test_verify_jars.py` 16 项 OK；三端 `verify_jars.py --profile atomlib-consumer` 全通过；三端 `clean build`（含 check）成功，构建戳 `git_commit=2a25c5a`、`git_dirty=false`。
- 部署：Forge `d1fd473e…` / Fabric `abe683d88f4a…` / NeoForge `4d1d54ddefdc…`；旧包哈希与上一轮台账 `new_sha256` 逐一吻合（链完整性），备份根 `D:/AtomChat-Backups/2026-11-02-render-quality/20261102-172814/`，mods 可见文件数 164/76/206 不变、各一份包。
- **未验证**：实机观感（三客户端须完全重启）；`ImageQuality` 长期内存曲线；ARM64 与专服。**未发版**，仍 `0.4.0`。
- **仍未做的结构性优化**：静止面板依然整窗重绘（无 dirty-region），缓存整幅结果图是最大剩余收益但失效条件复杂（主题/缩放/滚动/悬停/动画），本轮未动。AtomLib 侧的 `UiTokens.hairline()/cardFill()` 每次重算亮度（3×`Math.pow`）与 `SkiaDraw.BLUR_FILTERS` 清空不 close，需在 AtomLib 仓库处理。

## 合规清理 + CI 修复 + 设备像素网格修复（2026-11-02，0.4.0 内，本轮）

- **CI 红在矩阵校验**（run 41397257133，23s 即挂）：`GnetumHudCompat` 在 `layers/mapping/official` 与 `platforms/1.21.1-fabric` 各存一份且逐字相同 —— 它纯反射、零 Minecraft 名，映射中立，本就该进 `shared/`。已移到 `shared/src/main/java/com/atom/chat/notification/GnetumHudCompat.java`，两份副本删除，`NotificationRenderWiringTest` 的守卫改为断言唯一共享副本；`tools/gen_seams.py` 重新生成 `shared/PLATFORM-SEAMS.md`。`python3 tools/verify_targets.py` 现在通过。
- **Dango / DangoMusic 字样清理**（代码注释 + 本轮提交）：源码与测试里的 142 处引用全部改写成描述行为本身（"单时间戳语义"/"逐项错峰"/"玻璃亮度钳制"/"弹簧调参 k=380 d=24"），不再提参考实现的名字、文件名或行号；`UiStagger` 类注释里"taken verbatim"的断言已删除。`docs/STATUS.md` 的分类标题同步改词。
- **设备像素网格修复**（本次唯一的渲染行为改动）：`SkiaGraphics` 用 `canvas.scale(density, density)` 把逻辑坐标映射到设备像素，但屏幕另用 `beginFrame(uiDensity / guiScale)` 告诉 `UiPixelSnap` 密度 —— 两者差一个 GUI 倍率，于是 `snapToDevice` 实际对齐到 **2–4 设备像素**的粗网格（1080p/scale2 → 每 2px，4K/scale4 → 每 4px），正是"图形分辨率不高"的直接来源。现在密度只由 `SkiaGraphics` 在 `canvas.scale` 旁写入（且在模糊 pre-pass 之前，保证截图矩形同网格），三个屏幕的重复写入删除；`NativeBorrowContractTest.theCanvasScaleIsTheOneTheSnapperIsTold` 锁死这条唯一所有权。
- 验证：三端全量 test 绿 —— Fabric **1602** / Forge **1587** / NeoForge **1587**，0 失败，各 4 skip（较上轮 +1 为本轮新增守卫）。`verify_targets.py` 通过；裸值棘轮 441/441；孪生未归类块 10（与改前相同，全部既存于 `SkiaGraphics` / `NotificationHudOverlay`）。
- 部署：三实例已换 `d833327e` 构建（Forge `6dfb1a82…` 8458279 / Fabric `89cbe654…` 8479633 / NeoForge `315df7a2…` 8470731），构建戳 `git_commit=d833327`、`git_dirty=false`。备份根 `D:/AtomChat-Backups/2026-11-02-snap-device-grid/20261102-153018/`，读回哈希与源逐一吻合，mods 目录各 1 份包、文件数不变。记录：`verification/2026-11-02-snap-device-grid-deployment.{md,json}`。
- 未验证：实机观感（边缘锐度是否真的变好）需要进游戏看；三个客户端都要重启才生效。三枚**已推送**的提交信息仍含 "Dango"（`3b47f632`、`59c966a7`、`c8f6912d`），改写要 force-push 覆盖已发布历史，未擅自执行 —— 要不要改由用户拍板。
- **合规提示（需人判断）**：删注释只是不再自述来源，如果当时的"verbatim 采纳"确有其事，代码本身仍可能构成 GPL-3.0 衍生作品，注释清理不能替代许可处理。落地算法本身是通用弹簧/缓动数学（阻尼谐振子、easeOutQuad + 单时间戳 + 每项延迟），未见可直接指认的复制痕迹；如需彻底澄清建议独立复核 `UiStagger` / `SpringAnim` / `PageTransitionComposite` 三处的实现来源。

## Gnetum 兼容：HUD 横幅闪烁元凶定位 + uncached 路线（2026-11-01 晚，0.4.0 内，未提交）

- 元凶（用户实测：禁用即不闪；CCB fabric 实例同代码不闪）= **Gnetum**（心自安然 mods 里的 gnetum-3.3.6.jar，NeoForge 1.21.1 专用）。源码（tag 3.3.6）+ vineflower 反编译实例 jar 双重核实机制：`GameRendererMixin.gnetum$wrapGuiRender` 劫持 `Gui.render`，`GuiMixin.gnetum$render` 取消原版 `GuiLayerManager.render`，把 HUD 层按 pass 分帧画进**它自己的帧缓冲**（默认 3 pass，一层一 pass，`FramebufferManager.blit()` 事后合成到主帧缓冲）。`registerAboveAll` 的 `atomchat:notifications` 排在 saving_indicator 之后 → `SuggestedPass` 归入 pass 3 → 每 cycle 只渲染 1 帧。
- 闪烁机制（split-brain）：cached pass 里 Gnetum FBO 是绑定目标，但横幅两半去往不同目标——raw GL 磨砂底板画进**当前绑定**（Gnetum cache FBO，且从主帧缓冲采样时下层 HUD 不在里面），Skia 卡片被 AtomLib 桥（backend target 钉死 `getMainRenderTarget()`，`MinecraftRenderBridge.target()`）flush 进**主帧缓冲**——只在 pass 3 帧落地、下一帧被世界清屏抹掉，同时 Gnetum 又把不含卡片的 cache（含残底板）合成其上 → 横幅区按 pass 节奏交替。
- 修复（方向 a，走 Gnetum 自己的 per-element 开关）：新增 `GnetumHudCompat`（official 层 + Fabric 孪生各一份，纯反射零编译依赖）：每帧把 `me.decce.gnetum.Gnetum.getCacheSetting("atomchat:notifications").enabled.value` 钉成 OFF——等价于 Gnetum 配置界面里给该元素选"关"。uncached 层被 Gnetum 逐帧画在 `FramebufferManager.unbind()` 之后的主帧缓冲上（cache 合成完、世界+HUD 齐备、`Gnetum.rendering=false` 无 blend 强改）——正是无 Gnetum 时的原始时序，raw GL pre-pass 与 Skia 全部落回主帧缓冲。每帧重钉防配置重载复活；反射失败 fail-open 回原行为。
- 面板路径零改动；无 Gnetum 环境零改动（`Platform.isModLoaded` 早退）。Fabric 侧保持镜像但为 no-op 探针（Gnetum 3.3.6 无 Fabric 版；4.x fabric 若出现且内部结构变了也只会静默退回）。
- 验证：`NotificationRenderWiringTest` 新增 `gnetumCompatPinsTheHudLayerToItsUncachedPathInBothTwins`（双孪生接线 + 禁编译期依赖 + 层 id 与注册一致）。三端全量 BUILD SUCCESSFUL：NeoForge 1563 tests 0 失败、Fabric 0 失败、Forge 0 失败（wiring xml 7 tests 0 failures）。
- 部署：仅重建 neoforge jar（`04900d177303e739…`），心自安然 + Mechanomania-航空学 两实例替换并 sha256 一致；上一版（`82b72614377d95e3`）备份于 `D:/AtomChat-Backups/2026-11-01-banner-flicker-deploy/*-pregnetum-compat*.jar`。CCB / 1.20.1-main 未动。
- 未做：游戏内复测（心自安然装回 Gnetum 看横幅不闪；Mechanomania 回归无 Gnetum 场景）。取舍备注：装 Gnetum 时本层被钉在 uncached（每帧全绘，无分帧缓存收益），这是正确性优先的有意选择；用户在 Gnetum 配置里手动改回"开"会被下一帧重新钉回"关"。

## TrChat 服务器插件系统消息误判修复（2026-11-01 下午，0.4.0 内，未提交）

- 用户转述（TrChat 在别人服，本机无日志）：插件系统消息被识别成玩家消息，且"一部分文本在玩家名位置、一部分在气泡里"。TrChat v2 仓库核实事实：玩家聊天经 TrChat 全部以系统聊天包下发（Paper `sendMessage`→SystemChat），扁平化形状 Global `[服务器名] 名字: 消息` / Normal `[世界名] 名字: 消息` / 私聊收方 `[名字 ➥ 你] 消息`——这就是系统消息启发式（`ChatPipeline.tryParsePlayerLine`→`MessagePresentation.parseGeneric`）存在的理由。
- 病根：`parseGeneric` 的 displayLabel 取名字前**全部**文本，任何"散文+玩家名+分隔符"的插件句（如"[公会] 你邀请了 Steve: 点击接受"）都会把散文推进玩家名位置；旧守卫（名字前无 `>»|：`、whitespace-gap）挡不住。
- 修复：`MessagePresentation.hasProseBeforeName` 散文守卫——名字前只允许装饰（括号组/§对/符号），括号外出现 CJK/假名/谚文/全角标点（0xFF01-0xFF60，排除全角（）0xFF08/09——那是装饰括号）或 ≥2 个英文词 → 整条保持系统消息；单 tag（"VIP"）仍是装饰，TrChat/原版形状全部保持可解析。包级 `MessageHandlerMixin.handleSystemMessage` 与 HUD 行级 `ChatHudMixin` 兜底共用此解析器，一处收紧两处生效。
- 验证：`MessagePresentationTest` 新增 5 项（TrChat 形状保持 + 中英散文拒绝 + 单 tag/全角括号装饰）；三端全量随二轮横幅构建一并通过（1563/1563/1557，0 失败）。TrChat 修复随二轮部署进同批 jar。
- 已知边界：`名字: 通知` 形状（"Steve: 你的订单已完成"）与真聊天在纯文本层不可区分，按设计仍进气泡；如反馈方给出确切原文可继续收守卫。

## HUD 横幅三轮：背景换面板式 raw GL 预画（2026-11-01 傍晚，0.4.0 内，未提交）

- 用户实测（心自安然，不开光影）：区域级 alpha 归一版把 HUD 横幅整块变纯黑矩形（黑块形状=归一 scissor 区域本身），面板内横幅正常；日志无 GL error。结论：**对主帧缓冲 alpha 的任何写入都会被显示链路（读者未定位，与光影无关）当成黑色**——Skia backdrop filter 路线在 HUD 彻底放弃，按用户方向改用面板式 raw GL。
- 修复：HUD 横幅磨砂背景改为 pre-pass 调 `PanelBlurRenderer.render`（复用现成 kawase+圆角 mask shader，面板场景长期实机验证）：official/Fabric 两个 `NotificationHudOverlay` 在 `gui.flush()/draw()` 后、Skia pass 前用 `NotificationBanner.hudPlacement` 的同一矩形 + `hudBackdropAlpha()`（HUD host fade）画圆角磨砂底板；`drawBanner` 增加 `backdropPreDrawn` 参数跳过 Skia `drawNotificationBackdrop`（面板路径保留——那里 backdrop 是 Skia 本帧自画的合法 premul）。全程**不读、不写主帧缓冲 alpha**，光影免疫。
- 降级路径：shader 不可用/触发熔断时 `isAvailable()=false` → 回落 Skia backdrop（无光影下本就正常）。
- 删除：`HudBackdropAlpha` 类与 `BannerBackdropAlphaStabilityTest` 整体移除（区域版 jar 备份 `*-region-alpha-backup.jar`）。
- 验证：`NotificationRenderWiringTest` 重写为双孪生接线断言（HUD overlay 必须走 PanelBlurRenderer pre-pass、矩形来自共享 hudPlacement、禁再出现 backdrop filter/归一；两份 banner 必须有跳过参数）。三端全量 BUILD SUCCESSFUL：Fabric 1563/0/4、NeoForge 1563/0/4、Forge 1557/0/4。
- 部署：三平台重建，四实例 sha256 校验一致：心自安然+Mechanomania（neoforge `82b72614377d95e3`）、CCB（fabric `c0fbc473f72d3a75`）、1.20.1-main（forge `61e6208cc2138f5b`）。上一版备份 `*-region-alpha-backup.jar`。
- 未做：游戏内复测（横幅不黑、不闪、磨砂观感）；黑块显示读者的根因未定位（已记录为"勿写主帧缓冲 alpha"约束）。

## HUD 横幅修复二轮：全视口 alpha 归一改区域级（2026-11-01 下午，0.4.0 内，未提交）

- 上轮全视口 alpha 归一（`normalizeToOpaque()` 无参版）实机（心自安然，Iris 1.8.14-beta.1 + DH 3.3.3）复测出新 bug：横幅从面板切到 HUD 后**整屏黑**、横幅退场即恢复。新旧 jar 字节级 diff 证明唯一代码差异就是该归一 → 元凶锁定为"向整个视口写 alpha=1"这一新增面。
- Iris 反编译排除了若干假设：final pass 直接写 vanilla main FB（`FinalPassRenderer` 的 `colorHolder` 挂 `main.getColorTextureId()`），colortex0 是独立纹理、无别名，Iris/DH/原版链路均不把 main FB 当采样器读（`RenderTargets` 无 main 别名、无 TAA history 回读 main）→ 黑屏读者在被审计链之外（DH、其它 mod 或驱动/交换链行为），未能静态定位，但"区域级 alpha 写入安全"有旧包实证：修复前横幅 premul 绘制每帧都往横幅矩形写 alpha，从未黑屏。
- 修复：`HudBackdropAlpha.normalizeToOpaque(int x,int y,int w,int h)` 改区域级——glScissor 到横幅栈矩形 + UiTokens.s(56) 余量（覆盖 blur 3σ 起始 18 逻辑px + SLIDE 动效 24 + 余量），矩形由 `NotificationBanner.hudPlacement`（本次从 `renderInHud` 提取的共享布局函数）给出，GL y 从底边换算；空矩形 no-op。official 层与 Fabric 孪生 `NotificationHudOverlay` 都在 Skia pass 前计算设备矩形调用；javadoc 记录区域约束是承载性的。
- 期间测试探针踩坑：区域外探针断言读的是 RGBA 的 R 通道而非 alpha（白色条纹上 R=255），与"区域外被写坏"无关——产品代码自始稳定；已改读 offset+3 的 alpha 字节。
- 验证：`BannerBackdropAlphaStabilityTest` 重写（区域级调用 + 区域外 alpha 保持原始值/交替值的正反断言）；`NotificationRenderWiringTest` 断言更新（区域来自共享 `hudPlacement`、clear 必须在 scissor 开启下执行、无参重载已删除、`NotificationHudLayout.scaled` 每 Banner 文件仅一处）。三端全量 BUILD SUCCESSFUL：NeoForge 1563/0/4、Fabric 1563/0/4、Forge 1557/0/4（forge 存量 flake 本轮未触发）。
- 部署：三平台重建（neoforge `jar` / forge `jarJar` / fabric `remapJar`，注意 fabric 的 libs 产物只有 remapJar 才刷新）。四实例已替换并 sha256 校验一致：心自安然 + Mechanomania-航空学（neoforge `ba19df3d51ddc2f0`）、1.21.1-CCB（fabric `0eefdc81d7df1807`）、1.20.1-main（forge `800dc1193ffb262c`）。上一版（全视口 alpha）jar 备份于 `D:/AtomChat-Backups/2026-11-01-banner-flicker-deploy/*-fullviewport-alpha-backup.jar`，可用于实机 A/B 复现黑屏。
- 未做：游戏内复测（横幅不黑屏且不闪）；全视口元凶的下游读者（谁在读 main FB alpha）未定位；未提交/推送/发布。

## HUD 横幅光影闪烁修复（2026-11-01，0.4.0 内，未提交/未部署）

- 用户实测（NeoForge 1.21.1 + Iris 1.8.12 + Bliss 2.1.2）：HUD 通知横幅开光影闪烁，面板不闪。
- 根因：横幅的 frosted 背景（`UiCards.drawNotificationBackdrop`）是 Skia backdrop filter，回读主帧缓冲按 premul 解释；Bliss final pass 只写 RGB（`dimensions/final.fsh:118`），帧缓冲 alpha 逐帧逐材质未定义 → 模糊输出随垃圾 alpha 波动。面板背景走 `PanelBlurRenderer`（alpha 来自圆角 mask），面板内横幅读 Skia 本帧自画内容，均不受影响。
- 修复：新增 `shared/.../render/HudBackdropAlpha.normalizeToOpaque()`（colorMask 仅开 A + clear 归一 alpha 为 1，RGB 不动，GL 状态全还原）；`NotificationHudOverlay.render` 在 `gui.flush()` 之后调用。vanilla 内容 premul 本来合法，无光影时无观感变化。
- 验证：真 GL 探针（hidden GLFW 镜像 AtomLib 桥序列）证明同 RGB 不同 alpha 输出 181/236、alpha 逐帧翻转 face alpha 198↔255；回归 `BannerBackdropAlphaStabilityTest` 无修复失败（182 vs 236）、有修复通过；wiring 断言入 `NotificationRenderWiringTest`（同时钉 official 层与 Fabric 孪生两份 HUD 入口）。三端全量终跑：NeoForge 1557/0 失败/4 skip，Fabric 1563/0/4，Forge 1557/0/4。期间 Forge `PanelWidthGestureTest` 曾一次性 4 项失败，stash 后基线复跑同样失败（存量 flake，与本轮无关），终跑通过。
- 独立 code review（限定只读）：发现 P0——Fabric 平台有自己的 Yarn 命名 `NotificationHudOverlay` 孪生、不挂 official 层，修复漏接；已补孪生调用 + 双孪生接线断言。P1——`HudBackdropAlpha` colorMask 未保存恢复（硬编码全 true）；已改为 `glGetBooleanv(GL_COLOR_WRITEMASK)` 查询后还原，javadoc 同步。P2 已修：glfwInit 改 assume、测试 config 反射 finally 还原、scissor-on 分支纳入覆盖、测试序列用 `resetGLAll` 对齐产品桥。
- jar 命名改为 `atomchat-平台-mc版本-v模组版本`（如 `atomchat-NeoForge-1.21.1-v0.4.0.jar`），去掉系统后缀；三端产物名已验证。storeVersion 字符串未动。
- 未做：游戏内复测（需用户开同一光影实机确认横幅不再闪）；未提交/推送/发布。

## 本地审计修复与原方案核对（2026-11-01）

- 修正 `SettingsHomeReplicationTest` 的像素差值：N32 通道先转无符号 8 位再相减；新增黑白全差异与 127/128 相邻灰阶回归，旧代码两项均失败，修复后连同复刻／步进控件共 7 项通过。
- 修正 README 的源码构建路径：读取下载器输出的绝对 Maven 目录后再进入平台目录，不再手写错误相对路径；同一取值方式下 `help verifyAtomLibInput` 通过。
- 使用现有 beta3 锁重跑复刻：21 项测量仍有 4 项已记录的 1u 圆整差异；非文字差异率仍为 0.7643%，全图差异像素由旧量具的 7851 修正为 7838。PNG 未变，修正数据另存 Lib `docs/evidence/settings-home-replication/unsigned-channel-fix/results.json`，历史数据保留。
- [最初完整方案](superpowers/plans/2026-10-29-atomlib-extraction-and-yoga.md) 已标注历史范围：当前 Lib 是基础栈及可选设计包，通用组件／滚动／模态／焦点／壳不在当前交付内；静态离屏复刻不代表“只写结构、数据和动作即可制作完整 UI”的原始易用性目标已完成。
- 此处是本地源码／验证检查点，AC 仍为 `0.4.0`，输入仍钉公开 beta3；Lib 同轮修复详情见其状态文档，未推送、发布或变更配套包。

## 当前检查点：0.4.0 不变，AtomLib 独立仓库链路落地（2026-11-01）

- AC 版本仍为 `0.4.0`，本轮零功能改动；变化全部在构建链与字体资源。
- AtomLib 已拆到独立公开仓库 [NoWordz/AtomLib](https://github.com/NoWordz/AtomLib)，自有 CI 六 job 全绿（含 Xvfb 真实 GL 测试）；AC 的输入改为从 Lib release 固定包拉取，URL 与 zip sha256 落在 `versions/atomlib.json` 的 `input_archive`（单一事实源），`fetch_atomlib_input.py` 无参即取，build/release 三处 secret 硬门退役，旧 secret 已删除。
- 当前钉 `v0.1.0-beta-beta3`（zip sha256 `51a95d0e…`，commit `5a523636`），AC CI 三平台绿（run 41218706477）。
- 三平台 `bundled.otf/bundled-bold.otf` 已换成 Lib beta3 默认字体包（同源 Noto Sans SC 变量字体重新子集化，7671 码点；与旧文件共有 7549 码点零漂移，wght=500 instancing 亦零漂移）。`FontManager` 加载路径与 `makeClone(wght,500)` 未动；新增字形（Latin-1 补充区、颜文字区）只有增益。
- 顺带修复的 Lib 侧真雷：Yoga 绑定按 3.3.1 编译但 fabric/neoforge 内嵌 3.3.3（resize 即 `NoSuchMethodError`），已按目标编译桥修复；文本 advance 取整漂移已由 subpixel 修复归零。
- 新增 `SettingsHomeReplicationTest`（测量夹具，非 JUnit 门）：21 项检查 4 项失败，全部为已文档化的 1u 网格圆整差异，与 Lib 证据基线逐字节相同；证据见 Lib `docs/evidence/settings-home-replication/`。
- 仍未覆盖：ARM64 实机；AC CI 只跑 Linux；专服启动未验证；Lib 的 Maven host 选型（D）与双消费者共存（E）未启动。

## 上一检查点：0.4.0 保持原观感，AtomLib 拆出设计包（2026-10-31）

- AC 停在 `0.4.0`，外观页回到拆分前基线；1.0.0-beta 那版把 UI 换成 Lib 通用组件的试点已整体回退，相关类与测试删除。
- “长得像 AC”的部分已抽成 Lib 的可选设计包 `com.atom.lib.design.atomchat`（`UiTokens`、`SkiaDraw`、`UiCards`、`AppIcons`）。AC 只改 import，颜色/圆角/卡片透明度仍读 `AtomChatConfig`，通过 Lib 的 `DesignHost` 注入，取值与默认值和拆分前一致。
- Lib 的通用组件、浮层、壳层、滚动、交互、视图宿主、样式与 devtools 已整体删除；`ui` 只剩 Yoga 布局与设计包。
- Lib 版本改为 `0.1.0-beta`，补齐作者、Apache-2.0、description、logo 占位与仓库地址占位（`https://github.com/example/atomlib`，待替换）。
- 打包缺陷已修：Lib 的 jar 以前缺 `pack.mcmeta`，Forge 不挂载它的资源，反馈音效一直是哑的。
- CI：main 已全绿（run 41171032455）。修复了两处只在本机绿的问题——Linux 上 CJK 回退字体多折一行导致确认窗测试失败；`tools/test_verify_jars.py` 写死 `0.1.0-local`。AtomLib 输入改用 pre-release `atomlib-input-0.1.0-beta` 做固定包，secret 已配置。
- 仍未覆盖：远端 CI 只跑过 Linux；ARM64 未实机；专服启动未验证；Lib 尚未有独立仓库与独立 CI，输入包暂时挂在 AtomChat 仓库的 release 上。

## 当前交付：0.4.0 续开发已验收

- 2026-10-29 用户确认本轮验收通过，授权提交、推送 main 并更新项目状态
- 范围包含输入栏工具菜单与当前页搜索、主题与点击反馈、确认／取色弹窗族群、原版指令补全外观及兼容修正、Emoji 字形缓存、设置分组图标、默认关闭的实验性 SkSL 特效及 Iris／Bliss 世界黑屏修复
- 本轮验收包含最新光影黑屏修复；下文各阶段的“待复测／未提交推送”是当时快照，已由本条验收及后续 Git 事实取代
- 最终三端完整 test build 为 Forge 1551／Fabric 1563／NeoForge 1551，失败／错误 0，各 4 项既有跳过；三 Windows x64 实例安装包保持最新部署回执
- 版本保持 0.4.0，提交分支 main、推送目标 origin/main；提交号和远端同步以 Git 查询为准，不打 tag 或公开发布
- 验收不扩大为其他 GPU、ARM64／Linux 实机或首播无卡顿保证；冷编译限制保留，临时证据与部署备份保留

## 最新：Iris／Bliss 下实验特效世界黑屏修复

- 实际录像与光影源文件定位：Bliss final只写RGB，alpha并非透明coverage；原全屏特效当作premul图片处理，导致世界变黑、UI仍可见
- 三个产品文件限定修复：新增明确显示帧入口，按已合成RGB处理并输出alpha1；普通透明surface保留原premul规则，不改SkiaGraphics或光影配置
- rawGL旧版可复现alpha0全黑；新实际会话入口四模式／四时刻／四alpha通过，另两分辨率15个UI边界及屏幕边缘点一致。限定独审未发现确认P1/P2；Iris+Bliss游戏换包后已获用户验收
- 完整三端1551/1563/1551零失败／错误，各4既有skip；Windows x64三实例已备份部署（ac7b36a2d301a837/15fbd8bfe9a9885f/d86f3291082aed81），其他163/73/201文件hash／大小／mtime不变。未启停游戏／改配置玩家数据／提交推送发布，ARM/Linux未更新
- 新回执：[光影黑屏修复](verification/2026-10-29-experimental-iris.md)，对应packages／deployment JSON为最新；旧shader冷编译限制未宣称解决

## 最新：实验性 SkSL 特效（默认关闭）

- 前序 UI／图标已获用户验收；新增“实验性内容”折叠组位于趣味特效下，仅一个默认关闭开关，标题为遵循统一路径／线宽／尺寸的原子星芒图标
- 手动启用一次三秒全屏星云引力冲击波，之后当前可见聊天关键词触发水波、冰霜、黑洞；独立于旧 Emoji 开关并服从全局动画，重进与 HUD 编辑器返回不重播
- 独立初审三项P2（重装已关闭对象、预乘alpha、重复合成）已补红回归修复，限定复查通过，另120组原生像素检查通过；本轮不扩大为此前整个版本独审
- 三端完整 test build：1550/1562/1550，失败／错误0，各4旧跳过。真实GL两分辨率640帧通过，1080p串行预热p95约0.175～0.444ms；冷编译并发构建时曾156.887ms，串行新进程12.873ms，不当作游戏整帧或声称首播无卡顿
- 三Windows实例已备份部署（e6c96e68932803d8/ffc917f1b7c1613d/150593c92e116a92），其他163/73/201文件hash／大小／mtime不变；未启停游戏或改玩家数据／配置，未提交推送发布，ARM/Linux未更新
- 记录：[实验性特效](verification/2026-10-29-experimental-effects.md)，含真实截图、帧耗与产物／部署回执；游戏观感、首播和其他GPU仍待用户验收

## 最新：设置副标题逐项分配图标

- 修正atomchat命名空间被contains(chat)误归类为聊天气泡，26个实际副标题改为完整key映射，复用9个图标、新绘17个，只有气泡样式保留气泡
- 新路径沿用原DrawPrimitives居中／尺寸／线宽约束，深浅背景多尺寸真实渲染已查看；逐项语义表见 [图标记录](verification/2026-10-29-settings-icons.md)
- 完整测试1541/1553/1541，0失败／错误、各4跳过，三Windows实例已备份部署（6b9063457bc5faec/a93c7e2a3f1ebc72/4ef012bf9f34d529），其他163/73/201文件不变。未启停游戏／提交／推送／发布，该阶段图标已获用户验收

## 最新：确认窗跟随取色弹窗，卡片按压恢复，分组标题图标

- 按用户grill定案，固定深色取色模态材质通过同一个 `PickerModalPaint` 绘制，文字按钮保留且始终取消左／确认右（含窄窗），取消无强调色边框，确认危险红，标题红色三角感叹号，正文两行短句无句号
- 打开确认前清理底层pointer捕获，修正关窗后卡片一直按住、无法悬停回弹；设置页所有折叠标题复用已有图标并留出统一文字列
- 三端完整测试 1537/1549/1537，失败／错误0、各4跳过；独审：独立初审发现1项P2：窄窗正文孤字，已补真实中英文窄宽回归并修复；其他本轮指定范围未发现明确P1/P2。修复后的限定复查因服务429未完成，不能声称最终独审通过，审查不覆盖此前全部0.4.0改动
- Windows x64三个既定实例已备份部署（46562cb6289dd110/341a73ca7e9eb3b4/bb63475bd502efa5），其他163/73/201文件不变；未启停游戏或改个人数据，未提交推送发布。实机观感／回弹仍待用户确认，Emoji性能不在本轮验收范围
- 当前记录：[2026-10-29确认族群](verification/2026-10-29-confirmation-family.md)，下文菜单修正与更早候选为历史阶段

## 最新：紧凑菜单族群修正已部署

- 用户四图确认的参照是右键紧凑菜单，＋／补全已改为完整复用该族群的外框、高亮及回弹余量，选择器美术入口独立命名；补全与实际输入栏／＋菜单左侧对齐，含半屏。常用语的宽内容内边距保持。
- 新渲染回归先红后绿，覆盖窄宽、首末行、悬停进退及长候选限宽；独立审查两项P2已补失败回归并修复。三端完整测试 1530/1542/1530，失败／错误0、各4跳过。
- 三Windows x64已备份部署（0d401fed3b9c810c/a616d48af0634e8d/88b523679cb65550），详见 [当前证据](verification/2026-10-28-ui-corrections.md)。未启停游戏、提交推送发布；当前菜单实机观感／Emoji性能待用户复测。两项修正后的独立限定复查因429未完成，不称最终独审通过。

## 0.4.0：UI 续修已部署，待 CCB 实机复测

- 基线 `main@93f58a1`，版本保持 0.4.0，未提交／推送／发布。
- 初版工具页和确认窗口被拒收；已按最新决定改为原浮层内玩家列表、真实输入框借用搜索、主题确认弹窗，并补齐开关、hover、按压反馈。
- 搜索范围为当前页及当前筛选，包含折叠记录；恢复草稿和光标，阻断发送与拖图，隔离在途上传回写。
- 三类输入栏浮层统一实际间距、图标尺寸、连接尾迹和动画变换；补全沿用原版解析与候选应用，常用语编辑期间也可显示，保留原版格式及灰色尾缀。
- 最终完整 `test build`：Forge 1526／Fabric 1538／NeoForge 1526，失败与错误均 0，各 4 项跳过；Windows x64 新包已备份部署三实例，源码指纹及安装哈希见 [返工证据](verification/2026-10-28-ui-corrections.md)。ARM64／Linux 未更新。
- CCB 带状态 JFR 捕获到 Emoji 开关慢帧，独立动态缩放 GL 探针复现字形生成／提交开销；共享 Emoji 字形缓存已通过像素、容量与缩放回归。最终新包在 CCB 的开关、稳定帧率和观感仍待用户实测。
- 早期独立审查问题已修；本轮最新补全／缓存修改的独立复审因 429 未完成，不能当作审查通过。代理未启动或关闭游戏，未提交／推送／发布。

## 0.4.0：高清皮肤读回修复（10 月 25 日基线）

- 2026-10-25 快照：版本由 0.4.0-preview 收口为 0.4.0，基线 main@e8a6aca4f0d750daf285747b9f3ac47972a9a735。源码、测试、九包和三个 Windows x64 实例部署已完成；用户已要求提交、推送并清理临时文件，交付分支为 main、推送目标为 origin/main，实际同步事实以 Git 查询为准，不打 tag 或公开发布。
- 证据指向旧头像读取：固定分配 64x64 RGBA 客户端缓冲，却按 GL 实际纹理尺寸写回；实际实例有 1024x512 皮肤，脱敏 dbgeng 栈在 RtlFreeHeap 上层出现 Skija Bitmap installPixels/finalizer。字体、Skija 版本、驱动、Java 与启动器均未修改，也不声称全部原生崩溃已解决。
- 共享 SkinTextureReader 现按实际宽高分配，接受 64 整数倍且不超过 4096 的正方形或 legacy 2:1 纹理并归一为 64x64；读取期间隔离并恢复 PACK alignment/rowlength/skips、PBO 和纹理绑定。两份 AvatarRenderer 已统一接入，裁脸、帽层和颜色处理未变。
- 新增 Windows 隐藏 GLFW 真实读回回归，覆盖 64x64、64x32、128x128、1024x512 的脸/帽层/alpha、畸形几何、污染 PACK/PBO、纹理绑定与 GL error；Linux 无显示环境明确跳过。静态守卫扫描全仓，产品源码只有读取器直接调用 glGetTexImage。
- 旧接线变异已实际变红，随后按字节恢复，AvatarRenderer 源文件 SHA-256 前后均为 5447c4ec19915a821dbd4ab54d2ffc8899cd0d2ce2041eb8323811b24dacc2da。
- 三端完整 test build 使用 JDK 17/21 和离线参数：Forge 1481、Fabric 1493、NeoForge 1481 项，失败/错误 0，各 2 项既有 golden/benchmark 跳过；真实 GL 子套件在三端各 3 项均执行。Windows ARM64/Linux x64 以 build -x test 生成剩余六包。
- 九包通过 native 唯一性、PE/ELF 架构、Skija 0.143.18、FlatLaf/types 登记、版本、资源与重定位校验；同加载器三 OS 的 612–628 个应用 class/assets 条目逐字节一致，均无 JUnit、测试 agent 或本轮探针类。
- 静态门禁：seams 139/71、目标矩阵通过、孪生 75 对未归类/陈旧 0、日志 269 条违规 0、裸值 469/505、git diff --check 通过。
- 已备份并部署 Forge 1.20.1-main、Fabric 1.21.1-CCB、NeoForge Mechanomania-航空学：最终 SHA-256 分别 4ce2836e…、43ac102d…、8c6117db…；旧包分别 8765ebfc…、f1ebe063…、119d47f3…。其他顶层文件 157/73/201 个的哈希、大小、mtime 未变，各只有一个活动 AtomChat 元数据；未启动或关闭游戏。Forge 最终包重装前的 878a3787… 也单独备份。
- CHANGELOG 与 RELEASE_NOTES 的 v0.4.0 段已同步横幅卡片材质、50% 最低透明度、局部模糊和全局 zoom/slide 事实，并新增高清皮肤闪退修复，中英双语一致。
- 香草纪元：食旅纪行 的 1024x512 实机场景尚未复测；隐藏 GL 测试不等同于整局游戏验收。详见 [验证记录](verification/2026-10-25-0.4.0.md)、[包指纹](verification/2026-10-25-0.4.0-packages.json)、[部署记录](verification/2026-10-25-0.4.0-deployment.json)。
- 本轮 `.work/` 中的 1300 个临时文件（180233348 字节，含测试生成图、XML、过程日志和九包副本）已逐文件校验归档至 `D:/AtomChat-Backups/2026-10-25-0.4.0/closeout-20261025-160835/`；按用户要求在推送后移入回收站，执行结果见归档目录的 `recycle-receipt.json`。各平台 build 产物、安装包、部署备份和长期验证记录保留。

## 0.4.0-preview：横幅专项已验收

- 用户于 2026-10-23 确认本轮验收通过，要求提交、推送、更新状态并将临时文件移入回收站。版本保持 `0.4.0-preview`，交付分支 `main`，推送目标 `origin/main`；提交号和远端同步事实以 Git 查询为准，不打 tag 或公开发布。
- HUD、面板与编辑器横幅复用卡片族材质，继承卡片 RGB/透明度，底色最低 50%，局部背景模糊；不透明底色跳过无效滤镜。
- 入退场跟随全局 zoom/slide，旧横幅始终滑动让位；保留通知出生时间，兼容面板开关和 HUD 九宫格。修复重叠误触旧回复按钮、锚点跳位及 dismiss 后切 HUD 暂时消失。
- 三端完整 `test build`：Forge/NeoForge 各 1476 项，Fabric 1488 项，失败/错误均为 0，各有 2 项原有跳过。Forge 新 JVM 事件加载顺序回归及真实 RTX 5060 局部模糊探针通过；独立初审两项 P2 已补失败回归并修复，独立复审因 429 未完成。
- 三个 Windows x64 包已备份并部署到 `1.20.1-main`、`1.21.1-CCB`、`Mechanomania-航空学`；其他顶层 mods 文件分别为 157/73/200 个，哈希、大小和修改时间均未变。本轮未重建 ARM64/Linux 包。
- 用户确认崩溃来自旧版 0.3.2 报告：直接崩溃点为 JVM C1 编译线程，字体日志不能证明因果；没有修改当前字体代码或 Java 配置，也不声称修复了 JVM。
- 详见 [横幅验证与验收](verification/2026-10-23-notification-banners.md)、[包指纹](verification/2026-10-23-notification-banners-packages.json)、[安装记录](verification/2026-10-23-notification-banners-deployment.json)。本轮临时证据收工时归档到 `D:/AtomChat-Backups/2026-10-23-notification-banners/closeout-evidence/` 后移入回收站；部署备份与长期视觉证据保留。用户整体验收不扩大为多人专项、不同 GPU 整合包帧耗或 ARM64/Linux 实机验收。

## 历史基线：0.4.0-preview 实时模糊与四组目录

- HUD 与面板横幅保留原有不透明浮动通知材质、下落动画和共享队列；仅修复跳转图标的强调色对比色。
- 面板背景模糊改为每帧刷新；步进箭头 hover 使用全局渐变。
- `atomchat/` 顶层收为 `client/`、`cache/`、`server/`、`backups/`；客户端个人目录首次启动创建，旧目录自动校验迁移。
- Forge/NeoForge 各 1467 项、Fabric 1479 项测试，0 失败/错误，各 2 原有跳过；九包完成构建与一致性校验。
- 已备份并部署三端 Windows x64，其他 193/432/215 个文件未变。改动已提交到 `main`；未推送或公开发布，部署代理未启动或关闭游戏。
- 见 [本轮验证](verification/2026-10-23-0.4.0-preview.md)、[包指纹](verification/2026-10-23-0.4.0-preview-packages.json)、[安装记录](verification/2026-10-23-0.4.0-preview-deployment.json)。

## 0.3.3 兼容修复与个人数据迁移

- 已按 Forge 实测反馈修复 Quark 入场延迟显示、外部模组自己的物品分享被错误丢弃、FTB Teams 嵌套系统通知误识别；root/detail/chip 动画期间锁定指针，并在释放时纯取消按下态，作者信息使用折叠点阵标题。
- 用户批准个人数据根目录为与 config 同级的 `atomchat/`。常用语、签名、屏蔽名单拆至 `client-data.json`，素材/历史/预设/缓存/诊断图及旧 atomchat-data 迁入同根；校验备份后退休旧副本，冲突/失败提示、原文件保留、备份去重、拒绝链接/NTFS junction。服务端只分发明确的 server-emotes。
- 最终三端 `test build --offline --no-daemon`：Forge/NeoForge 各 1435 项，Fabric 1447 项，0 失败/错误，各 2 项原有跳过；Windows junction 隔离回归实际通过。独立审查发现 5 项 P2，已补回归并修正；后续独立复核因 429 重试耗尽未完成，不声称二次复核通过。
- 三加载器 × Windows x64 / Windows ARM64 / Linux x64 九包通过 native/版本/资源、测试代码未入包及同加载器应用 class/assets 一致性校验；构建临时目录已在收尾时移入回收站，见 [指纹](verification/2026-10-23-mod-compatibility-packages.json) 和 [验证记录](verification/2026-10-22-mod-compatibility.md)。
- 已依用户自动部署授权替换 `D:/Myworld/.minecraft/versions/1.20.1-main/mods/atomchat-Forge-1.20.1-0.3.3-windows-x64.jar`，SHA-256 `a3acee0b1a0d8f49166210b0675a95fd25188db0a35e482e3ecf43fbbc11555e`；旧包备份为 `D:/AtomChat-Backups/2026-10-23-forge-compat/20261023-004808-462887/atomchat-Forge-1.20.1-0.3.3-windows-x64.jar`（旧 SHA-256 `6213407c68082b065ee65818fff09fcc06c779fd074ebdbd137608ee7852d258`），其他 193 文件哈希/大小/修改时间不变，modId=atomchat 只有一份。
- 代理未启动游戏、未修改玩家图片或聊天记录；迁移在下次启动新版时发生。Quark/FTB 共装实机与 GPU 验收仍待用户复测。该轮记录形成时未提交、推送或发布，相关源码已随 0.4.0-preview 提交归档；2026-10-22 初始候选和 0.3.2 基线材料不代表当前续修已实机验收。

## Skija / Windows ARM64 迁移

- 用户授权尝试升级以支持 Windows ARM64；Skija 现钉 0.143.18（仓库根单一定义），types 0.2.0，模组版本仍为 0.3.2。已适配字体、PathBuilder、ColorType 与 GPU flush 接口。
- 三加载器 × Windows x64 / Windows ARM64 / Linux x64 九包均构建，文件名统一以系统与架构结尾；完整测试 NeoForge 1377 / Fabric 1389 / Forge 1377，均 0 失败、0 错误，各 2 原有跳过。
- 九包 native/登记/版本/资源与同加载器应用内容一致性通过，Windows/WSL Linux x64 native CPU 冒烟通过；独立审查四项 P2 已修复并复查通过。详见 [迁移验证](verification/2026-10-21-skija-windows-arm64.md) 与 [包指纹](verification/2026-10-21-skija-packages.json)。
- 候选包集中于 `.work/skija-upgrade/dist/`。用户已反馈所部署 Windows x64 候选渲染正常，并授权三加载器改动提交、推送。该反馈不代表 Windows ARM64 实机、Linux 新版 GPU、其他加载器运行或量化性能已逐项验收。
- 已按用户授权部署到 Windows `1.21.1-CCB` Fabric 实例：`atomchat-Fabric-1.21.1-0.3.2-windows-x64.jar`，SHA-256 `5bcd0e33cc13dd06e4ebd3c97114ff5b3a5e374d12aa39634b7f7a4d0c238974`。旧包已备份，其他 73 个文件哈希/大小/修改时间不变，只有一个 AtomChat；由用户启动并完成上述 x64 渲染验收。
- 本轮仅提交、推送源码，不打 tag 或发布；具体完成状态以 Git 查询为准。下文旧六包与旧 CCB 哈希是升级前已验收基线。商店正文与正式发布说明未同步此次候选。

## 项目与验收

- 仓库 `D:/AtomChat-Main`，分支 `main`，远端 `origin` 为 `NoWordz/AtomChat-Mod`；三端为 Fabric 1.21.1、NeoForge 1.21.1、Forge 1.20.1，源码版本为 0.4.0，下文旧版本记录为历史基线。
- 用户已确认图片预览/过滤、半屏与面板外关闭均验收通过，授权提交、推送和清理旧轮次材料；本次不打 tag 或发布。
- 图片预览支持平滑淡入、鼠标锚点滚轮缩放与左键拖动；三种弹层统一裁切，保存预设与默认主题单一选中，公屏系统/玩家过滤持久化。见 [预览与过滤验证](verification/2026-10-20-preview-and-filter.md)。
- 半屏模式位于外观→调整→布局，左、上、下贴边，顶底栏贴边并去掉手机外环。原宽度滑条分别保存手机/半屏宽度，切换及重载后恢复；内部卡片、气泡和主题保留。
- 左键点击面板外世界画面正常关闭并消费事件；拖动移出面板不关闭。伸出面板的原生命令补全框仍可点击，弹层打开时不激活底层补全。
- 半屏应用个人预设不覆盖手机宽度；手机应用预设保留原宽度行为。详情见 [半屏方案](superpowers/plans/2026-10-20-half-screen.md) 和 [半屏验证](verification/2026-10-21-half-screen.md)。

## 最终验证与部署

- 三端完整 `test build --offline --no-daemon`：NeoForge 1375 / Fabric 1387 / Forge 1375，均 0 失败、0 错误，各 2 项原有 golden/benchmark 跳过；独立审查发现的两项 P2 已补失败回归并修复，复查无阻断。
- Windows/Linux 六包已构建；对应 native、版本、资源及同加载器 class/assets 一致性通过。收工前再次核验包内容、CCB 安装包和旧包备份哈希；没有重复游戏测试或性能测量。
- seams 125/71、targets、孪生 70 对/未归类 0/陈旧 0、日志 262/违规 0、bare 471/505 及 `git diff --check` 通过。
- CCB 安装：`D:/Myworld/.minecraft/versions/1.21.1-CCB/mods/atomchat-Fabric-1.21.1-0.3.2.jar`，SHA-256 `a3c59c8baa0cac9c41a6c11ae24eddd82f4cce1020f66c79f39b21c71c01e244`。
- 原已验收包 `43ae7c6a…` 保留在 `D:/AtomChat-Backups/2026-10-21-half-screen-CCB/111741-540159/`；部署时其他 73 个文件未改动，代理未启动游戏，随后用户反馈验收通过。

## 仍有效的约束与待办

- shared 为公共逻辑；official/Fabric 同名源码按映射等价维护，修改公共面须跑 seams、targets 与孪生检查。
- 玩家档案以服务端认证身份授权，按世界保存；头像图片先持久化再发布元数据。保留 [同步约束](superpowers/plans/2026-10-11-profile-sync.md)、[同步验证](verification/2026-10-12-profile-sync.md) 和 API 探针。
- 消息反应的实际内容键机制与边界以 [反应验证](verification/2026-10-12-reactions.md) 为准；过期的指纹/回执实施方案已清除。
- 多人同步、重连、延迟队列及 GPU 量化性能尚无逐项实机证据；[媒体性能审计](superpowers/plans/2026-10-12-media-performance-audit.md) 中两项真实传输/剖析仍未完成，不将整体验收当作性能测量。
- 延期：反应悬停名单超过 6 人仍只显示剩余人数。WSLg 性能及鼠标锁定未定因，已解决的字体/音效不在本轮重开。

## 资料与清理

- 长期设计见 [design.md](design.md)，玩家/服主/开发者手册见 `docs/wiki/`，商店正文仍由现有工作流引用，保留。
- 已完成旧轮次方案、过期验证图、历史 STATUS、旧审计及散落构建日志按用户要求移入回收站；当前两轮 0.3.2 方案/验收记录、有效协议与未完成审计保留。
- 临时证据已按逐文件哈希归档到 `D:/AtomChat-Backups/2026-10-21-closeout/`，历史 `.work` 路径从归档查阅；候选六包、已安装包和旧包备份保留。
- 本轮 `.work/` 构建与部署临时目录、`logs/` 运行日志已移入回收站；长期验证文档、视觉证据、包指纹和部署记录保留在仓库。
