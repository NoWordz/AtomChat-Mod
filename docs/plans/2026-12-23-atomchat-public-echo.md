# AtomChat 自身公聊重复气泡与系统栏副本：八端修复方案

基线：AtomChat v1.2.4 / 79304fcf。状态：源码调研完成，尚无事发服样本，未改运行逻辑。验收对象是一条实际发送对应的聊天记录，不是画面上恰好只剩一行。

## 先确定多出的那条从哪来

附加模组 chat-duplicate-diagnostic 的 ChatStoreMixin 在 add 入口按自身标记或冒号前包含用户名、正文和默认 3 秒窗口取消写入，最多记 64 条。它能遮住多种原因造成的重复，不能证明发了两包，也不能证明服务器插件有错。仓库的 ChatStore.add 即便返回 folded=true 仍保存历史，附加模组直接返回会丢历史和关联动作。不要移植此钩子、全局文本缓存或改用快捷键发送。

以 26.3 为例，以下三个位置须分开观察：

1. SendPipeline.java:152–172 先 sendChat，再在非命令且 ReactionClient 未启用时登记 OutgoingMessages.sent 并保存 LocalEcho。记录实际发送次数、是否走本地气泡分支，不能假设总有本地气泡。
2. ChatHudMixin.java:270–306 处理已接受消息并暂存 HUD 展示；:345–408 经过结构化解析、私聊、配置模板、组件和文本回退；:463–491 只有 publicEchoEligible 才尝试 reconcile；:722–724 系统分支独立写入。系统通道可以承载玩家聊天，最终系统行也可能是合法通知，不能混为一谈。面板替换成功不代表 HUD 没有第二条原生行。
3. shared/src/main/java/com/atom/chat/chat/OutgoingMessages.java:18–80 按发送者 UUID、会话、正文及唯一性匹配，成功替换原 ID 并消费一次。第二次广播可能已无候选；弱身份即使解析出本机名也不确认。现行入口是 OutgoingMessages，不启用旧 PublicEchoTracker。

## 八端入口清单

依据 versions/targets.json、各端 build.gradle、实际 ChatHudMixin 的插入与绑定方法。表中均为 platforms 下目录；行号指公聊 reconcile。共八端、七份入口，不能只测一份共享类。

| 目标 | 捕获与绑定 | 必查差异 |
| --- | --- | --- |
| 1.20.1-forge | official，ModifyVariable，:449 | 带 tick 和 refresh 的 addMessage 返回后绑定，刷新、换行不能当新包 |
| 1.20.1-fabric | build.gradle:26 起引用上行源码 | 分别验 Fabric 注册、混入及刷新，不复制 Forge 文件 |
| 1.21.1-fabric | Yarn，ModifyVariable，:452 附近 | Text、MessageSignatureData、MessageIndicator、ChatHudLine；独立 SendPipeline 与测试源 |
| 1.21.1-neoforge | official，ModifyVariable，:447 | client.GuiMessage 入队，核对加载器取消或改写后的可见组件 |
| 1.21.11-fabric | src/renderComparison，WrapOperation，:474 | client.GuiMessage，无 26.x 的显式 source 参数；核对实际构建选中的源码集 |
| 26.1.2-fabric | WrapOperation，:483 | multiplayer.chat.GuiMessage，显式 GuiMessageSource，分别回放 PLAYER 与系统通道 |
| 26.2-fabric | WrapOperation，:490 | 同上，独立验证队列绑定、签名删除和延迟显示 |
| 26.3-fabric | WrapOperation，:490 | 事发版本，先做完整收发对照，再复用相同样本到其余七端 |

前三个 official 旧端（两种 1.20.1 和 1.21.1 NeoForge）取 layers/mapping/official 的 SendPipeline；Yarn、1.21.11 和三个 26.x 各有发送实现。平台只负责保留来源、签名、组件和会话信息；若确有共同判断，放在共享层。不要批量替换 Mixin 描述符。

