package com.jack.compat

/**
 * 运行时权限检查与请求后的统一状态模型。
 *
 * 覆盖 Android 6.0 (API 23) 至 Android 16+ (API 36+) 原生权限语义：
 * - 完整授权（PackageManager + AppOps 双重放行）
 * - 部分授权（Android 14+ 照片和视频选择器 `READ_MEDIA_VISUAL_USER_SELECTED`）
 * - 普通拒绝（可再次弹窗申请或展示用途说明）
 * - 永久拒绝（不再询问 / Android 11+ 连续两次拒绝，需引导进入系统设置页）
 * - AppOps 拦截（PackageManager 放行但 AppOps 显式拒绝）
 */
enum class PermissionState {
    /** 已完整授予，且 AppOps 校验通过。 */
    GRANTED,

    /** 部分授予（例如 Android 14+ 用户仅选择了部分照片/视频访问）。 */
    PARTIALLY_GRANTED,

    /** 未授予，但仍可再次向用户发起权限请求。 */
    DENIED,

    /** 已被永久拒绝，系统将不再弹出授权框，需要引导用户前往应用设置页手动开启。 */
    PERMANENTLY_DENIED,

    /** 系统包权限已授予，但被 AppOpsManager 拒绝或忽略。 */
    DENIED_APP_OP;

    /** 是否具备可用的访问能力（包含完整授权与部分授权）。 */
    val isUsable: Boolean
        get() = this == GRANTED || this == PARTIALLY_GRANTED
}
