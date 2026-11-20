# NoteONE — 架构与设计

> **文档角色**：L2 · 系统事实（按需读；动相关代码前读对应章节）
> **目的**：描述系统长什么样、为什么这样搭——数据模型、加密架构、模块接缝、导出格式。
> **冲突规则**：与代码冲突时以代码为准。红线与命令见 `AGENTS.md`；过程与取舍演进见 `HANDOFF.md` 和 `docs/adr/`。
> **最后更新**：2026-11-20

> 本文前身是 `docs/spec.md`（v1.2 设计规格）。实现已多处演进，本文按实现现状修订：
> 早期设计中已被工程实践推翻的部分，决策理由收进 `docs/adr/`，过程见 `docs/HANDOFF.md`。
>
> **代码注释里残留的 `spec x.y` 怎么读**：`docs/spec.md` 已并入本文并删除，代码中仍偶见
> `spec 3.x / 4.x / 5 / 6.x` 这类引用——**节号与本文一致**，直接查对应章节。唯一例外是交互契约：
> 早期规格把它编在 §7（`spec 7.2 / 7.3 / 7.4`），本文改到了 §8.2 / §8.3 / §8.4。

## 1. 产品定位与边界

- **核心功能**：粘贴/输入一条记录（如视频链接）→ 打多维标签 → 归档保存。
- **非目标**：不做富文本编辑、不做多设备实时同步、不做系统级分享接入（采集方式是"从别处复制 → 打开 App → 粘贴"）。
- **使用频率**：低频、偶发，交互路径必须短、无冗余步骤。
- **安全等级**：本地加密，生物验证解锁。单设备自用，不联网。

## 2. 技术选型

| 层面 | 选择 | 理由 |
|---|---|---|
| 平台 | 原生 Android | 单平台目标（小米 14 / HyperOS），原生更利于深度接入安全原语 |
| 语言 | Kotlin | 空安全减少运行时崩溃 |
| UI | Jetpack Compose | 官方现代方案，适合小而美的少页应用 |
| 本地数据库 | Room（driver 模式） | 编译期校验 + Migration 机制，保证结构可演进且不丢历史数据 |
| 加密 | SQLCipher（整库加密） | 攻击面小（单机、不联网），整库加密性价比高于字段级 |
| 密钥管理 | Android Keystore + 信封加密（恢复密钥同步实现） | 硬件级保护 + 调试时可反复重置密钥而不丢数据 |
| 生物验证 | BiometricPrompt API，冷启动触发 + 60 秒后台宽限 | 访问控制层，不参与数据加密逻辑本身 |

依赖纪律（不引 Hilt / Navigation / kotlinx-serialization 等）的背景见 `docs/adr/0004-少依赖纪律.md`。

## 3. 数据模型

标签体系是**多维分面分类（faceted classification）**，不是树状层级。`#长视频#萌宠#多镜头` 中每个标签属于不同维度（时长/主题/手法），互不隶属。

### 3.1 表结构

```kotlin
@Entity(tableName = "item")
data class Item(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,        // 粘贴/输入的正文（链接、文本等）
    val note: String? = null,   // 预留：补充备注
    val createdAt: Long,        // epoch millis
    val updatedAt: Long
)

@Entity(
    tableName = "tag",
    indices = [Index(value = ["namespace", "normalizedValue"], unique = true)]
)
data class Tag(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val namespace: String,          // 维度，如 "长度"/"主题"/"手法"
    val value: String,              // 展示用原始值，如 "MV"
    val normalizedValue: String     // 归一化后用于去重匹配，如 "mv"（见 3.3）
)

@Entity(
    tableName = "item_tag",
    primaryKeys = ["itemId", "tagId"],
    foreignKeys = [
        ForeignKey(entity = Item::class, parentColumns = ["id"], childColumns = ["itemId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Tag::class, parentColumns = ["id"], childColumns = ["tagId"], onDelete = ForeignKey.CASCADE)
    ]
)
data class ItemTag(
    val itemId: Long,
    val tagId: Long,
    val sortOrder: Int = 0      // 预留：标签展示顺序（实际排序偏好归展示层）
)
```

