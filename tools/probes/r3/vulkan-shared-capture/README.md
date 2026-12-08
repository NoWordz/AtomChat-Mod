# Vulkan 共享世界捕获验收

从实验 AtomChat 工作树执行。跑真实 26.2、26.3 Vulkan、AtomChat 设置面板和原版替换合成。运行期间会人工写入宿主并同步读回，数据仅用于正确性验收。

## 输入与时段

协调串行原生测试后，使用各自实验工作树 `build/r3-vulkan-shared-capture/jars` 中的同一份 AtomChat 和 AtomLib。脚本只从现有已验收的版本 profile 解析加载器、游戏和资产，复制父工作树的合成世界和 Fabric API 到新的隔离目录。`-LegacyFallback` 安装同平台已锁定的 AtomLib 0.8.0。

```powershell
$probe = './tools/probes/r3/vulkan-shared-capture'
python -B "$probe/compare.py" --self-test
& "$probe/run_pair.ps1" -Target 26.3 -Viewport odd -CompileOnly
foreach ($target in @('26.2','26.3')) {
    foreach ($size in @('odd','even')) {
        & "$probe/run_pair.ps1" -Target $target -Viewport $size
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }
    & "$probe/run_pair.ps1" -Target $target -Viewport odd -LegacyFallback
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}
```

## 判定

每对均开启提交批处理。A 使用共享捕获默认状态，B 显式请求共享捕获。候选包应用请求，0.8.0 因缺少可选 API 保持原路径。奇数为 959×539，偶数为 960×540，GUI scale 均为 2。探针沿用 `r3-vulkan-submit-verification` 的四份原始 RGBA 读回、零 Alpha 原色、独立双层合成验证以及连续缩放轨迹。每对核对相同的游戏、驱动、模组、配置和合成世界。

| 场景 | A：默认复制目的 | B：打开共享捕获后的复制目的 |
|---|---|---|
| 预热稳态、连续缩放、恢复 | 捕获临时纹理，替换输入 | 替换输入 |
| 模糊与墨迹之间原版写入同一宿主 | 捕获临时纹理，替换输入 | 替换输入，写入后复拷贝替换输入 |
| 仅墨迹 | 替换输入 | 替换输入 |
| AtomLib 0.8.0 | 原有路径 | 原有路径 |

复制事件来自实际 `VulkanCommandEncoder.copyTextureToTexture`，匹配 Minecraft main color 的源对象和全帧复制范围。探针在模糊后经 `MinecraftRenderBridge.vanillaPass` 上传不同的 RGB 和 Alpha，并验证宿主纹理对象未更换。模糊验证读取原始种子，替换输入和最终合成验证读取更新后的宿主。共享输入需在原版读取前完成归还和提交。

`build/r3-vulkan-shared-capture/runs` 留存每个 `run.json`、`launcher.log`、`vulkan-shared-rgba/capture.json`、所有原始 `.rgba` 和每对 `*-comparison.json`。任意字节不同即失败。合成覆盖见证计算着色器量化误差，逐字节比较的容差始终为零。

## 2026-12-07 实测矩阵

在 NVIDIA GeForce RTX 5060 Laptop GPU、NVIDIA 617.42 的原生 Vulkan 上完成。每对运行六个场景，逐字节比较宿主输入、模糊、墨迹和最终合成。候选包两组均启用提交批处理。0.8.0 两组收到相同的批处理请求，并回退到库已有的绘制路径。

| Minecraft | AtomLib | 尺寸 | 稳态宿主复制次数 A→B | `vanillaPass` 改写后 A→B | 零差异 RGBA 字节数 |
|---|---|---:|---:|---:|---:|
| 26.2 | 0.8.2 | 959×539 | 2→1 | 2→2 | 49,622,496 |
| 26.2 | 0.8.2 | 960×540 | 2→1 | 2→2 | 49,766,400 |
| 26.2 | 0.8.0 | 959×539 | 2→2 | 2→2 | 49,622,496 |
| 26.3 | 0.8.2 | 959×539 | 2→1 | 2→2 | 49,622,496 |
| 26.3 | 0.8.2 | 960×540 | 2→1 | 2→2 | 49,766,400 |
| 26.3 | 0.8.0 | 959×539 | 2→2 | 2→2 | 49,622,496 |

