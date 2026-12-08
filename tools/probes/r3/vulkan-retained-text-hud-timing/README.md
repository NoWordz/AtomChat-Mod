# Vulkan 纯文本 HUD 实际回放计时

这是与静态 RGBA 对照独立的计时入口。两组各用同一静态 HUD 候选 AtomChat、同一实验 AtomLib、同一编译探针、同一合成世界和配置，只切换 `atomchat.experimental.vulkanRetainedTextHud`。26.2 与 26.3 分别编译探针并固定输入。只改隔离回放的 `options.txt`，将 `inactivityFpsLimit` 固定为 `minimized`，不读取或修改用户实例的 options。

每轮在真实 HUD 热身后采样 10 秒。先在原版收消息入口送入五条稳定纯文本，再依次于第 1、3、5、7 秒送入四条不同的新系统消息。保留原版入场动画。探针核对 ChatHudMotion 确实为每条消息开启一次入场，并在绘制时使用的时钟中检查该条消息是否为实际可见行、整型 Alpha 大于零。每条消息只记首个满足条件的完整 HUD 帧。

全帧统计包含动画、普通绘制、留存命中和留存未命中。单列首帧、稳态合格和不合格样本。记录原版 HUD 提取、原版原生 GUI 绘制、同帧提取与绘制之和、聊天绘制、整帧和帧间隔。计数来自宿主复制调用、留存方法实际返回值和 Skija 提交入口。CSV 在计时结束后写出，运行无 JFR 记录和原生像素读回。

## 编译与离线预检

```powershell
python -B tools/probes/r3/vulkan-retained-text-hud-timing/run.py --target 26.3 --prepare
python -B tools/probes/r3/vulkan-retained-text-hud-timing/run.py --target 26.2 --prepare
```

每端在 `build/r3-vulkan-retained-text-hud-timing/<版本>/input.json` 固定候选、编译后的探针、已安装客户端和 profile、Java 发行文件、Fabric API、世界快照、配置、运行库清单、视口及输入哈希。默认不启动客户端。协调 GPU 后用 `--target <版本> --tag <标签> --launch` 跑串行关→开，`--reverse` 只反转顺序。同一目标不会为两个开关单独重编。报告中校验实际 JAR、启动参数、设备、配置和世界回执。

26.3 三平面原生零差、提交计数证据属于 AtomLib `b81714c` 和 AtomChat `0c185b74`。AtomLib 后续 `f7d1dbb` 仅修画笔与归还同时失败时的诊断和清理，之前的原生结果仍按旧包 SHA 标记。这份计时预检固定旧原生验证包；未采集新的 HUD 计时。


## 提取端提前拒绝版本

以 `--reservation-gate-handoff <新候选 handoff.json>` 指定单独固定的双端候选 JAR。结果保存到 `build/r3-vulkan-retained-text-hud-reservation-gate`。先用 `--prepare` 编译并校验，再在已交接的时段用 `--launch`，开关顺序与旧版一致。旧计时回执和探针使用提交 `594eaf09` 的源码。

新探针在原版 HUD 提取时计数成功返回的 deferred 预约，同时从实际的行布局验证上一帧资格。新消息开始入场的帧，以及上一帧不合格之后的第一帧，都必须使用普通预约。仍须看到稳态真正跳过 Skija 提交。像素验证使用独立 RGBA 入口。