当前数据库版本 **v3**；历史 schema 在 `app/schemas/`，必须入库。

### 3.2 设计原则

- **namespace 不写死枚举**：新增维度（如"评分""地点"）只加数据，不改表结构。
- **数据表不存展示相关字段**（颜色、排序偏好归展示层）——导出数据"哑"而规整。
- **零预置 namespace / value**：首次使用时标签面板为空，由用户自建。追求的是体系逻辑完备——新建维度、新建值、值归属维度这套规则自洽、无歧义、无特例。
- **杜绝游离标签靠两层，缺一不可**：① 数据层 `(namespace, normalizedValue)` 联合唯一索引——挡住同维度内重复；② 写入口 `TagRepository.normalizeNamespace()` 强制 namespace 非空——挡住空 namespace。namespace 本身不折叠大小写（中文维度名无此问题；若用英文维度名需加 `normalizedNamespace` 列并写迁移）。
- **全文检索预留**：数据量增长后可在 `content` 上加 FTS5 虚拟表，无需改主表（见 `HANDOFF.md` 尾部的拓展存档）。

### 3.3 标签归一化规则（用户无感）

- 用户输入的原始大小写/格式保留在 `value` 用于展示。
- 另维护 `normalizedValue`（统一小写、去除首尾空格），唯一索引建在 `(namespace, normalizedValue)`。
- 效果：输入 "MV" 与 "mv" 识别为同一标签（展示为最早创建的大小写形式），用户无需感知。

## 4. 加密架构（信封加密 / Key Wrapping）

### 4.1 核心结构

```
                    ┌─────────────────────┐
                    │   DEK（数据加密密钥）  │  ← 唯一，用于加解密 .db 文件
                    └──────────┬───────────┘
              ┌─────────────────┴─────────────────┐
              │                                     │
     ┌────────▼────────┐                 ┌──────────▼──────────┐
     │  副本A：Keystore  │                 │  副本B：主密码派生密钥  │
     │  硬件密钥加密DEK   │                 │  （PBKDF2 60万迭代）  │
     │  → 生物验证解锁     │                 │  加密DEK，单独存放     │
     └──────────────────┘                 └──────────────────────┘
      （日常使用路径）                        （换机 / 救急退路）
```

- **只有一把 DEK**，db 只加密一次；两条路径是两把不同的钥匙，锁同一个信封。
- **副本 A（日常）**：Keystore 硬件密钥加密 DEK。生物验证 → Keystore 解密 → 明文 DEK → 解密 db。密钥物理不可导出。
- **副本 B（恢复，最先实现）**：主密码经 PBKDF2 高强度派生后加密 DEK，密文由用户自行离线保管。开发期用途：反复调试 Keystore 时随时找回同一把 DEK，不必每次清空重建。
- 吊销恢复路径只需删除副本 B 密文，副本 A 不受影响，db 无需重新加密。
- 决策理由见 `docs/adr/0002-信封加密与双副本.md`。

### 4.2 Keystore 密钥生成参数（已锁定）

```kotlin
val keyGenParameterSpec = KeyGenParameterSpec.Builder(
    "notes_app_dek_wrapper",
    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
)
    .setKeySize(256)                                   // spec 片段未写，实现显式锁定 256 位
    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
    .setUserAuthenticationRequired(true)
    .setInvalidatedByBiometricEnrollment(false)  // 关闭：新增/修改指纹不使密钥失效
    .build()
```

- `setInvalidatedByBiometricEnrollment(false)`：Android 默认 `true`（录入新指纹后旧密钥失效）。本项目手动关闭——改指纹不该锁死数据。可选的「高安全模式」默认关闭，切换规则见 `AGENTS.md`「加密」一节。

