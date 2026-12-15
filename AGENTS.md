# NoteONE — Agent 工作指引

> **文档角色**：L1 · 入口指引（agent 每次开工先读本文件）
> **目的**：只放「读代码读不出来」的红线、判断边界、命令与文档导航；不描述系统长什么样。
> **冲突规则**：本文件是不可越过的红线，优先级高于 Architecture 与 Handoff；与代码事实不符时停下来报告，不自行改写。
> **最后更新**：2026-11-20

NoteONE 是本地加密、多维分面标签归档的笔记 App：粘贴记录 → 打标签 → 归档。目标设备小米 14 / Android 16+（minSdk 36），单设备自用，不联网。技术栈与模块见 `docs/ARCHITECTURE.md`。

## 文档导航（渐进式：需要时才往下读）

- `docs/ARCHITECTURE.md`（L2）：系统怎么搭的——数据模型、加密架构、导出格式、接缝位置。**动相关代码前读对应章节。**
- `docs/HANDOFF.md`（L3）：过程存档——阶段进度、踩过的坑、已拍板的产品决策、可调 UI 参数位置。**遇历史取舍或"为什么这样"时查。**
- `docs/adr/`（L3）：关键架构决策的 why（背景→决策→后果）。**质疑某个取舍时读。**

## 不可违反的约束

触碰前先确认；有疑问问人，不要猜。

**数据安全**
- 禁止 `fallbackToDestructiveMigration()`。表结构变更必须写 Migration，历史数据不许丢。
- `AndroidManifest.xml` 保持 `android:allowBackup="false"`，`dataExtractionRules` 排除数据库路径。
- 签名密钥（`*.jks` / `*.keystore`）、恢复密钥密文、含真实笔记的导出 JSON 永不入库，永不进会被打包的资源。
- 仪器测试**禁止使用生产库名** `noteone.db`：测试自带 `@Before/@After` 清理，用生产名 = 删真机真数据（已实际发生过）。测生产路径用隔离库名，`SqlCipherDatabaseProvider` 的 `databaseName` 参数即为此存在。
- 跑 `connectedDebugAndroidTest` 依赖 `gradle.properties` 的 `android.injected.androidTest.leaveApksInstalledAfterRun=true`；删掉它 AGP 会在测完卸载 App、连数据一起清。

**标签体系**
- 多维分面（faceted），不是树状。`namespace` 不写死枚举，新增维度只加数据不改表。
- 任何标签必须显式归属某个 namespace，不存在游离标签；**零预置** namespace / value。
- 去重靠 `normalizedValue`（小写 + trim），唯一索引在 `(namespace, normalizedValue)`；namespace 本身不折叠大小写。
- 标签写入必须经 `TagRepository`（它强制 namespace 非空）；排序偏好归展示层（SharedPreferences），不进核心表。

**加密**
- 整库 SQLCipher 加密，信封加密：一把 DEK，两份密文（Keystore 硬件密钥 / 主密码派生密钥 PBKDF2 60 万迭代）。DEK 只在内存，不落盘。
- 恢复密钥（副本 B）最先做，是调试 Keystore 时的唯一退路。
- Keystore 密钥默认 `setInvalidatedByBiometricEnrollment(false)`——换指纹不该锁死数据。可选的「高安全模式」默认关闭，切换必须闭环：① 开启前副本 B 当场验证可解；② 钥匙作废即引导「主密码 + 副本 B → 恢复 DEK → 重建副本 A」，绝不留死胡同；③ 副本 A 重建是原子替换；④ 开启期间删/覆盖恢复密钥必须显著警告。

## 两处架构接缝（不得绕过）

「加密后置不等于返工」全靠这两处。绕过 = 重构。细节见 `docs/ARCHITECTURE.md`。

- **接缝 A — `DatabaseProvider`**：全项目唯一知道「怎么打开数据库」的地方。Entity / DAO / Repository / ViewModel / UI 一律不碰 `Room.databaseBuilder`。
- **接缝 B — `LockController`**：入口状态机只有 `Locked ⇄ Unlocked` 两态。指纹验证由系统 `BiometricPrompt` 在 App 之外完成，成功调 `completeUnlock()` 报到。生命周期接线在 `onStart`/`onStop`，不是 `onResume`/`onPause`。

**解锁策略**：冷启动必验证，退后台 60 秒宽限（超时重验）；宽限期内 DEK 常驻内存、库保持打开，只挡一层 UI。无生物特征不做 PIN，直接亮主密码输入。

## 技术取舍（少依赖优先）

少依赖是纪律（已两次踩版本冲突），迁移触发条件是语义需求（深链、返回栈语义），不是屏幕数。当前取舍与理由见 `docs/ARCHITECTURE.md` §2 和 `docs/adr/0004-少依赖纪律.md`。

**纪律的边界**：**逻辑**可以自研——写错了有单测和编译期兜住；**帧级时序**不要自研——JVM 测不到、连拍抓不住，只能让使用者拿眼睛试。标签顺序页的拖动重排按这条引入 `sh.calvin.reorderable`，见 ADR 0004 追补。

## 已知债务（带解除条件，勿长期赖着开关）

1. **KSP 与 AGP 9 内置 Kotlin 冲突**：`gradle.properties` 的 `android.disallowKotlinSourceSets=false` 是官方兼容开关。解除：等 KSP 出适配 AGP 9 的 2.2.x 补丁，先删这行验证是否恢复。
2. **kotlinx-serialization 版本分裂**：`app/build.gradle.kts` 里 androidTest 作用域 force 到 1.8.1（约束来自 `lifecycle-viewmodel-savedstate-android:2.9.4`，非 Compose BOM）。解除：用 `./gradlew :app:dependencyInsight --configuration debugAndroidTestRuntimeClasspath --dependency kotlinx-serialization-bom` 确认生命周期依赖不再钉 1.7.3，再删 force 验证。**别只盯 Compose BOM 版本。**

## 命令与验收

```bash
./gradlew :app:assembleDebug              # 构建（需项目根 keystore.properties，缺失即报错，刻意不退回调试签名）
./gradlew :app:testDebugUnitTest          # JVM 单测（无设备）
./gradlew :app:connectedDebugAndroidTest  # 仪器测试（需设备）
```

**完成的定义**：改完行为跑相关测试；涉及解锁 / 加密 / 数据库 / 导航的改动，必须补真机验证——历史上多次出现「测试全绿但真机一用就崩」（见 `docs/HANDOFF.md` §4）。仪器测试跑完确认真库字节数与 `firstInstallTime` 未变。

## 待办与状态

当前 v1.0 已开源发布，无排期中的未完功能，处于「用完再优化交互」阶段。详细进度见 `docs/HANDOFF.md`。正式数据由使用者自行录入，主密码与备份由使用者保管——**AI 不应知晓或代劳**。
