# AtomChat 1.1.1 磁盘 I/O 优化方案

**目标**　减少图片缓存、表情预览和个人资料保存重复访问磁盘的次数，并验证清理结果、表情管理和存储配额。

**基线**　`origin/main` 的 `953bb7d3` 及后续纯文档更新。PR #6 已合入 `588f4a67`，合并构建 12/12 通过。公开版本为 `v1.1.0`（`293f9377`），1.1.1 待发布。游戏代码本会话未改。 [PR #6](https://github.com/NoWordz/AtomChat-Mod/pull/6) · [合并构建](https://github.com/NoWordz/AtomChat-Mod/actions/runs/48481634955)

**执行入口**　下一会话先核对 `origin/main` 和工作区状态。当前维护工作树在 `~/.codex/worktrees/atomchat-v110-compat/AtomChat-Main`，`D:/AtomChat-Main` 仍是历史工作区。代码和构建先在 Fabric 26.2 验证，再核对其余七端，沿用 PR #6 的每轮扫描内复用模式。所有实机试验使用隔离实例。发布另行授权。

## 一、客户端图片缓存

入口为 [ImageLoader.trimDiskCache](../../../shared/src/main/java/com/atom/chat/image/ImageLoader.java#L670)。它会在客户端初始化及后台维护时清理 `.bin`。现有路径已读过修改时间和大小，却始终排序并在比较过程中再查修改时间，删除时又读大小。优先交付此项，它与 PR #6 的问题最接近。

- [ ] 在 [ImageLoaderTest](../../../shared/src/test/java/com/atom/chat/image/ImageLoaderTest.java) 沿用临时目录和注入执行器。覆盖未超过文件数与容量上限时跳过排序、到期删除、达到任一上限时按时间从旧到新淘汰、时间相同按文件名稳定排序。固定时钟或文件时间，避免依赖文件系统枚举顺序。用可计数的测试探针或操作系统文件事件确认排序阶段无属性读取。
- [ ] 扫描阶段一次取得文件属性，保留路径、修改时间和大小。本轮时钟、TTL、缓存统计、文件数与字节上限、日志及路径检查沿用现有规则。将过期候选与容量淘汰候选记录下来，在目录流关闭后删除。首次初始化和后台维护共用该逻辑。
- [ ] 删除前对候选按需重新确认，处理并发访问刷新 mtime、同路径被替换和文件已消失。统计只确认实际删除或已确认不存在的条目。若无法确定快照对应当前文件，将候选留给下一轮扫描。覆盖删除失败后的字节统计及下一轮恢复。同包检查 `ImageLoaderAnimatedTest` 中 GIF 留盘和反复读缓存。

## 二、服务端表情单图预览

当前 `ConfigAdminServer` 的 `file` 分支先调用 `ServerResources.list`，逐个读文件算摘要，再用 `ServerResources.read` 读取选中的表情。定位入口时同时核对 shared 与 Fabric 1.21.11、26.1.2、26.2、26.3 的平台副本。 [管理员入口](../../../shared/src/main/java/com/atom/chat/net/ConfigAdminServer.java#L60) · [目录枚举](../../../shared/src/main/java/com/atom/chat/config/ServerResources.java#L14)

- [ ] 用 [ServerResourcesTest](../../../shared/src/test/java/com/atom/chat/config/ServerResourcesTest.java) 构造多图目录和目标请求。对照现有预览字节、大小、摘要和响应字段。新增检查只打开目标文件读取内容，目录中其他成员最多检查属性和规范名。覆盖旧版文件名归一、规范名冲突、缺失、符号链接及超限请求。
- [ ] 在 `ServerResources` 抽出单图读取入口。复用现有权限、目录边界、规范名、大小上限和画像摘要语义。每次请求使用新鲜的名称和属性，读入目标后用返回的同一份字节生成摘要。没有可靠读取结果时返回现有冲突或读取失败。保持现有 `open`、`save` 的全量指纹与提交前复核、配额和原子替换流程。
- [ ] 接入五份实际 `file` 分支，保持 `AdminProtocol` 请求和响应字段。验证真实管理员 GUI 打开单张预览、磁盘外部替换后重新请求、编辑保存与两客户端收到资源包更新。不调整现有管理通道。

## 三、服务端个人资料图片配额

[ProfileRepository.update](../../../shared/src/main/java/com/atom/chat/profile/ProfileRepository.java#L48) 在同一个同步保存里保留头像和横幅。两张都是新图时，`preserve` 会各扫描一次资料图片区后加总大小。把总量限制在一次保存的生命周期内。

- [ ] 用 [ProfileRepositoryTest](../../../shared/src/test/java/com/atom/chat/profile/ProfileRepositoryTest.java) 对照双新图、重复引用同一图片、混合已有与新图片、恰好等于配额、第二张超配额、文件缺失和写入失败。对双新图用计数证明确认只扫一次资料图片区。校验失败后的已发布资料和孤立文件清理，覆盖旧资料的重复保存与补齐媒体。
- [ ] 首次确需复制新图时读取一次已用容量，用于同次 `update` 的所有引用。以实际写成的有效文件更新总量，已有引用直接复用。在写入、命名和校验失败时走现有错误路径，并保持资料 revision 与保存顺序、跨存档隔离和失败清理语义。
- [ ] 连实际服务端资料保存入口，验证双图可读回、下一次保存会重新核对额度、配额失败有原反馈。记录运行和并发条件，以便区分同次快照与持久化配额。

## 四、验收与交接

- [ ] 给每项保留修前和修后证据。在 Fabric 26.2 先用已有构建脚本与固定 AtomLib 输入跑 `ImageLoaderTest`、`ImageLoaderAnimatedTest`、`ServerResourcesTest`、`ProfileRepositoryTest` 和 `CompanionMaintenanceTest`，再跑 26.2 全套。从仓库根目录使用 Java 25 运行以下命令。旧端的锁和 JDK 路由见 `versions/targets.json` 及 `.github/workflows/build.yml`。

  ```powershell
  python tools/fetch_atomlib_input.py --lock versions/atomlib-fabric-ports.json --output build/v111-io/atomlib-input-path
  python tools/frontend_contract_ci.py build platforms/26.2-fabric build/v111-io/maven --mode fabric-port
  ```

  预期 `build/atomlib-consumer/libs/` 下生成可安装包，JUnit XML 中新增用例全过。红例用相同的临时夹具、同一套计数方式和原实现，确认原实现确实产生重复访问或不稳定次序。
- [ ] 用同目录、同文件内容、同并发和相同测试脚本记录修前与修后的属性查询数、打开内容次数和耗时。图片清理分别测未超上限、刚超上限和大目录。表情分别测单图预览和保存。资料分别测单新图和双新图。报告样本和延迟分布，实测范围之外的 FPS、TPS 与平台表现待验。
- [ ] 26.2 行为验收后检查其余七端的共享代码和平台接入。至少核对 Java 17 下 Forge 与 Fabric 1.20.1，Java 21 下 Fabric 1.21.1、NeoForge 1.21.1、Fabric 1.21.11，以及 Java 25 下 Fabric 26.1.2 和 26.3 的构建和定向回归。保存测试命令、输入版本、结果和包摘要。整批独立复核，记录漏测与阻断。
- [ ] 更新 `docs/STATUS.md` 及 1.1.1 待发布记录。是否部署、提交远端或发版以执行会话的授权为准。现有 1.1.0 的标签和已发文件是回归参照。
