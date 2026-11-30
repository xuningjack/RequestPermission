package com.jack.compat

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process

/**
 * 底层权限探针抽象，隔离 Android Framework 依赖以支持纯 JVM 单元测试。
 */
internal interface PermissionProbe {
    fun checkPackagePermission(permission: String): Int
    fun permissionToOp(permission: String): String?
    fun checkSelfOpMode(op: String, sdkInt: Int): Int
}

private class AndroidPermissionProbe(
    private val context: Context,
) : PermissionProbe {
    override fun checkPackagePermission(permission: String): Int =
        context.checkPermission(permission, Process.myPid(), Process.myUid())

    override fun permissionToOp(permission: String): String? =
        AppOpsCompat.permissionToOp(permission)

    override fun checkSelfOpMode(op: String, sdkInt: Int): Int =
        AppOpsCompat.checkSelfOpNoThrow(
            context = context,
            op = op,
        )
}

/**
 * 结合 PackageManager 与 AppOpsManager 的双重权限检测器。
 *
 * 支持：
 * 1. 自动按设备 API 版本解析历史存储/媒体权限；
 * 2. 精确识别 Android 14+ (API 34+) 的“部分媒体授权”状态；
 * 3. 在系统层返回 GRANTED 后追加只读 AppOps 校验，捕获被系统策略静默拦截的场景。
 */
object PermissionChecker {

    /**
     * 检查当前应用对单个权限的实时授权状态（支持自动版本映射）。
     */
    fun checkSelfPermission(
        context: Context,
        permission: String,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): PermissionState = checkSelfPermission(
        probe = AndroidPermissionProbe(context),
        permission = permission,
        sdkInt = sdkInt,
    )

    internal fun checkSelfPermission(
        probe: PermissionProbe,
        permission: String,
        sdkInt: Int,
    ): PermissionState {
        val resolved = PermissionCompatResolver.resolveForRequest(listOf(permission), sdkInt)
        if (resolved.isEmpty()) {
            // 当前系统版本无需运行时申请（例如 API < 33 的 POST_NOTIFICATIONS）
            return PermissionState.GRANTED
        }

        val primaryPermissions = resolved.filterNot {
            it == PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED
        }

        if (primaryPermissions.isEmpty()) {
            return checkRawPermission(probe, resolved.first(), sdkInt)
        }

        val primaryStates = primaryPermissions.map { checkRawPermission(probe, it, sdkInt) }
        if (primaryStates.all { it == PermissionState.GRANTED }) {
            return PermissionState.GRANTED
        }

        // Android 14+ 视觉媒体部分授权兜底识别
        if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            primaryPermissions.any { PermissionCompatResolver.isFullVisualMediaPermission(it) }
        ) {
            val partialState = checkRawPermission(
                probe = probe,
                permission = PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED,
                sdkInt = sdkInt,
            )
            if (partialState == PermissionState.GRANTED) {
                return PermissionState.PARTIALLY_GRANTED
            }
        }

        return if (primaryStates.any { it == PermissionState.DENIED_APP_OP }) {
            PermissionState.DENIED_APP_OP
        } else {
            PermissionState.DENIED
        }
    }

    /**
     * 直接对单个原始权限字符串执行 PackageManager + AppOps 双重检测（不做版本重映射）。
     */
    fun checkRawPermission(
        context: Context,
        permission: String,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): PermissionState = checkRawPermission(
        probe = AndroidPermissionProbe(context),
        permission = permission,
        sdkInt = sdkInt,
    )

    internal fun checkRawPermission(
        probe: PermissionProbe,
        permission: String,
        sdkInt: Int,
    ): PermissionState {
        val grantResult = probe.checkPackagePermission(permission)
        if (grantResult != PackageManager.PERMISSION_GRANTED) {
            return PermissionState.DENIED
        }

        val op = probe.permissionToOp(permission) ?: return PermissionState.GRANTED
        val opMode = probe.checkSelfOpMode(op = op, sdkInt = sdkInt)
        return if (AppOpsCompat.isExplicitlyDenied(opMode)) {
            PermissionState.DENIED_APP_OP
        } else {
            PermissionState.GRANTED
        }
    }

    /** 批量检查一组权限的实时状态，键为调用方传入的原始权限名。 */
    fun checkPermissions(
        context: Context,
        permissions: Collection<String>,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Map<String, PermissionState> =
        permissions.associateWith { checkSelfPermission(context, it, sdkInt) }

    /** 是否已完整授予指定权限。 */
    fun isGranted(
        context: Context,
        permission: String,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean = checkSelfPermission(context, permission, sdkInt) == PermissionState.GRANTED

    /** 是否具备可用权限（包含完整授予及 Android 14+ 部分媒体授予）。 */
    fun hasUsableAccess(
        context: Context,
        permission: String,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean = checkSelfPermission(context, permission, sdkInt).isUsable
}
