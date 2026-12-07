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

## 性能回放命令

在正确性矩阵完成并获渲染设备时段后执行。`-ValidateOnly` 只解析输入，供提前检查命令。

```powershell
& ./tools/probes/r3/vulkan-shared-capture/run_abba.ps1 -Target 26.2
& ./tools/probes/r3/vulkan-shared-capture/run_abba.ps1 -Target 26.3
```

每端按共享捕获关、开、开、关顺序串行启动。两组均固定 1280×720、GUI scale 3、260 FPS 上限、AtomChat/AtomLib JAR、世界和配置。提交批处理固定关闭。JFR 只记录 `bench.AtomChatR3Replay`，关闭栈采样、GPU 计时和提交诊断。输出在 `build/r3-vulkan-shared-capture/abba`，每端保留四个原始记录与两个独立配对汇总。
