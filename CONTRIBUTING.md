# 贡献指南

## 许可

本项目以 **AGPL-3.0-or-later** 发布，见 [LICENSE](LICENSE)。

提交贡献即表示你同意：你的贡献以 **AGPL-3.0-or-later** 授权（inbound = outbound），你保留自己贡献的版权。

第三方组件的许可证见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)；引入新依赖时请一并更新。

## 提交信息

**提交信息与 PR 标题用英文；代码注释与文档用中文**（README 中英双语）。2026-12 之前的提交为中文，不追溯改写。

格式采用 [Conventional Commits](https://www.conventionalcommits.org/)：

```
<type>(<scope>): <subject>

<body>
```

- `type`：`feat` / `fix` / `refactor` / `perf` / `docs` / `test` / `chore`
- `scope`：模块名，如 `nav`、`edit`、`lock`、`tag`
- `subject`：祈使句、小写开头、不加句号，**不超过 72 字符**
- `body`：写**为什么**，不写"改了什么"（diff 已经说明改了什么）；每行 ≤ 78 列
- 一条提交只做一件事；格式变动与行为变动分开

## 工具辅助（可选）

用 AI 生成了实质性内容时，可以在尾注标一行，方便日后回溯：

```
Assisted-by: DeepSeek V4.1 Flash (deepseekv4.1flash1017) via WorkBuddy
```

**不要用 `Co-authored-by` 标注工具**——它主张共同作者身份，工具承担不了这个角色。

纯机械改动（改名、格式化、拼写修正）不必披露。

## 改动前须知

- 数据安全、标签体系、加密、两处架构接缝的约束见 [AGENTS.md](AGENTS.md)，那是红线。
- 涉及解锁 / 加密 / 数据库 / 导航的改动，PR 里要写清真机验证路径（AGENTS.md「完成的定义」）。
- 跑测试：`./gradlew :app:testDebugUnitTest`；涉及 UI 或数据库行为时补 `./gradlew :app:connectedDebugAndroidTest`。

## 不要提交

签名密钥（`*.jks` / `*.keystore`）、`keystore.properties`、`local.properties`、含真实笔记的导出文件、`.workbuddy/`。规则见 [.gitignore](.gitignore)。
