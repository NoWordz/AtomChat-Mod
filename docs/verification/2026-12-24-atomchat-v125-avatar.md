# v1.2.5 八端头像和字重更新（2026-12-24 13:42–14:08）

仅个人档案保留内置描边，保留扩展头像框。气泡与消息胶囊正文使用 400，其他默认 500、粗体 700。独立复核六套页面、两套 HUD 及选区测宽通过。

| 目标 | 通过 | 跳过 | 设置页零差异场景 | 部署 SHA-256 前缀 |
|---|---:|---:|---:|---|
| 1.20.1 Fabric | 2754 | 19 | 未运行 | e50648695996 |
| 1.20.1 Forge | 2780 | 19 | 196 | 7bc532f2b99a |
| 1.21.1 Fabric | 2810 | 21 | 196 | 0c84e5939f1a |
| 1.21.1 NeoForge | 2780 | 19 | 196 | 95e448032a05 |
| 1.21.11 Fabric | 362 | 0 | 未运行 | cfdf4788e9a4 |
| 26.1.2 Fabric | 365 | 0 | 未运行 | c466b9360e8c |
| 26.2 Fabric | 386 | 0 | 未运行 | a7b121c6a7f4 |
| 26.3 Fabric | 370 | 0 | 未运行 | fe05850139f5 |

本机 build/v125/final/matrix.py 对有设置页像素测试的三端调用 tools/frontend_contract_ci.py build-local --delivery-root D:/AtomChat-Main，其余五端 gradlew.bat build --offline。首轮 1.21.1 Fabric 和 1.20.1 Forge 选区用例仍按 500 测宽，修正测试坐标后完整重跑，原断言通过。check.py、report.py 核对本轮 XML、八端公聊回放、四个旧端头像及选区用例、verify_jars.py --profile atomlib-consumer 和字节码。12607 通过，78 跳过，0 失败或错误；明细见同目录 *.skips、*.log、*.first。

compare.py 首次未定位到预览源码，修正路径后 1.21.1 Fabric 正式代码离线渲染面板和 HUD，默认皮肤与自定义图案所在右半幅各 720×1080，RGBA 与确认稿逐像素一致。图中档案为参考，实际档案由源码与头像组件检查覆盖。未启动游戏或连接事发服务器，未验证未知插件回显和 Android MG。

deploy.py 备份并替换八个实例同名包，读回八个新包和八个旧包备份，SHA-256 均吻合。回执 D:/AtomChat-Backups/v125-20261224-140840/deployment.json。