### 4.3 已知边界

| 场景 | 结果 |
|---|---|
| 手机丢失/被盗 | 安全（密钥锁在硬件里，无恢复密钥密文外泄前提下） |
| 换新设备 / App 被误卸载清数据 | 通过主密码（副本 B）+ 导出文件恢复 |
| App 升级安装（同包名+同签名） | 密钥保留，可正常解密 |
| 新增/修改指纹录入 | 不受影响，密钥不失效（默认关闭失效限制） |
| 恢复密钥密文泄露 + 主密码被破解 | 数据可被解密（安全上限降为主密码强度，主动接受的权衡） |

主密码在内存中以 `String` 传递、无法主动清零，是有意不修的已知限制（威胁模型见 `HANDOFF.md` §4「已知限制」）。

### 4.4 解锁方式与扩展点

- **不做 PIN 兜底**。目标设备是自己的小米 14，已录入指纹，单设备自用场景下 PIN 是纯负担。
- **无生物特征设备不做降级，直接亮主密码输入**。副本 B 的主密码路径始终在——这是已交付的真机行为，比"提示后退出"更宽，不影响可用性。
- **扩展点是 `BiometricUnlockActions` 接口 + `LockController` 状态机报到口**，不是 App 内的验证器接口。早期曾设计 `AuthGate`/`UnlockMethod` 弹出式验证器接口并配 `Unlocking` 中间态；2026-10-04 审计发现 BiometricPrompt 在 App 之外完成验证，App 自身不存在可停留的中间态，该接口生产走不到、留着是陷阱，遂连同第三态一起删除。将来加新解锁方式，扩展 `BiometricUnlockActions` 的实现即可（可测性动机见 `docs/adr/0005-无-app-内验证器中间态.md`）。
- 界面文案只写"指纹"不写"人脸"：小米的人脸是弱生物识别（WEAK），解不了 Keystore 的 auth-per-use 钥匙。

### 4.5 其他安全注意事项

- `AndroidManifest.xml` 显式 `android:allowBackup="false"` + `dataExtractionRules` 排除数据库路径，防止系统备份把加密库同步上云。
- 签名证书双份备份（keystore + 口令）：丢失等同于永久失去"以同一 App 身份升级安装"的能力，重要性不低于恢复密钥。

## 5. 数据库版本管理（Room Migration）

- 从第一天起带版本号（`@Database(version = N)`），当前 v3；每版本 schema 导出到 `app/schemas/` 并入库，用于迁移回归测试。
- 每次表结构变更必须编写 `Migration(oldVersion, newVersion)`，**禁止 `fallbackToDestructiveMigration()`**（结构不匹配时清空库，与核心需求冲突）。
- 不做自动损坏检测/修复（过度工程）。灾难恢复依赖用户手动定期导出，责任明确落在使用习惯上，架构层不做隐性承诺。
- 开库在 `DatabaseProvider`（接缝 A）；driver 模式下事务走 `data/db/Transactions.kt`（`withTransaction` 要 openHelper，driver 模式没有）。

## 6. 导出方案

### 6.1 JSON Schema（v1）

```json
{
  "schema_version": 1,
  "exported_at": "2026-09-29T10:00:00+08:00",
  "items": [
    {
      "id": 1,
      "content": "https://example.com/video/xxx",
      "note": null,
      "created_at": 1758000000000,
      "tags": [
        { "namespace": "长度", "value": "长视频" },
        { "namespace": "主题", "value": "萌宠" }
      ]
    }
  ]
}
```

### 6.2 规则

- **`schema_version` 必须存在**，格式变化时递增，解析按版本分支处理，避免新旧混读出错。
- 导出只反映核心数据表，不含展示层信息及内部 `normalizedValue`（只保留用户可读的 `value`）。
- 导出格式与内部表结构解耦：内部表怎么改，只要导出脚本更新 schema_version，历史导出文件仍可解析。
- 两形态：加密（复用副本 B 的 KDF+信封，用途标识 `noteone-export`）与明文；加密导出前先用主密码核对恢复密钥。导入只做合并追加，去重键 `(content, createdAt)`，整批事务落库、天然幂等。

