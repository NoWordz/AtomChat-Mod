# AtomChat Fabric 1.20.1

此目标使用 Java 17、Fabric Loader 0.16.10 和 Fabric API 0.92.6+1.20.1。面板、语言、音效和着色器使用同版本 Forge 工程的源码和资源。

客户端安装 AtomChat 和配套的 Fabric 1.20.1 AtomLib 0.8.0。专服可以只安装 AtomChat 与 Fabric API。没有安装 AtomChat 的客户端仍可使用原版聊天。

## 插件服回显

发送公聊后，AtomChat 会立即显示本地气泡。部分只装聊天插件的服务器会用缺少可信发送者标识的系统消息回显。Paper 1.20.1 上的 TrChat 2.5.2 和 AntiPopup 13.2 已复现发送者看到两条的情况。测试中的其他玩家各收到一次。

保留即时气泡。消息守卫需要可信的发送者证据才会把服务端消息合并到本地气泡。EssentialsX 和 TrChat 仅以文本标识双方的私聊可能显示在系统消息里。

本机构建需要配套 AtomLib 的 `publishToTestRepository` 输出和 Forge 1.20.1 Preview.r1 安装包中的设置设计资源。用 Java 17 运行以下命令。

```powershell
.\platforms\1.20.1-fabric\gradlew.bat -p platforms/1.20.1-fabric build `
  "-PatomlibMavenRepo=<AtomLib 本地 Maven 目录>" `
  "-PatomchatSettingsContractJar=<Forge 1.20.1 Preview.r1 安装包>"
```

安装包生成在本工程的 `build/atomlib-consumer/libs`。该目标目前由本地配套 Maven 输入构建，公共发布矩阵依旧使用现有公开 AtomLib 压缩包。
