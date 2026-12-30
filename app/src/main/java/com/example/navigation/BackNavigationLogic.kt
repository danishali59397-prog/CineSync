package com.example.navigation

/**
 * Pure-Kotlin deterministic BackHandler priority state machine.
 * Hierarchy:
 *   1. Close dialogs / bottom sheets / chat drawer first
 *   2. Show leave-room confirm dialog when inside an active player room
 *   3. Double-Back-to-Exit guard on Home screen (within 2000ms window)
 */
object BackNavigationLogic {

  sealed class BackAction {
    data object CloseTopOverlay : BackAction()
    data object DismissLeaveConfirm : BackAction()
    data object PromptLeaveRoom : BackAction()
    data object LeaveSoloPlayer : BackAction()
    data class ShowExitToast(val timestampMs: Long) : BackAction()
    data object ExitApp : BackAction()
  }

  const val DOUBLE_BACK_EXIT_WINDOW_MS = 2000L

  fun resolveBack(
    hasNonLeaveOverlay: Boolean,
    showLeaveConfirm: Boolean,
    isInPlayerRoom: Boolean,
    isSoloMode: Boolean,
    lastHomeBackMs: Long,
    nowMs: Long,
  ): BackAction {
    if (showLeaveConfirm) return BackAction.DismissLeaveConfirm
    if (hasNonLeaveOverlay) return BackAction.CloseTopOverlay
    if (isInPlayerRoom) {
      return if (isSoloMode) BackAction.LeaveSoloPlayer else BackAction.PromptLeaveRoom
    }
    return if (lastHomeBackMs > 0L && (nowMs - lastHomeBackMs) in 0L..DOUBLE_BACK_EXIT_WINDOW_MS) {
      BackAction.ExitApp
    } else {
      BackAction.ShowExitToast(nowMs)
    }
  }
}
