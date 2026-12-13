package io.github.hexgmskr.noteone.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * 浅色方案：角色 → tone 的对应关系与 AndroidX `ColorLightTokens` 一致（primary 取 tone 40、
 * 容器 90、底色 98）。**取值见 `Color.kt`**——除 primary 一组按 OKLCH 降过色度外均为官方基线值。
 * `internal` 而非 `private`：`ThemeContrastTest` 要拿这两个真实对象验 WCAG，复制一份色值去测
 * 就等于没测界面在用的那套。
 */
internal val LightColorScheme = lightColorScheme(
    primary                  = Primary40,
    onPrimary                = Primary100,
    primaryContainer         = Primary90,
    onPrimaryContainer       = Primary10,
    inversePrimary           = Primary80,
    secondary                = Secondary40,
    onSecondary              = Secondary100,
    secondaryContainer       = Secondary90,
    onSecondaryContainer     = Secondary10,
    tertiary                 = Tertiary40,
    onTertiary               = Tertiary100,
    tertiaryContainer        = Tertiary90,
    onTertiaryContainer      = Tertiary10,
    background               = Neutral98,
    onBackground             = Neutral10,
    surface                  = Neutral98,
    onSurface                = Neutral10,
    surfaceVariant           = NeutralVariant90,
    onSurfaceVariant         = NeutralVariant30,
    surfaceTint              = Primary40,
    inverseSurface           = Neutral20,
    inverseOnSurface         = Neutral95,
    error                    = Error40,
    onError                  = Error100,
    errorContainer           = Error90,
    onErrorContainer         = Error10,
    outline                  = NeutralVariant50,
    outlineVariant           = NeutralVariant80,
    scrim                    = Neutral0,
    surfaceBright            = Neutral98,
    surfaceDim               = Neutral87,
    surfaceContainer         = Neutral94,
    surfaceContainerHigh     = Neutral92,
    surfaceContainerHighest  = Neutral90,
    surfaceContainerLow      = Neutral96,
    surfaceContainerLowest   = Neutral100,
)

/** 深色方案：同一张表，tone 换成 80 / 30 / 6（对应 `ColorDarkTokens`），取值同样见 `Color.kt`。 */
internal val DarkColorScheme = darkColorScheme(
    primary                  = Primary80,
    onPrimary                = Primary20,
    primaryContainer         = Primary30,
    onPrimaryContainer       = Primary90,
    inversePrimary           = Primary40,
    secondary                = Secondary80,
    onSecondary              = Secondary20,
    secondaryContainer       = Secondary30,
    onSecondaryContainer     = Secondary90,
    tertiary                 = Tertiary80,
    onTertiary               = Tertiary20,
    tertiaryContainer        = Tertiary30,
    onTertiaryContainer      = Tertiary90,
    background               = Neutral6,
    onBackground             = Neutral90,
    surface                  = Neutral6,
    onSurface                = Neutral90,
    surfaceVariant           = NeutralVariant30,
    onSurfaceVariant         = NeutralVariant80,
    surfaceTint              = Primary80,
    inverseSurface           = Neutral90,
    inverseOnSurface         = Neutral20,
    error                    = Error80,
    onError                  = Error20,
    errorContainer           = Error30,
    onErrorContainer         = Error90,
    outline                  = NeutralVariant60,
    outlineVariant           = NeutralVariant30,
    scrim                    = Neutral0,
    surfaceBright            = Neutral24,
    surfaceDim               = Neutral6,
    surfaceContainer         = Neutral12,
    surfaceContainerHigh     = Neutral17,
    surfaceContainerHighest  = Neutral22,
    surfaceContainerLow      = Neutral10,
    surfaceContainerLowest   = Neutral4,
)

/**
 * 应用主题。浅色/深色跟随系统，**色相固定**。
 *
 * [dynamicColor] 默认 `false`：2026-12-13 系统升级 HyperOS 4 / Android 17 后，动态取色
 * 的种子变成桌面壁纸（`color_source=home_wallpaper`，几何超级壁纸），实测浅色下最高
 * 饱和度只有 0.10、卡片对底色对比度 1.21:1，整页读作"发灰"。改为固定基线后，
 * 观感不再随壁纸和系统版本漂移。
 *
 * 想恢复"跟壁纸取色"，把默认值改回 `true`，或调用处显式传 `dynamicColor = true`。
 */
@Composable
fun NoteONETheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
