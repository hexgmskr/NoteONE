package io.github.hexgmskr.noteone.ui.nav

/**
 * [Screen] ⇄ 字符串。
 *
 * 用途只有一个：`onSaveInstanceState` 里保存返回栈（`Bundle` 只能装基本类型）。
 *
 * **为什么抽成独立对象**：编解码是纯函数，能在 JVM 单测里跑，不需要设备。
 * 恢复失败是那种「真机上偶发、日志里看不出」的问题，必须靠测试钉住。
 *
 * 格式（故意保持可读，方便 `dumpsys activity` 里核对）：
 * ```
 * list | tagorder | recoverykey | export | edit | edit:<id> | detail:<id>
 * ```
 *
 * 解码遇到不认识的内容返回 `null`，由调用方跳过——**不抛异常**：
 * 恢复路径上抛异常等于启动即崩，而丢一屏最多是回到列表。
 */
internal object ScreenCodec {

    fun encode(screen: Screen): String = when (screen) {
        Screen.List -> "list"
        Screen.TagOrder -> "tagorder"
        Screen.RecoveryKey -> "recoverykey"
        Screen.Export -> "export"
        is Screen.Edit -> screen.itemId?.let { "edit:$it" } ?: "edit"
        is Screen.Detail -> "detail:${screen.itemId}"
    }

    /**
     * 解码。入参可空：`Bundle.getStringArrayList` 声明成 `ArrayList<String!>`，
     * 是平台类型——真混进 null 时按「不认识的项」处理，而不是在半路抛 NPE。
     */
    fun decode(raw: String?): Screen? {
        if (raw == null) return null
        val sep = raw.indexOf(':')
        val head = if (sep < 0) raw else raw.substring(0, sep)
        val arg = if (sep < 0) null else raw.substring(sep + 1)

        return when (head) {
            // 无参数的三屏：带了参数就是脏数据，不认
            "list" -> if (arg == null) Screen.List else null
            "tagorder" -> if (arg == null) Screen.TagOrder else null
            "recoverykey" -> if (arg == null) Screen.RecoveryKey else null
            "export" -> if (arg == null) Screen.Export else null

            // 编辑：有 id = 改既有记录，无 id = 新建
            "edit" -> if (arg == null) Screen.Edit() else arg.toLongOrNull()?.let(Screen::Edit)

            // 详情必须有 id，缺了就是脏数据
            "detail" -> arg?.toLongOrNull()?.let(Screen::Detail)

            else -> null
        }
    }

    /** 整栈编码。给 `Bundle.putStringArrayList` 用。 */
    fun encodeStack(stack: List<Screen>): ArrayList<String> =
        ArrayList<String>(stack.size).apply { stack.forEach { add(encode(it)) } }

    /** 整栈解码。无法识别的项被丢弃，不中断其余项。 */
    fun decodeStack(raw: List<String>?): List<Screen> =
        raw.orEmpty().mapNotNull(::decode)
}
