package io.github.hexgmskr.noteone

import android.app.Application

/**
 * 进程级容器宿主。
 *
 * **为什么容器不能放在 Activity 里**：[AppContainer] 持有 DEK（`sessionKey`）、
 * 已打开的数据库、以及锁状态机 [io.github.hexgmskr.noteone.ui.lock.LockController]。
 * 放在 `MainActivity` 时，任何一次 Activity 重建都会 new 一个新容器：
 *
 * - `sessionKey` 变 null，数据库连接关闭
 * - 新的 `LockController` 初始态是 `Locked`，而 `onForeground()` 在非 `Unlocked` 时
 *   直接返回 —— 60 秒宽限期失效，于是**旋转屏幕必弹指纹**，体验接近重开 App
 *
 * 提到 Application 之后，配置变更不再重建容器：`onStop → onBackground` 记录时刻，
 * 重建后 `onStart → onForeground` 发现未超时就保持 `Unlocked`，宽限期恢复原有语义。
 *
 * **注意**：容器构造 ≠ 打开数据库。`sessionKey` 仍为 null 直到解锁成功，
 * 与 [AppContainer] 注释里「不能在进程启动时就开库」的约束一致。
 *
 * **配套约束**：容器进程级存活，意味着「最后一个 Activity 结束但进程没死」时
 * DEK 仍会在内存里。`MainActivity.onDestroy` 在 `isFinishing` 时会主动
 * `lockNow()` + `clearSession()`，保证再次打开仍要验证（见那里的注释）。
 */
class NoteOneApp : Application() {

    /**
     * 全进程唯一的依赖容器。
     *
     * 用 `by lazy` 而非在 `onCreate` 里直接构造：Application 启动阶段做的事越少越好，
     * 首次访问发生在第一个 Activity 的 `onCreate`，创建时序与改造前一致。
     */
    val container: AppContainer by lazy { AppContainer(this) }
}