## 7. 架构接缝（两处，不得绕过）

「加密后置不等于返工」全靠这两处实现——换加密实现时其他层一行没改。

- **接缝 A — `data/db/DatabaseProvider.kt`**：全项目唯一知道「怎么打开数据库」的地方。明文阶段实现已删除，现在是 `SqlCipherDatabaseProvider`（raw key 模式，旧口令库自动 rekey 迁移）。Entity / DAO / Repository / ViewModel / UI 一律不接触 `Room.databaseBuilder`。
- **接缝 B — `ui/lock/LockController.kt`**：入口状态机只有 `Locked ⇄ Unlocked` 两态。UI 从第一天就按"数据要等解锁后才有"来写。指纹验证由系统 BiometricPrompt 在 App 之外完成，成功后调 `completeUnlock()` 报到。

`AppContainer.kt` 是手工依赖容器，装配所有组件并持有会话 DEK（只活在内存）；解锁后 `openDatabase()` 才开库。接缝的由来见 `docs/adr/0001-接缝-ab-加密后置.md`。

## 8. 交互行为契约

1. **解锁门禁**：冷启动 / 进程被杀后必须验证；退后台 60 秒内回来不重复验证；超过 60 秒重新验证。宽限期内 DEK 常驻内存、库保持打开，只挡一层 UI。生命周期接线在 `onStart`/`onStop`。无生物特征处理见 §4.4。
2. **主界面**：列表展示已归档条目（内容摘要 + 标签），按标签筛选。筛选语义：同维度取「或」、跨维度取「且」（分面标准）。
3. **新建记录**：点击"新建" → 输入框（用户主动点"粘贴"，不后台监听剪贴板）→ 按 namespace 分组打标签（输入时模糊匹配已有标签，常驻新建入口）→ 保存。
4. **标签管理**：查看各 namespace 下所有标签，支持同义标签合并 / 同维度重命名 / 滑开删除。**不做引用计数**（用户拍板，见 `HANDOFF.md` §5）。
5. **导出 / 恢复密钥**：见 §6 与 `AGENTS.md`。

## 9. 开发顺序（历史计划）

> 已全部完成。实际执行与实证见 `docs/HANDOFF.md` §6；本节约留作设计脉络参考。

0. **探针与接缝**：git 规范 → SQLCipher 薄探针 → 接缝 A / B → `allowBackup=false`
1. **明文数据层**：Room 三表 + `normalizedValue` + Migration
2. **核心交互**：新建记录 + 打标签 + 列表筛选（做完即有一个能用的工具）
3. **加密栈**：恢复密钥 → SQLCipher（换接缝 A）→ Keystore DEK → BiometricPrompt（接缝 B）
4. **导出与加固**：JSON 导出 → 签名证书双份备份 → 标签管理页

阶段 2→3 之间明文测试数据直接清掉，不写搬迁代码。

## 10. 架构决策记录（ADR）

只记「为什么」，不记「是什么」。质疑某个取舍时读对应 ADR：

- `docs/adr/0001-接缝-ab-加密后置.md` — 为何用两处接缝保证加密后置不返工
- `docs/adr/0002-信封加密与双副本.md` — 一把 DEK、两份密文、恢复密钥最先
- `docs/adr/0003-raw-key-模式.md` — DEK 当口令导致 1 秒开库，改 raw key 的实测依据
- `docs/adr/0004-少依赖纪律.md` — 不引 Hilt / Navigation / kotlinx-serialization 的取舍与冲突史
- `docs/adr/0005-无-app-内验证器中间态.md` — 为何废除 Unlocking 中间态与弹出式验证器接口
