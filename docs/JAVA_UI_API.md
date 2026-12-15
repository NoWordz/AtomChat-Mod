# AtomChat Java 界面扩展指南

本文适用于 AtomChat 1.2.1 开发版，目标配置见[版本表](../versions/targets.json)，实测范围见[兼容验证](verification/2026-12-13-atomchat-v121-compatibility.md)。把对应的 AtomChat JAR 加入客户端附属 Mod 的编译依赖。Fabric 使用构建工具重映射正式 JAR。使用 Skija 图标或画布的示例以主模组所用的 Skija 版本编译，运行时由主模组提供。

## 注册时机和顺序

在客户端初始化期间注册界面扩展，供屏幕首次打开时使用。以 `your_mod:feature` 形式命名自己的项目和变更。每个界面区域独立注册，目标 ID 可以指向内置项或另一个附属的项。用 `add` 加入、`remove` 移除、`replace` 替换，或者用 `move` 调整顺序。替换保留目标 ID，便于其他附属继续把它当作顺序锚点。

同一个目标收到多份变更时按变更 ID 排出固定顺序。相对位置随其锚点一起移动，缺少锚点时保留当前位置，新加入项的当前位置是末尾。把多项相对位置写成相互依赖的循环会得到一个确定的排序，建议用实际目标组成单向顺序。需要更新已打开界面的附属按该界面的生命周期重建快照。

## 1.2.1 的消息动作

在客户端初始化时注册。右键普通文字气泡并点选动作时，回调只能通过这个接口读取该条消息的展示正文或复制它。原有 `ContextMenuUi` 继续提供按玩家或菜单范围触发的操作。

```java
import com.atom.chat.api.ui.MessageActionUi;

final class VisibleCopy {
    private final MessageActionUi.Registration copy = MessageActionUi.register(
            "my_addon:copy_body", "my_addon.copy_body", MessageActionUi.Icon.COPY,
            MessageActionUi.Context::copyText);

    void unload() {
        copy.close();
    }
}
```

- ID 用附属自己的命名空间，`atomchat:` 留给宿主。翻译键放在附属语言资源中，例如简中「复制正文」、英文 “Copy text”。`COPY`、`QUOTE`、`SAVE` 只决定图标。宿主负责尺寸、裁剪、滚动和点击。
- 消息动作按 ID 排序，菜单打开后注册的动作要在下次打开时才出现。关闭注册句柄可停用旧菜单中的动作。不同代的同名注册互不替代。
- `context.text()` 是当前气泡的正文字符串，保留显示中的过滤结果和 Markdown 展示内容。接口不提供原始组件、签名、历史列表、草稿或执行命令的能力。请勿保存上下文或在其他线程调用它。它只在本次回调内有效。
- 消息被替换、撤回、离开当前会话或不再可见时，过期操作不会将正文交给附属。系统行、图片、卡片、教程以及受保护口令不通过这个入口提供内容。HUD 保持现有交互方式。
- 回调出现可恢复的异常时，宿主记录动作 ID，其他菜单项仍可使用。此约定限制的是接口提供的内容。同进程的第三方 Mod 仍需用户信任。

### 图标初始化

模组构造期间直接创建 Skija 的 `Path` 可能早于 AtomLib 的原生库加载。需要自有图标的旧扩展可将这段初始化移到 `UiContributions.whenGraphicsReady("my_addon:icons", MyAddon::registerGraphics)`。在图形库就绪后由客户端 tick 线程执行一次，先前加载失败时等待恢复。回调抛异常会记录初始化 ID，不自动重试。不要在静态字段中提前创建需要原生库的对象。

见[会话与复制示例](../examples/ui-extension/README.md)和 [JEI 示例](../examples/jei/README.md)。新示例要求 AtomChat 1.2.1。旧附属的二进制接口继续保留，提前直接加载 Skija 的旧包仍可能需要作者更新。

## 可用入口

