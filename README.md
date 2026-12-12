# NoteONE

[English](README.en.md) | 简体中文

[![License: AGPL-3.0-or-later](https://img.shields.io/badge/license-AGPL--3.0--or--later-blue.svg)](LICENSE)
![Platform](https://img.shields.io/badge/platform-Android%2016%2B-green.svg)
![Release](https://img.shields.io/badge/release-v1.0.0-orange.svg)

本地加密、多维分面标签归档笔记应用。粘贴一条记录 → 打标签 → 归档；数据只在本机，全程不联网。目标设备小米 14 / Android 16+，单设备自用。

> **使用前请先理解**：数据只存在这台设备上。恢复密钥（一段密文 + 你设的主密码）是打开数据库的唯一钥匙，导出的文件才是数据本身——**两者缺一不可**。创建恢复密钥后请务必离线备份，否则一旦丢失，没有人能帮你找回。

## 快速开始

**安装**：从 [GitHub Releases](https://github.com/hexgmskr/NoteONE/releases/latest) 下载正式签名 APK 安装。要求 Android 16 及以上。

**首次进入注意事项**：

1. 打开 App，按引导创建恢复密钥——设置一个**你自己的长主密码**（至少 12 位）。
2. 立即「导出一份备份文件」，把这段密文离线保管好。
3. 回到「恢复密钥」页启用指纹解锁。此后日常指纹进门，主密码始终是退路。

## 使用展示

**记录与标签**：点右下「+」粘贴内容、打标签。标签按维度分类（如长度 / 主题 / 手法），维度与值全部自建；筛选时同维度取「或」、跨维度取「且」。标签管理页可改名、合并、删除、调整顺序。

![新建记录、记录列表与标签管理](docs/images/screenshot-notes-tags.png)

**安全与备份**：「恢复密钥」页管理主密码、指纹解锁与高安全模式；「导出 / 导入」页负责备份与恢复。高安全模式默认关闭，开启后录入新指纹会使钥匙失效。

![恢复密钥与导出导入界面](docs/images/screenshot-security.jpg)

导出可加密或明文。换机 / 误卸载：装 App → 「从备份恢复」导入恢复密钥 → 「从导出文件恢复」导入数据；内容与标签原样保留，记录 id 会重排。

---

## 从源码构建

前置：

- Android SDK：`compileSdk 37` / `minSdk 36` / `targetSdk 37`
- JDK 17+（启动 Gradle 用；daemon 目标平台见 `gradle/gradle-daemon-jvm.properties`）
- **签名钥匙自备**。构建刻意不支持静默退回调试签名（静默签名不能升级），项目根缺 `keystore.properties` 时报错：

```bash
keytool -genkeypair -keystore noteone.p12 -alias noteone -keyalg RSA -keysize 4096 -validity 10000
```

项目根建 `keystore.properties`（**不入库**；路径正斜杠）：

```properties
storeFile=/绝对路径/noteone.p12
storePassword=…
keyAlias=noteone
keyPassword=…
```

```bash
./gradlew :app:assembleDebug     # 构建（调试）
./gradlew :app:assembleRelease   # 构建（正式；与调试共用同一把签名钥匙）
```

> wrapper 的下载地址指向腾讯镜像，可自行改回 `services.gradle.org` 官方源。

## 项目文档

| 文档 | 内容 |
|---|---|
| `AGENTS.md` | Agent 工作指引：安全红线、判断边界、命令与文档导航（跨工具通用） |
| `docs/ARCHITECTURE.md` | 系统架构：数据模型、加密架构、导出格式、两处接缝（与代码冲突时以代码为准） |
| `docs/HANDOFF.md` | 过程存档：阶段进度、踩过的坑、已拍板的产品决策、可调 UI 参数位置 |
| `docs/adr/` | 架构决策记录：关键取舍的背景 → 决策 → 后果 |

## 声明

本项目由 Claude Code(deepseek v4.1 flash/mimo v2.6 pro), WorkBuddy(hy4 flash)生成。

## 许可

[AGPL-3.0-or-later](LICENSE)

本程序是自由软件：你可以依据自由软件基金会发布的 GNU Affero 通用公共许可证（第 3 版，或你选择的任何更高版本）的条款重新分发和/或修改它。

本程序按"原样"分发，不提供任何担保，也不含适销性或特定用途适用性的默示担保。详见 GNU Affero 通用公共许可证；许可证全文见 [LICENSE](LICENSE)。

v1.0.0 及更早版本以 [MIT](LICENSE-MIT) 发布；此后版本为 AGPL-3.0-or-later。对应源码即本仓库。

第三方组件与许可证见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。
