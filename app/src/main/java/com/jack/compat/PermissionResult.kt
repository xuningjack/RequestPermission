package com.jack.compat

/**
 * 一次权限请求流程结束后的结构化结果。
 */
data class PermissionResult(
    /** 每个目标权限对应的最终状态。 */
    val states: Map<String, PermissionState>,
    /** 授权交互是否被系统或用户意外中断（例如回调返回空数组/空 Map）。 */
    val isCancelled: Boolean = false,
) {
    /** 已完整授予的权限列表。 */
    val granted: List<String>
        get() = states.filterValues { it == PermissionState.GRANTED }.keys.toList()

    /** 已部分授予的权限列表（如 Android 14+ 部分照片/视频访问）。 */
    val partiallyGranted: List<String>
        get() = states.filterValues { it == PermissionState.PARTIALLY_GRANTED }.keys.toList()

    /** 普通拒绝（可再次弹窗申请）的权限列表。 */
    val denied: List<String>
        get() = states.filterValues { it == PermissionState.DENIED }.keys.toList()

    /** 永久拒绝（需引导进入应用设置页）的权限列表。 */
    val permanentlyDenied: List<String>
        get() = states.filterValues { it == PermissionState.PERMANENTLY_DENIED }.keys.toList()

    /** 系统包权限通过但被 AppOps 拦截的权限列表。 */
    val deniedByAppOp: List<String>
        get() = states.filterValues { it == PermissionState.DENIED_APP_OP }.keys.toList()

    /** 所有目标权限是否均已完整授予。 */
    val isAllGranted: Boolean
        get() = !isCancelled && states.values.all { it == PermissionState.GRANTED }

    /** 所有目标权限是否均已具备可用访问权（包含完整授权与部分授权）。 */
    val hasUsableAccess: Boolean
        get() = !isCancelled && states.values.all { it.isUsable }

    /** 是否存在被永久拒绝的权限。 */
    val hasPermanentlyDenied: Boolean
        get() = permanentlyDenied.isNotEmpty()

    /** 是否存在需要进入系统设置页恢复的权限（永久拒绝或 AppOps 拦截）。 */
    val requiresSettingsRedirect: Boolean
        get() = permanentlyDenied.isNotEmpty() || deniedByAppOp.isNotEmpty()
}