| 要改的地方 | 入口 |
| --- | --- |
| 输入栏按钮 | `ComposerUi.buttons()`，内置位置 ID 为 `TOOLS_BUTTON`、`EMOJI_BUTTON`、`QUICK_PHRASES_BUTTON`、`SEND_BUTTON`。自定义按钮选择方形或胶囊外观并提供图标。回调通过 `ComposerUi.Context` 读取或编辑草稿、请求宿主发送和打开已注册页面。草稿权限随调用结束或离开原会话失效。 |
| 工具菜单 | `ComposerUi.menu()`。内置菜单项 ID 在 `ComposerUi` 中公开。用翻译键提供菜单文案。选择玩家后打开的子列表由宿主随在线玩家刷新。 |
| 底部导航和自定义页面 | 先 `NavigationUi.registerPage(id, page)`，再向 `NavigationUi.tabs()` 添加页签，或由已有入口打开该页面。页面拿到裁剪后的列表区、滚动位置和虚拟坐标。页面实例在所属 AtomChat 屏幕释放时调用 `close()`。内置根页的 ID 为 `NavigationUi.CHAT`、`PROFILE`、`SETTINGS`。 |
| 设置首页 | `SettingsUi.home()`。用 `SettingsUi.sectionRoute(section)` 定位内置入口，自定义入口使用已注册的页面 ID。 |
| 设置详情的页签和折叠组 | `SettingsUi.tabs(section)` 与 `SettingsUi.groups(section, tabId)`。添加的折叠组可绑定附属自己的开关和保存逻辑。`SettingsUi.rows(section, tabId, groupId)` 可移动、删除或替换组内的单行，也可加入附属开关或说明。无页签的页面通过空的 `tabId` 指定。内置页签和组 ID 用 `builtInTabId`、`builtInGroupId` 取得。 |
| 全局布局和图形 | `ComposerUi.styles()` 替换 `ComposerUi.SPACING` 可改工具键间距和左右留白。 `SettingsUi.homeStyles()` 替换 `SettingsUi.HOME_SPACING` 可改首页格距和边距。按钮、菜单、底部导航和设置入口接受附属提供的 Skija 图标。附属持有图标并在注册有效期间保持原生资源可用。 |
| 本地物品卡操作 | `ItemCardActions.register` 将客户端动作加入物品卡菜单，配合 `ItemCardItems.copyStack` 取得原生物品及其标签或组件。点击前会重新检查动作的可用状态。常规卡片网络动作沿用原协议，本地回调仅由客户端构造。 |

样例附属走真实的 AtomChat 输入、设置和导航入口，并使用已安装的 JEI 查看配方。 [三端示例与构建命令](../examples/jei/README.md)

## 多人服务器账号表单

在服务器的游戏连接就绪、确实需要玩家认证时，由附属调用 `com.atom.chat.api.auth.AccountForms`。把玩家的原生服务端对象交给接口，并为这次操作提供实际的认证回调。

```java
boolean offered = AccountForms.open(player, AccountForms.Mode.LOGIN,
        (username, password) -> accounts.verifyLogin(player, username, password));
```

`accounts.verifyLogin` 是服主自己的后端方法。注册和绑定分别使用 `Mode.REGISTER`、`Mode.BIND`。回调在服务器线程执行，返回成功后玩家表单收起；失败时可以重新输入。密码数组只在回调期间有效，由 AtomChat 清空。回调应直接使用数组，避免把凭据拼进聊天、日志或异常消息。

内置通道要求 Minecraft 已启用连接加密，并且客户端支持表单。若 `offered` 为 `false`，服务器可以继续自己的原有登录流程。离线服附属可通过 `openSecured` 和 `receiveSecured` 接上自己已认证的加密通道，客户端配对的附属用独立 `AccountFormClient` 实例安装 `Port`，在其连接生命周期调用 `receive`、`poll` 和 `disconnect`。两边的通道必须先确认对端身份，再声明可用。附属仍可沿用 `AccountFormScreen` 的预设界面。

## 频道列表和聊天页

- `ConversationUi.items()` 解析聊天首页的根列表。`ConversationUi.PUBLIC` 是原版公屏入口，`ConversationUi.PRIVATE` 是私聊组。用 `ConversationUi.serverChannel(backend, channel)` 取得协商后的服务器频道锚点。
- `ConversationUi.Group` 创建折叠组，`ConversationUi.members(groupId)` 提供组内的有序槽位。私聊玩家槽位可用 `ConversationUi.player(profileName)` 定位。频道或组的标题使用本地资源包翻译键，频道可提供副标题、图标和未读计数。
- `ConversationUi.Channel` 引用 `NavigationUi.registerPage` 注册的路由。给 `NavigationUi.Page` 传可用性判断，可随会话失效或权限撤销隐藏行。页面可用性变化后，宿主释放旧视图，并将正在显示的失效页退回上一个有效页面。附属更新会话快照后调用 `NavigationUi.invalidatePage(pageId)`，防止频道在两次绘制之间撤权、恢复时复用上一会话的页面实例。
- 公聊和私聊的输入栏及工具菜单沿用 `ComposerUi`。媒体、搜索、玩家选择、表情和常用语通过各自的输入栏及菜单入口操作。
- `ContextMenuUi.actions(scope)` 开放气泡、头像和聊天列表玩家卡的菜单动作。可用 `builtIn("copy")`、`builtIn("quote")`、`builtIn("save")`、`builtIn("react")`、`builtIn("mention")`、`builtIn("whisper")`、`builtIn("tp")`、`builtIn("profile")` 和 `builtIn("block")` 定位。槽位随当前消息类型、权限和菜单而变化。物品卡动作也可用注册时的动作 ID 作为锚点。

