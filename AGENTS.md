# AtomChat UI 防回归约定

用户已于2026-11-14撤回SHA锁、trust、hook和只读门禁需求。保留普通功能与回归约定，详见[docs/UI_CONTRACT.md](docs/UI_CONTRACT.md)。

- 新UI复用现有组件；警告红图标/红确认/灰取消，教程及普通编辑主操作保留强调色例外
- 全项目的中英文界面、教程、提示和内置默认反馈省略末尾句号（`。` 或 `.`）。保留段内标点、缩写、省略号、链接和占位符，玩家、服务器和导入的原文及已有自定义文案保持原样，详见 [玩家可见文案](docs/UI_CONTRACT.md#玩家可见文案)
- 同类SVG复用token尺寸和tight bounds居中；头栏复用返回/过滤的布局、hover/press/ripple
- 不将局部撤销扩成全仓回退；保留已认可教程/HUD/阴影/点阵并记录版本依据
- 保留普通行为回归与原生像素测试；交付如实报告实际执行、失败、跳过和实机限制
- 不再建立SHA保护清单、独立信任副本、提交锁定钩子或Windows只读锁；不为此继续做变异验证

## 本机构建交付

- 每个完成构建的可安装 AtomChat JAR 放到 `D:/AtomChat-Main/platforms/<目标>/build/atomlib-consumer/libs/`，Fabric、Forge、NeoForge 分别取件
- 在本目录用 `tools/frontend_contract_ci.py` 的 `build-local` 并指定 `--delivery-root D:/AtomChat-Main`。直接运行 Gradle 时，核对可安装包已在上述路径，仅在产物路径不同时复制并核对内容