合计 298,022,784 字节零差异。共享输入已归还并提交，零 Alpha 的有色像素通过原版合成保持精确。数据索引和 JAR 摘要保存在 `build/r3-vulkan-shared-capture/verification.json` 和 `artifacts.json`，原始数据保留在 `runs/*-audit1-*`。AtomLib 产品提交 `a986b6d`、AtomChat 产品提交 `7bde5c4b`、原生探针提交 `b9dc35ef`。AtomChat 测试 JAR 的内置 Git 戳为 `unknown`，以回执中的 SHA-256 对应实测产物。

提交批处理关闭的两端奇数尺寸另各完成一对，共 99,244,992 字节零差异。稳态宿主复制均为 2→1，写入同一宿主后均为 2→2。使用 `run_pair.ps1 -Target 26.2 -Viewport odd -WithoutSubmissionBatch` 和 26.3 的同一命令复现。八对原生对照累计 397,267,776 字节零差异。

## 性能回放命令

在正确性矩阵完成并获渲染设备时段后执行。`-ValidateOnly` 只解析输入，供提前检查命令。

```powershell
& ./tools/probes/r3/vulkan-shared-capture/run_abba.ps1 -Target 26.2
& ./tools/probes/r3/vulkan-shared-capture/run_abba.ps1 -Target 26.3
```

每端按共享捕获关、开、开、关顺序串行启动。两组均固定 1280×720、GUI scale 3、260 FPS 上限、AtomChat/AtomLib JAR、世界和配置。提交批处理固定关闭。JFR 只记录 `bench.AtomChatR3Replay`，关闭栈采样、GPU 计时和提交诊断。输出在 `build/r3-vulkan-shared-capture/abba`，每端保留四个原始记录与两个独立配对汇总。

两端共四对已完成。完整的 p95、整帧间隔 p95/p99、样本量和固定元数据核对存于 `build/r3-vulkan-shared-capture/abba/shared-isolated-audit2`。26.3 热开图层两对分别快 30.75% 和 43.48%，稳态分别快 24.54% 和 20.31%。26.2 稳态两对分别快 0.87% 和 16.92%。两端四对切页、编辑器总图层耗时均增加，继续默认关闭。

## 组合归因

默认 ABBA 先隔离共享捕获的影响。设备时段允许后，可在同一个目标上用 `-Attribution` 采集四种开关组合，每种两次。

```powershell
& ./tools/probes/r3/vulkan-shared-capture/run_abba.ps1 -Target 26.2 -Attribution
& ./tools/probes/r3/vulkan-shared-capture/run_abba.ps1 -Target 26.3 -Attribution
```

顺序为全关、仅共享、均开、仅批处理，第二组反向执行。每个目标的八次运行使用相同的两份 JAR、回放探针、驱动入口、世界、配置和视口。JFR 事件与单独 ABBA 相同。汇总核对八个回执，逐组输出各状态的 p95 与样本量，并计算以下差值。

- 共享捕获的边际影响分别取批处理关和开。
- 提交批处理的边际影响分别取共享捕获关和开。
- 组合影响取全关与均开。交互以毫秒表示，由批处理开启时的共享收益减去批处理关闭时的共享收益。正值表示本组的总降幅超过两个单独降幅之和。

两组分别报告，避免合并不同进程的样本。冷开从每次进程启动只得到一个观测，按单次延迟解读。热开逐帧图层耗时与按键到稳定的墙钟耗时分开，移动与缩放也分别报告。原始 JFR、回执和 `attribution.json` 留在 `build/r3-vulkan-shared-capture/attribution`。

父工作树 `build/r3-submission-abba` 的旧批处理对照使用较早的两份 JAR 和采集配置。旧稳态 p95 的两对降幅在 26.2 为 +10.94%、+27.25%，在 26.3 为 −5.36%、+9.17%。这些数据用于确定需复核的阶段。共享开关的单独效果已完成同产物回放。组合效果及交互尚未采集。
