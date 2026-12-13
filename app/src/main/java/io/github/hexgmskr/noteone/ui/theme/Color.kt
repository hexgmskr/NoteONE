package io.github.hexgmskr.noteone.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Material 3 基线色调表（baseline tonal palette）。
 *
 * 除 primary 一组外，每个值逐项取自 AndroidX `material3` 的基线 token —— `PaletteTokens.kt`
 * （`compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/`，
 * 文件头标注 `VERSION: v0_210`），**不是手调的**。哪些角色取哪个 tone 见 `Theme.kt`。
 *
 * primary 一组于 2026-12-13 在 OKLCH 里把各 tone 的**色度 ×0.66** 重算（L 与 H 不动）：
 * 基线 P40 的 C\*=51.5、深色容器 P30 的 C\*=53.5，而页面其余颜色都在 4–20，主色是画面里
 * 唯一的离群纯度，重量全压在它身上。缩放后 P40 C\*=33.2、P30 C\*=34.7、P80 C\*=23.9，
 * 明度漂移 ≤1.1 L\*、色相漂移 ≤0.7°，因此对比度关系基本不变（白字/P40 6.29、P40/卡片
 * 4.85、P80/深底 11.02、P90/P30 7.09，仍全部过 AA）。
 *
 * 为什么在 OKLCH 而不是 CIELAB 里缩放：Lab 在低明度端色相不稳，同一操作会让 P10 偏 10°，
 * 梯级色相就断了；OKLCH 实测 ≤0.7°。M3 官方的 HCT 同为恒定色相的极坐标空间，但本机没有
 * material-color-utilities，**没有逐值比对过 HCT**，残余差异未量化。
 *
 * 要换色相：用 Material Theme Builder 以固定种子生成整份浅/深方案，整体替换本文件与
 * `Theme.kt` 的映射。**不要单独改某一个值**——tone 之间的关系一旦破坏，对比度就不再由
 * 官方基线保证（上面这组是整条一起缩放的，不是逐值调出来的）。
 */
internal val Primary10 = Color(0xFF1E1449)
internal val Primary20 = Color(0xFF35295E)
internal val Primary30 = Color(0xFF4C4076)
internal val Primary40 = Color(0xFF65588E)
internal val Primary80 = Color(0xFFCDC1ED)
internal val Primary90 = Color(0xFFE8DFF6)
internal val Primary100 = Color(0xFFFFFFFF)

internal val Secondary10 = Color(0xFF1D192B)
internal val Secondary20 = Color(0xFF332D41)
internal val Secondary30 = Color(0xFF4A4458)
internal val Secondary40 = Color(0xFF625B71)
internal val Secondary80 = Color(0xFFCCC2DC)
internal val Secondary90 = Color(0xFFE8DEF8)
internal val Secondary100 = Color(0xFFFFFFFF)

internal val Tertiary10 = Color(0xFF31111D)
internal val Tertiary20 = Color(0xFF492532)
internal val Tertiary30 = Color(0xFF633B48)
internal val Tertiary40 = Color(0xFF7D5260)
internal val Tertiary80 = Color(0xFFEFB8C8)
internal val Tertiary90 = Color(0xFFFFD8E4)
internal val Tertiary100 = Color(0xFFFFFFFF)

internal val Error10 = Color(0xFF410E0B)
internal val Error20 = Color(0xFF601410)
internal val Error30 = Color(0xFF8C1D18)
internal val Error40 = Color(0xFFB3261E)
internal val Error80 = Color(0xFFF2B8B5)
internal val Error90 = Color(0xFFF9DEDC)
internal val Error100 = Color(0xFFFFFFFF)

internal val NeutralVariant30 = Color(0xFF49454F)
internal val NeutralVariant50 = Color(0xFF79747E)
internal val NeutralVariant60 = Color(0xFF938F99)
internal val NeutralVariant80 = Color(0xFFCAC4D0)
internal val NeutralVariant90 = Color(0xFFE7E0EC)

internal val Neutral0 = Color(0xFF000000)
internal val Neutral4 = Color(0xFF0F0D13)
internal val Neutral6 = Color(0xFF141218)
internal val Neutral10 = Color(0xFF1D1B20)
internal val Neutral12 = Color(0xFF211F26)
internal val Neutral17 = Color(0xFF2B2930)
internal val Neutral20 = Color(0xFF322F35)
internal val Neutral22 = Color(0xFF36343B)
internal val Neutral24 = Color(0xFF3B383E)
internal val Neutral87 = Color(0xFFDED8E1)
internal val Neutral90 = Color(0xFFE6E0E9)
internal val Neutral92 = Color(0xFFECE6F0)
internal val Neutral94 = Color(0xFFF3EDF7)
internal val Neutral95 = Color(0xFFF5EFF7)
internal val Neutral96 = Color(0xFFF7F2FA)
internal val Neutral98 = Color(0xFFFEF7FF)
internal val Neutral100 = Color(0xFFFFFFFF)
