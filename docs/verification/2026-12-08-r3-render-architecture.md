# AtomChat r3 渲染架构与实测边界

2026-12-08。AtomChat 对照已发布的 `v1.0.0-Preview.r2`（`7d1bd0a3`）与 `codex/r3-render-integrated`（`447e15fd`）。AtomLib 对照发布 0.8.2 的源码 `fd4c2a7` 与同名整合分支的 0.8.3 源码 `a298f0a`。成品、实验与当前整合包各用各的回执。

## 默认路径与可选项

| 层 | 发布基线 | 整合候选 |
| --- | --- | --- |
| AtomChat OpenGL | r2 模糊通道按原方式恢复 FBO 和视口。 | r3 减少重复恢复，分别保留读写 FBO，绑定相同时共用一次恢复。原生 GL 聊天 HUD 和 GPU 行图集只接 1.21.1 Fabric，默认关闭。 |
| AtomChat Vulkan 26.2／26.3 | r2 使用独立世界快照，模糊内层和界面墨迹分别绘制，原版合成保留宿主 Alpha。 | 稳定尺寸复用 AtomChat 的 Kawase 模糊中间目标，连续拉尺寸使用当帧目标，并复用透明快捷栏遮罩 Shader。在库提供可选入口时，普通面板默认借入宿主输入、限区物化并合并提交。关场、遮罩及独立卡片模糊保留原采样路径。限区无效时回到全尺寸物化，缺少可选 API 时沿用原捕获和提交，最低前置仍为 0.8.0。 |
| AtomLib OpenGL | 0.8.2 默认使用精简状态捕获，覆盖全部可用纹理单元。`fastState` 已有，默认关闭。 | 0.8.3 增加分段诊断和可选的 DSA 索引读取，仍覆盖全部单位。只用于具备所需能力的 Skija 边界，外部纹理和旧驱动用原查询路径。索引读取默认关闭。 |
| AtomLib Vulkan 26.2／26.3 | 0.8.2 的世界快照有独立提交，各 Skija 输出分别提交和交还。 | 0.8.3 在原像素网格内物化模糊源，分开保留 blur 与 ink 两张输出。有效批次检查一次 Skija submit 后才交还纹理，原版随后按原层顺序合成。跨原生边界会先结束批次，期间宿主颜色改写后重新复制。来源 Surface 的额外复用、快捷提示限区及两种墨迹留存仍需手动开启。 |

[OpenGL FBO 恢复](../../platforms/1.21.1-fabric/src/main/java/com/atom/chat/render/PanelBlurRenderer.java) · [Vulkan 普通面板能力入口](../../shared/fabric-26x/src/main/java/com/atom/chat/render/VulkanBackdropSource.java) · [AtomLib 批次与失败约束](../../../../atomlib-r3-render-integrated/AtomLib/docs/vulkan-gui-batch-experiment.md)

## 实测与像素范围

- 正式 r2→r3 对照固定同一端的发布 AtomLib 0.8.2，r3 使用较早的交付源码 `33a2624f`。1.20.1 和 1.21.1 Fabric 的文字稳态整帧 p95 两对均下降。26.3 HUD 整帧 p95 为 3.436→3.364 ms、3.309→3.236 ms。26.2 的 30 秒媒体回放去掉首秒后，整帧 p95 为 4.558→5.107 ms，r3 的 8,408 帧中无超过 16.667 ms 的帧。这只覆盖单机和内存图的短回放。[正式对照汇总](../../../../atomchat-preview-r3/AtomChat-Main/docs/verification/2026-12-07-atomchat-preview-r3.md#2026-12-08-调整后的性能收尾) · [26.2 媒体逐帧摘要](../../../../atomchat-preview-r3/AtomChat-Main/build/r3-final-media-soak/1208-051656/frame-windows.json)
- 组合提交实验固定借入和限区，关闭额外的来源 Surface 复用。26.3 热开渲染 p95 四对均降 7.76%–22.80%，编辑器整帧两对改善、两对回退。26.2 的热开和编辑器整帧各有一对回退。计时包早于画笔异常恢复修订。修订后另用 26.2 偶数、26.3 奇数视口做原生复测，各七场景、四平面合计 115,953,712 字节零差。两端都见证注入异常后继续绘制，普通双层显式 Skija 提交从两次降至一次，中途宿主改写时仍分批。[26.3 计时](../../../../atomchat-r3-shared-capture/AtomChat-Main/build/r3-vulkan-borrowed-world/region-interleaved-263-1208-044525-combined/comparison.json) · [26.2 恢复像素](../../../../atomchat-r3-shared-capture/AtomChat-Main/build/r3-vulkan-shared-capture/runs/borrowed-region-262-even-050017-combined-comparison.json) · [26.3 恢复像素](../../../../atomchat-r3-shared-capture/AtomChat-Main/build/r3-vulkan-shared-capture/runs/borrowed-region-263-odd-045743-combined-comparison.json)
- 索引查询在实际 GL 回放每帧由 274 减至 241 次捕获调用。1.21.1 同进程文字和 HUD 路径 p95 变化均小于 0.3%。纯文本 Vulkan 留存的 `fb7384bb` 在 26.3 原生零差，动画 HUD 的两对整段 p95 一升一降，首个可见新消息帧均变慢。上述可选项收益单列。额外来源 Surface 复用也单独通过两端像素对照；与组合提交同时开启的原生证据仍待。[GL 索引归因](2026-12-07-atomchat-preview-r3.md) · [留存 HUD 正序](../../../../atomchat-r3-vulkan-region/AtomChat-Main/build/r3-vulkan-retained-text-hud-reservation-gate/26.3/runs/gate-pair-1/pair.json) · [留存 HUD 反序](../../../../atomchat-r3-vulkan-region/AtomChat-Main/build/r3-vulkan-retained-text-hud-reservation-gate/26.3/runs/gate-pair-2-reverse/pair.json)

## 本机交付

AtomChat `447e15fd` 八端按正式 AtomLib 0.8.0 输入构建，安装件的布局和裁切双语资源、依赖元数据、设置资源以及 SHA-256 已核对。AtomLib `a298f0a` 的 26.2／26.3 Fabric 0.8.3 JAR 已通过 `distributionJar verifyArtifact`。0.8.3 的清单发布号随构建版本迁移，原生文件来源和校验值沿用 0.8.2。

已替换八套 AtomChat，并在 26.2 专用 AtomChat 实例和 26.3 实例换入 AtomLib 0.8.3。其余六套保留原前置。十个安装件和十份旧包备份均经过安装后独立 SHA-256 读回。整合包未启动游戏或重跑 GPU 像素、性能对照。此前的时间和像素记录仍对应各自列明的实验包。

[AtomChat 交付与离屏截图](../../build/r3-ui-deploy/) · [26.2 构建校验](../../../../atomlib-r3-render-integrated/AtomLib/build/r3-ui-deploy/26.2-fabric.log) · [26.3 构建校验](../../../../atomlib-r3-render-integrated/AtomLib/build/r3-ui-deploy/26.3-fabric.log) · [本机部署回执](/D:/AtomChat-Backups/2026-12-08-r3-ui-deployment/20261208-142042-708816/deployment.json)
