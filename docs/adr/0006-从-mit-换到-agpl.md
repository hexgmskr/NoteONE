# 6. 许可证从 MIT 换到 AGPL-3.0-or-later

- 状态：已接受（2026-12-12）
- 决策人：项目所有者
- 相关：`LICENSE`、`LICENSE-MIT`、`THIRD-PARTY-NOTICES.md`、`CONTRIBUTING.md`、`README.md` §许可

## 背景

v1.0.0 以 MIT 发布。MIT 允许三种本项目不希望发生的事：闭源再分发、只部署不分发、把修改版当作服务运行而无需公开任何改动。

项目当前是**单机离线**应用，这三条都不构成当下的实际风险。但"是否允许一个闭源分支带着同样的界面与加密设计发布"属于作者要明确表态的事，而且越晚改，需要打招呼的人越多。

## 决策

1. **本项目此后的源码**以 AGPL-3.0-or-later 授权，`LICENSE` 换为 AGPL-3.0 全文（661 行，取自 `gnu.org/licenses/agpl-3.0.txt`，逐字不加头注）。
2. **v1.0.0 及更早保持 MIT**，原文逐字存为 `LICENSE-MIT`。MIT 授权无条件且不可撤销，已发布的 tag 与 APK 永远 MIT。
3. **版本边界按版本表达**：`v1.0.0` 及更早为 MIT，此后版本为 AGPL-3.0-or-later。许可证文件本身即当前源码的授权依据，README 不随发版改动。
4. **`or later` 不写进 `LICENSE`**：许可证全文是固定文本，改动即失去效力；or-later 的授予只出现在 README、本 ADR 与将来的源码头。

## 为什么是 AGPL 而不是 GPL-3.0

对当前形态，两者义务完全相同——应用不联网，§13 不触发。差别全在将来：

| 许可 | 改了之后只部署在自己服务器上 |
|---|---|
| GPL-3.0 | **没有**义务发布源码 |
| AGPL-3.0 §13 | 必须向该网络用户提供对应源码 |

本项目下一步可能做同步 / 云备份，选 AGPL 让这条约束提前生效；若等到做了服务端再换证，就需要逐个征得已有贡献者同意。

## 为什么不选其他

| 备选 | 不选的理由 |
|---|---|
| MIT（现状） | 不阻止闭源分支与"部署即私用" |
| Apache-2.0 | 同上；且与 GPLv2 不兼容，对未来引入 GPL 系依赖不友好 |
| GPL-3.0 | 云端私改不受约束（见上表） |
| SSPL | 非 OSI 认可的开源许可，会失去"开源项目"的定位 |
| MIT + 商业双许可 | 单人项目没有商业授权需求，徒增判断成本 |

## 后果（已核实的硬事实）

1. **依赖兼容**：随 APK 分发的组件全部为 Apache-2.0 与 BSD-3-Clause。FSF 明示 Apache-2.0「compatible with version 3 of the GNU GPL」，而 AGPLv3 条款即 GPLv3 加 §13，故可并入；BSD-3 宽松，可并入。测试期的 EPL-1.0 组件（JUnit 4）不随 APK 分发，不构成冲突。
2. **单向兼容**：AGPL 代码**不能**降级成 GPLv3 分发（FSF：「技术上与 GPLv3 严格不兼容」）；反向可以——AGPL §13 允许把 GPLv3 代码并入组合作品。后续选依赖要排除 GPLv2-only、EPL、CDDL。
3. **不可回收**：v1.0.0 的 MIT 授权无法撤回。历史提交与旧 tag 保持原样，**不改写历史**；新授权只对之后的版本生效。
4. **分发义务**：convey 二进制时须提供对应源码（§6）。做法是 Release 正文给出同 tag 的源码链接；本仓库即对应源码，构建需自备 `keystore.properties`（README 已写明），签名密钥不属于对应源码。
5. **tag 与授权无关**：许可随 `LICENSE` 落地即生效（GitHub 侧栏会立即显示 AGPL-3.0），tag 只是发布标记。本次换证不打 tag，因此不产生新的二进制分发事件。
6. **合规补课**：SQLCipher 的 BSD-3 要求在二进制分发时复现版权与免责声明，该义务自 v1.0.0 打包起就存在，此前没有声明文件。`THIRD-PARTY-NOTICES.md` 本次补齐。

## 发布检查清单（每次发版）

- [ ] 要打 tag 的提交里 `LICENSE` 是 AGPL-3.0 全文（`wc -l LICENSE` = 661，首行为 `GNU AFFERO GENERAL PUBLIC LICENSE`）
- [ ] Release 正文注明 AGPL-3.0-or-later，并给出同 tag 的源码链接
- [ ] 首个 AGPL 版本的版本号用 major 位
- [ ] 若本次引入新依赖，`THIRD-PARTY-NOTICES.md` 已同步

## 未做（有意）

App 内「开源许可」页：SQLCipher 许可页要求声明在"应用界面或链接自应用的文档"可见，`THIRD-PARTY-NOTICES.md` 满足文档一路；界面入口是产品改动，登记在 `docs/HANDOFF.md` §3.1 待办，不混进换证提交。

源码文件加 SPDX 头（`// SPDX-License-Identifier: AGPL-3.0-or-later`）：112 个 `.kt` 会产生一次纯噪音 diff，而 `LICENSE` + README badge 已足以被 GitHub 与 SPDX 扫描器识别。将来做也是单独一个 `chore` 提交。
