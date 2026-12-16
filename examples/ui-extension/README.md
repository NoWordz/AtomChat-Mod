# AtomChat 会话扩展示例

示例 0.2.0 要求 AtomChat 1.2.3 或更高版本和配套 AtomLib。聊天列表包含两个折叠组和一个按会话权限开放的频道。发送按钮旁的会话按钮打开控制页，点击头栏状态点切换本地登录状态。图标延迟到图形库准备好后创建。

### 客户端扩展入口（com.atom.chat.api.ui）

每个按钮独立选择反馈方式，可以混用：

- 标准图标：头栏用 `ChatHeader.Button.icon(path, action)`，下栏用 `new ComposerUi.Button(path, action, shape)`。宿主管理图标尺寸、配色、悬停、按压和涟漪
- 自绘图标、跟随 AC 动效：头栏用 `new ChatHeader.Button(painter, action)`，下栏用 `new ComposerUi.Button(null, action, shape, painter)`。示例的状态点使用此模式
- 完全自绘：在上述两个自绘构造器最后追加 `ComposerUi.Feedback.CUSTOM`。宿主只负责布局和点击，附属按 hover、pressed 自行绘制图标、背景、高亮与动效。画布原点为槽位左上角，绘制裁剪在槽内。注销用对应注册表的 unregister(id)

- 见 SessionExample：用 ComposerUi.buttons().add 和 Position.before(ComposerUi.SEND_BUTTON) 在发送前插入按钮。ChatHeader.buttons() 提供 BACK 和 FILTER 锚点。使用带模组命名空间的 ID，可排序、隐藏、替换和自绘，布局与点击由宿主处理。
- ChatEditor.FACTORIES 注册编辑器工厂，首个生效。通过 Host.update 同步文字、光标及选区，用 focus 管理焦点、submit 提交。实现 draw、key、character 和 pointer，ime 返回虚拟界面中的候选框定位区域或返回 null 自管。close 释放资源。只接管会话输入，不替换其他页面的文本框。
- EntityChat.resolvers() 注册发言者解析器，仅在有可靠作者信息时返回带 UUID、类型和显示名的 Speaker 与正文，否则返回 null。EntityChat.avatars() 注册头像适配器，提供 face 或 draw。不要按同名推断身份。第三方模组的模型与纹理适配由附属提供。

## 构建

从仓库根目录使用 JDK 25 构建。示例是独立 Gradle 工程，宿主 JAR 和加载器只作为编译依赖。使用 `26.2-fabric` 的 wrapper 也可以构建其他目标。

```powershell
.\platforms\26.2-fabric\gradlew.bat -p .\examples\ui-extension --no-daemon build `
    '-Ptarget=26.2-fabric' '-PatomchatApi=C:\absolute\path\to\candidate-atomchat.jar'
```

`-Ptarget` 可选 `1.20.1-forge`、`1.21.1-neoforge`、`1.21.1-fabric`、`1.21.11-fabric`、`26.1.2-fabric`、`26.2-fabric`、`26.3-fabric`。每次传入相同目标的宿主 JAR。示例产物位于 `build/<目标>/libs/`。

## 复制当前可见正文

右键一条普通玩家文字消息，选择「复制可见正文」。连续点选同一玩家的两条不同消息，分别核对剪贴板中的正文。启用 Markdown 后，检查复制结果是否与排版后的正文一致。试用时请避免覆盖重要剪贴板内容。

Right-click a player text bubble and choose **Copy visible text**. Try two messages from the same sender. Each click copies the selected body with the current Markdown presentation. The callback receives no signature or chat history.

## 在游戏里回放

1. 进入世界，打开 AtomChat 的聊天列表。确认「连接」组在公屏之后，「会话频道」组在私聊之前。进入「会话控制」，状态为游客。公私聊的工具菜单也能打开它。
2. 点击「本地登录」，返回列表并展开「会话频道」。打开「成员频道」，发送一条示例消息，观察计数。
3. 在频道内设为只读。频道仍然能打开，发送按钮消失。点击「恢复发送权限」，发送按钮和原有计数恢复。
4. 在频道内撤销权限。重新打开列表时成员频道入口消失，旧详情失效。通过会话控制重新登录，计数从零开始。
5. 重复登录后在频道内断开。会话控制提供「以游客身份重连」。重连后需再次本地登录才可见成员频道。

登录、撤权、断线和消息都在附属自己的会话对象中模拟。示例消息不会向 Minecraft、公屏或外部服务发送。