## 实施顺序与停止条件

- [ ] 先在隔离的 26.3 环境关闭附加模组，分别录制单发、主动同文双发、另一人同文、系统通知。优先使用已有 debug 的 capture、chat.route、chat.echo 和按需开启的 RawChatCapture。对齐发送、入站包类型与次数、原生插入、发件证据、资格、候选数、替换结果、最终消息 ID 与 HUD 行。receipt 是本次捕获序号，不是服务器事件 ID。缺字段才补调试日志，只记录分支和局部编号，不默认采集正文。保留脱敏组件结构、样式和相等关系。
- [ ] 用同一组输入在原版、仅 AtomChat 加依赖、再加附加模组三组比较。未知插件时先构造下表的独立回放，写出修复前失败的行为断言。模拟样本只能证明对应分支；拿不到能区分原因的样本，不放宽匹配。

| 实测分支 | 最小改动 | 不允许的推断 |
| --- | --- | --- |
| 一次操作触发两次真实发送 | 追到重复提交的输入事件，在该入口修，保留两次独立按键 | 用接收去重掩盖双发 |
| 一次入站触发两次处理，或只有 HUD 重复 | 在对应端消除二次捕获或重复绑定，保持原生调用一次和正常刷新 | 以对象、tick 或正文跨事件去重 |
| 一次本地气泡加一次回显，结构证据在转换时丢失 | 在 MessageHandlerMixin / ChatPipeline 到 SenderMeta 的首个丢失点保留已证实的身份、原文和公聊资格，沿用 reconcile | 给所有系统包、ENTITY 或模板自动授予公聊资格 |
| 已确认后又收到同一公聊事件 | 先检查 NativeMessageSync、删除及 HUD 历史；仅在能证明同一原生事件且无更新语义时复用已有记录，避免第二次通知。若需索引，随原生记录删除、淘汰、断连失效 | 两包同文、同 UUID 或时间近就视为重放 |
| 公聊加无关联标识的系统副本，或纯文本装饰行 | 保留原文。取得真实组件后，只有能独立证明是同一公聊事件才走上行；否则记录兼容边界 | 抹掉包含自身名字的公告、审核结果、队聊、私聊或跨服消息 |

- [ ] 不改变 IdentityEvidence.confirmsIdentity 的 NATIVE / ENTITY / TRANSLATION 集合。保留签名原文优先、普通匹配 10 秒、显式关联最长 120 秒、32 条待确认及 32 条淘汰记录的歧义保护。多候选不按先后强配，超时、替换失败、身份冲突不静默吞行。已确认行保留 ID、时间、服务端富文本、签名及反应绑定。
- [ ] 每端先跑实际源码集中的 OutgoingMessagesTest、MessageCaptureTest、NativeMessageBehaviorTest、LocalEchoTest；适用端跑 ConfiguredChatRolesTest，核对 XML 中实际执行和跳过项。复用 official 与 Yarn 测试；补平台入口回放，覆盖 paper:raw、minecraft:raw、未知 raw、team、TrChat、NCR、私聊、图片引用、卡片、撤回、断线重进和 ReactionClient 两种状态。历史兼容记录不等于本次通过。
- [ ] 验收单发：已证明同一事件时一条历史、一个面板气泡、一次 HUD 展示，无重复提醒或未读，重载历史后仍正确。主动双发必须保留两次真实发送和记录，防刷开关仅按现有规则折叠；歧义时检查未错误确认。其他人同文、合法系统通知逐条保留。测试同时断言记录和展示，不只数气泡。
- [ ] 八端分别记录目标、样本、修复前后结果、执行/跳过、客户端混入与真服证据。用 tools/frontend_contract_ci.py build-local <本地 Maven 目录> --delivery-root D:/AtomChat-Main 核对八端输出，构建不能替代行为测试。集中独审差异、误删与真实调用链；任一误删就撤回对应新判断，沿用旧路径。事发服未复测前只能标为候选修复。
