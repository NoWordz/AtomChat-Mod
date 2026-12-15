# AtomChat 会话扩展示例

在 AtomChat 聊天列表添加两个折叠组和一个按会话权限开放的频道。示例使用附属本地的会话状态。示例 0.2.0 要求 AtomChat 1.2.1 或更高版本，图标延迟到图形库准备好后创建。安装对应目标的 AtomChat 候选包和配套 AtomLib 即可试用。宿主需包含 `ConversationUi` 和三参数 `NavigationUi.Page`。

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