## 个人、服主界面、HUD 和教程

| 模块 | 扩展入口 |
| --- | --- |
| 个人与其他玩家资料 | `ProfileUi.blocks(scope)`、`information(scope)`、`actions(scope, area)`。通过 `SELF` 或 `DETAIL` 选择页面。内置条目 ID 见 `ProfileUi`。新增动作接收当前查看的资料主体，宿主管理身份和保存。 |
| 服主配置 | `ServerConfigUi.groups(scope)`、`rows(scope, groupId)`。通过作用域定位托管、资源包、模板或编辑子页。附属行可展示说明或执行本地操作。旧配置字段及保存权限沿用服务器规则。 |
| 聊天 HUD、局内通知 | `OverlayUi.layers(surface)`。每个界面的默认层可用 `OverlayUi.builtIn(surface)` 定位。在对应宿主渲染有实际内容的帧中，附属按顺序收到裁剪后的 Skia 画布和边界。附属回调仅在当前绘制调用内使用画布。 |
| 标题与教程文案 | `TextUi.parts(surface, route)`。导航页用 `NavigationUi.route(nav)` 的 ID，具体设置页用 `SettingsUi.sectionRoute(section)`，教程步骤用 `atomchat:tutorial/<步骤键>`。默认文案的锚点是 `TextUi.ORIGINAL`。教程的焦点、按钮和进度由宿主管理。 |

安装 [界面扩展示例](../examples/ui-extension/README.md) 可看到附属频道、折叠组和模拟会话状态。示例用本地数据展示登录、只读和撤权入口。

## 逐项注册外观

客户端附属可在初始化时用 `AppearanceUi` 注册气泡、面板轮廓、头像框和动态壁纸。每项使用稳定的 `your_mod:feature` ID 和资源包翻译键。气泡和头像框可各给面板、HUD 一套实现，缺省的一侧使用内置样式。面板轮廓返回的路径由宿主接管，用于统一绘制、裁剪和命中。动态壁纸工厂每次启用创建独立会话，宿主提供帧时间和画布范围，停用或重载时关闭会话。

附属可用 `SettingsUi.groups(SettingsSection.APPEARANCE, SettingsUi.builtInTabId("theme"))` 注册自己的设置组。在客户端线程用 `AppearanceUi.selectedId(part)` 读当前选择，用 `AppearanceUi.select(part, id)` 保存已注册的选择，传 `null` 恢复内置外观。保存失败时返回 `false` 并恢复上次选择。自定义预设保存选择、外观参数和壁纸。附属缺失时沿用内置外观，并保留 ID 供附属恢复后继续使用。

聊天面板和 HUD 已共用气泡与头像框选择。气泡轮廓用于绘制、媒体裁剪和媒体命中，头像框叠在宿主提供的头像上。缺少对应表面的画法时，该表面使用内置样式。面板外轮廓和动态壁纸保留注册及旧预设读取，绘制接线见 [1.0.0 正式版后的扩展计划](superpowers/plans/2026-11-27-post-1.0-appearance-extensions.md)。

港湾示例注册四类部件，信号示例提供另一套气泡和头像框。 [外观附属示例与三端构建命令](../examples/appearance/README.md)

## 可提炼到 AtomLib 的部分

有序注册、按目标 ID 替换以及可共享的布局快照可复用于其他消费项目。先验证按钮、菜单、页签和设置组的共同用法，再考虑把注册容器与布局数据分离提取。Minecraft 的聊天输入、发送、设置持久化和选中页面路由由 AtomChat 的宿主实现。
