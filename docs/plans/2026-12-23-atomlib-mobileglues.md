# AtomLib 独立方案：Android MobileGlues / ANGLE 进世界原生崩溃

目标：在保留 Skija 绘制和宿主 GL 状态恢复的前提下，查明并修复事发组合的原生崩溃。独立于 AtomChat 消息修复，不要求安装附加模组。本文随反馈存放，实施在 AtomLib 正式工作区。基线为 v0.11.5 / 6b595b1（main，atomlib-win-skija-mc-gl/AtomLib），不是 D:/AtomLib 的旧检出。以下行号相对此基线。

## 证据和边界

- latest_game(1) (1).log:255–256、650–652、1183 起：AtomChat 1.2.4、AtomLib 0.11.5、Android ARM64、Mali-G76，GL_VERSION 为 4.0.0 MobileGlues 2.0.1·Dev1，GL_RENDERER 同时出现 ANGLE、OpenGL ES 3.2 和 Vulkan。游戏实际选择 OpenGL，不能因字符串包含 Vulkan 而走原生 Vulkan 分支。早先片元着色器报错后仍进入世界；创建 Skija GL 上下文后 PID 6004 在 libGLESv2_angle.so+0x2651b4 发生 SIGSEGV。
- mgfix1 源码中的 AtomChatMobileGluesGlStateMixin 在 close 重定向 GL33C.glBindTexture，跳过 34037（0x84F5，GL_TEXTURE_RECTANGLE）。作者报告有效，但 require=0 允许未命中；MGFIX1.md 引述的 hs_err_pid6004.log 不在已给附件内。故障地址一致支持排查方向，不能单凭此证明调用参数、具体边界或着色器根因。不能把 Android、Pojav、Mali 或 ANGLE 单独视为不支持矩形纹理的证据。

## 正式版调用链与八端范围

相对 platforms/shared/src/main/java/com/atom/lib/client/render/：SkijaRenderBridge.java:194、210、389、520、617 在上下文操作、绘制及关闭等路径使用完整或 Skia 快照。GlStateScope.java:73–85、148–159、364–391 选择成对的目标和查询枚举，:415 起按单元保存，:634 按偏移恢复。只改 close 会保留对不兼容目标的查询；只改 Skia 路径会遗漏完整边界。

| 边界 | 0.11.5 行为 | 候选变化 |
| --- | --- | --- |
| FULL | 多个纹理目标，包含矩形 | 仅已确认不兼容时成对去掉矩形目标与查询项 |
| SKIA | 2D、矩形、按扩展加入 external | 同一判定；保留 external、采样器与单元数量 |
| VANILLA_ITEM_MODELS | 2D、立方体、缓冲区 | 原样保留，验物品与高单元 |
| UNIT_ZERO_2D | 仅单元 0 的 2D | 原样保留，验嵌套恢复 |

八端按下表逐端记录实际加载的库版本、图形后端、启动和绘制结果。共享源码不代表设备表现相同。

| 目标 | 验证重点 |
| --- | --- |
| 1.20.1 Fabric、1.20.1 Forge | 两个加载器分别启动，验旧端 GL 宿主状态、物品和聊天叠加 |
| 1.21.1 Fabric、1.21.1 NeoForge | 分别验窗口重建、界面切换、第三方绘制前后状态 |
| 1.21.11 Fabric、26.1.2 Fabric | 各验 GL 上下文首次创建、重进世界和释放；1.21.11 另作 Android 对照 |
| 26.2 Fabric、26.3 Fabric | MinecraftRenderBridge.usesVulkan 分流，分别验 GL 和原生 Vulkan；26.3 先复测原机 MG，原生 Vulkan 不得查询 GL |

## 实施顺序

1. 固定同一测试设备、驱动、启动器、依赖、渲染模组和新建测试世界。收集完整 hs_err、前后日志与实际加载版本。在未修改版复现，核对崩溃线程 Java/native 栈是否经过 GlStateScope.close 和 glBindTexture。若缺原报告，使用仅调试构建的边界、单元、target 记录及符号栈交叉验证；不在正式进程主动绑定可疑目标试错。若指向其他调用，停止本方向，按实际栈重新定位。
2. 在已复现环境做单变量对照：原版、仅按附件策略跳过恢复的诊断版、同时排除查询和恢复的候选版。记录实际命中的边界、是否仍崩、聊天和原版画面。禁用 AtomChat、关闭 Skija、换渲染器或同时换 Module-Shop 都不能作为修复通过依据。拿不到原机时仅提交候选证据，保留真机待验。
3. 证实后先补失败用例。优先复用运行时已有的图形环境识别；若没有可靠能力信号，首版限定为已验证的 MG 版本与 ANGLE/GLES 组合，结合真实 GL_VERSION 和 GL_RENDERER，不能只读启动器环境变量或桌面 GL 版本号。未识别环境保持原路径。按当前上下文和 GLCapabilities 复用结果，重建时重判，首次命中记一次原因，不每帧查字符串或分配数组。
4. 在 GlStateScope 选择快照时同步筛选 target / binding，不修改共享静态数组。查询、验证、恢复和扁平数组步长使用同一份选择。保留活动单元、采样器、OES external、异常恢复、线程检查、嵌套顺序和现有性能优化。若实际驱动允许宿主使用矩形纹理，须证明跳过后不会泄漏状态，否则缩窄或撤回该策略。不要跨模组 Redirect，不吞 GL 错误，不改着色器。
5. 在 AtomLib 独立构建测试包，由未改动的 AtomChat 加载，核对运行时确为候选库且没有 mgfix1 注入。保留正式库作对照。若发生桌面回归、状态泄漏或同栈复崩，撤回候选选择逻辑并恢复测试依赖，不连带回退聊天改动。

## 验收清单

- [ ] 配置选择测试覆盖真实 MG 字符串、普通 Android、桌面 GL、非 MG 的 ANGLE、其他 MG 版本、无信息和上下文切换。断言目标与查询逐项配对、偏移正确、其他目标的相对顺序不变，正反两套用例都执行。
- [ ] 复用 GlStateScopeTest 与 SlimSnapshotEvidenceTest，保留桌面真实矩形纹理预绑定和恢复断言。检查完整与 Skia 两路在命中时均没有矩形查询或绑定；异常退出、嵌套、单元切换、外部纹理、物品边界和窗口重建后状态正确。不要在不支持的真机上为测试而创建矩形纹理。
- [ ] 原机同配置冷启动、进世界、聊天 HUD、打开面板、滚动、图片和物品、切世界、退出重进、关闭客户端；记录前后栈、策略命中和画面对照，确认无同栈崩溃且仍实际绘制。着色器报错单列，不混入通过结论。
- [ ] 八端逐项登记构建、桌面 GL 实跑、适用的 Vulkan 实跑、Android 机型及未覆盖项；比较原有 GL 调用计数与帧耗时，集中独审环境判定、缓存失效、状态完整性和回滚。模拟器或桌面测试不能代替原机验收。
