# Fabric 1.20.1 OpenGL 回放

本探针复用 d4531968 的 main 隔离启动器、LegacyPanelSmoke 的 intermediary 客户端绑定，以及现有 r3 JFR 回放事件。默认只核对输入，不启动客户端。设备时段协调后显式传入 --launch。

## 固定输入

- Windows Fabric 1.20.1 KnotClient，Java 17，1280×720，GUI 3，配置 maxFps=260，VSync 关闭。该档在实际回放中帧率可超过 260。
- 发布的 AtomChat Preview.r2 与待测的 Fabric 1.20.1 Preview.r3。r2 安装包 SHA-256 必须为 f1c3e7abce5549830b73995b4e503dcc0b19af964cd64880a49dbf4ff8f03da1。
- 两边都用同一份已发布的 AtomLib Fabric 1.20.1 0.8.2，SHA-256 为 2412823744f619c086fd0f0182ed636234e73de21e571aa9bf196e8b80895f89。0.8.0 的兼容启动另有回放。
- Fabric API 固定为归档的 0.92.6+1.20.1。使用已验证的离线超平坦合成世界，启动器复制完整世界到当前工作树 build 目录。现有 profile 只提供只读版本、资源、运行库和加载器。

## 路线与证据范围

- 默认 steady 经实际打开键开启面板，确认开场后有一帧完整绘制。向生产 ChatStore 写入 120 条固定文字，在生产世界聊天页暖机 2 秒，再采 5 秒稳态。结束核对有可见的文字行。主测记录每帧面板 render、Minecraft.runTick 和帧间隔，并记录从给打开键排队到稳定绘制的整帧时点。
- extended 另走六次生产设置导航、六次东边抓手交替拖宽和拖窄、八条原版 ChatComponent 消息的聊天 HUD、以及一次热开。导航经生产页面 API。编辑器由现有设置操作打开，每次拖动分 18 步，核对真正捕获和应用宽度。HUD 只计成功且绘制了可见行的生产回调。未覆盖编辑器移动、另外七个抓手、媒体、外部模组、服务端网络和真实鼠标。
- 常规计时使用默认 debug 关闭。另用 --segments 启用现有 AtomChat 面板分段 JFR 事件。分段诊断包括原有 GPU 探针，应独立测量。PRE_UI 与 BLUR／ICONS、DRAW 与 LIST 等存在包含关系。
- 先用同一 r3 安装包 A/A 验证采样，再对发布 r2 / r3 串行 ABBA。按相同路线和诊断开关配对。已有 LegacyPanelSmoke 启动回执能确认 1.20.1 OpenGL 和打开面板，新增路线需要对应安装包下的实际回放。

## 串行 A/A 与 ABBA

最终交付候选固定读取父工作树 build/r3-delivery-candidates/1.20.1-fabric/AtomChat-Fabric-1.20.1-v1.0.0-Preview.r3.jar。预检没有目录或文件时会明确报告待打包，不选用临时包。启动后先冻结最终候选，按 r3／r3 运行 extended A/A。两个样本都通过实际 OpenGL 后端、生产步骤、JFR 必需阶段及输入等价检查后，才按 r2／r3／r3／r2 串行比较。同一输出内保留 A1／B1 和 A2／B2 两对，以及 A/A 波动和各阶段整帧统计。

~~~powershell
$parent = 'C:/Users/NIUQU/.codex/worktrees/atomchat-preview-r3/AtomChat-Main'
$inventory = 'C:/Users/NIUQU/.codex/worktrees/atomchat-r3-render/AtomChat-Main/build/r3-perf/inventory.json'
python -B tools/run_r3_gl1201_abba.py --parent $parent --inventory $inventory
~~~

设备时段确认后，在同一命令末尾加 --launch。新标签会创建独立目录。完整报告是 build/r3-gl1201/<标签>/abba.json。每个成功运行另保留 launcher.log、run.json、frames.jfr、replay-events.json 和 validated.json，可用来排查任何中途阻断。

## 运行方式

从包含本探针的工作树运行 PowerShell。主回放启动器未合入同一工作树时通过 --runner 传入。

~~~powershell
$parent = 'C:/Users/NIUQU/.codex/worktrees/atomchat-preview-r3/AtomChat-Main'
$archive = 'C:/Users/NIUQU/.codex/worktrees/atomchat-r3-render/AtomChat-Main/build/r3-perf'
$pin = (Get-Content "$archive/inventory.json" -Raw | ConvertFrom-Json) |
    Where-Object target -EQ '1.20.1-fabric'
$smoke = "$archive/smoke-gl-1201-fabric"
$common = @(
    '--runner', "$parent/tools/run_r3_perf_replay.py",
    '--profile', $pin.profile, '--java', $pin.java, '--library', $pin.lib_082,
    '--fabric-api', "$smoke/mods/fabric-api-0.92.6+1.20.1.jar",
    '--fixture', "$smoke/saves/route-world"
)
$r3 = "$parent/build/r3-candidates/1.20.1-fabric/AtomChat-Fabric-1.20.1-v1.0.0-Preview.r3.jar"

python -B tools/run_r3_gl1201_replay.py gl1201-r2-inputs @common --chat $pin.comparison_r2 --validate-only
python -B tools/run_r3_gl1201_replay.py gl1201-r3-inputs @common --chat $r3 --route extended --validate-only
python -B tools/run_r3_gl1201_replay.py gl1201-compile @common --chat $r3 --route extended --compile-only
~~~

设备可用后，用新标签运行。每轮先看 launcher.log 的 ATOMCHAT_GL1201_PHASE_REPLAY_COMPLETE 和 ATOMCHAT_GL1201_VISIBLE_TEXT_ROWS。检查 run.json 中聊天包、AtomLib、游戏、世界、探针和配置摘要，再用 main 的 tools/summarize_r3_perf_replay.py 读取 frames.jfr。

~~~powershell
python -B tools/run_r3_gl1201_replay.py gl1201-aa-a @common --chat $r3 --launch
python -B tools/run_r3_gl1201_replay.py gl1201-aa-b @common --chat $r3 --launch
python -B "$parent/tools/summarize_r3_perf_replay.py" build/r3-gl1201/gl1201-aa-a build/r3-gl1201/gl1201-aa-b --jfr (Join-Path (Split-Path $pin.java) 'jfr.exe')
~~~

回放支持 --route extended 和 --segments。输出在当前工作树的 build/r3-gl1201 下，复跑使用新标签。
