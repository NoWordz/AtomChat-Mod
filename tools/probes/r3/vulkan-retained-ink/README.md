# Vulkan 静态快捷提示留存试验

仅 26.2 和 26.3 Fabric 的可见、完全不透明、无横幅、离场层和烟花的纯快捷提示可使用本试验。开关 `-Datomchat.experimental.vulkanRetainedShortcutInk=true` 默认关闭。AtomLib 两个可选方法缺失时，继续走现有区域或整帧绘制。实验验收固定打开已验证的区域开关，A/B/A 三段只切换留存开关。

留存键引用不可变 CPU 精灵的 Java 对象身份和实际绘制参数，AtomLib 同时核对当前槽、GPU 输出与宿主纹理、尺寸、缩放和区域。只有画笔成功完成、Skija 返回成功提交且原版收到归还记录后，才发布墨迹。任何其它预约、输出写入、重建或失败都清除可复用资格。命中仍用原版配套着色器与本帧宿主 RGBA 合成，模糊槽保持上一成功纯提示帧已写入的透明内容。

## 本地验证

运行时需要对应目标的共用最终候选与独立测试世界。默认只预检，`-CompileOnly` 只编译诊断探针。收到设备使用许可后再以 `-Execute` 进行单进程正确性回放。

```powershell
& ./tools/probes/r3/vulkan-retained-ink/run.ps1 -Target 26.3 -Viewport odd -Tag first
& ./tools/probes/r3/vulkan-retained-ink/run.ps1 -Target 26.3 -Viewport odd -Tag first -Execute
```

每段四帧使用同一序列。前两帧左下，接下来两帧切换到右下镜像。每一位置复用自己的已知墨迹，同一位置的两帧使用不同的真实底图图案。B 的第 1、3 帧应分别完成首份和失效后的新提交；第 2、4 帧应省掉 Skija 提交和墨迹交接。三段每帧须仍有一次宿主复制。比较器核对两次基准与候选对应帧的整幅原始 RGBA、包括宿主 Alpha 为零时的 RGB。

当前试验保留每帧 CPU 精灵副本创建，以确保调用方释放期间的精灵生命周期不影响原有区域路径。它的成本在后续性能试验中计入。聊天栈留存需另外验证复杂输入失效和真实命中比例。

首轮 26.3 原生回放保留为失败证据。三段原始 RGBA 零差，但绘制前错误清掉预约，十二帧均走普通 Skija 提交。修正将失效留给清空和其它写入入口，首次正常绘制继续持有自己的预约。候选脚本校验修正后的 AtomLib 摘要。B 段两次零提交及强制失效后重绘的断言保持原样。

## 26.3 实机复验

修正提交 `05cad13` 把整组失效从首次 `draw()` 移到 `clear()`。首次绘制仍淘汰旧墨迹，但保留本帧预约和已复制宿主的状态，供检查式提交成功后发布。

同一 Vulkan 客户端的 A/B/A 在 1279×719、GUI scale 2 下全部通过。12 次显示均从当前宿主复制。B 的检查式提交、取得和归还次数均为 `[1, 0, 1, 0]`，普通 Surface 提交均为 0。第 3 帧换位使原墨迹失效，另外两段每帧走一次普通提交。宿主和最终 RGBA 共比较 58,854,464 字节，逐字节一致，并覆盖有色零 Alpha。结果仅覆盖稳定纯快捷提示。

| proof2 实际载入 | SHA-256 |
|---|---|
| AtomChat 26.3 | `be0154ba34993a110a98597041c5fe913a7996dcc3d2d8f0a83407dadbf95336` |
| AtomLib 26.3 | `1ef60be966a361fb81cf7eaff8ac4e4b1209b2534993a15c513f862090ad021f` |
| A/B/A 探针 | `74029e5a4cab0b0a655d590d824eaf15c7454572fce0b65d1a3697907a4e3b51` |

原始输出在 `build/r3-vulkan-retained-ink/runs/vk263-odd-candidate-native-proof2`，比较结果是同一父目录的 `vk263-odd-candidate-native-proof2-comparison.json`。
