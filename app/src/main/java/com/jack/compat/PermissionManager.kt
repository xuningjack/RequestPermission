package com.jack.compat

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat

/**
 * 基于 Jetpack Activity Result API 的现代 Kotlin 权限请求管理器。
 *
 * 相比旧版 `ActivityCompat.requestPermissions + onRequestPermissionsResult`：
 * 1. 消除脆弱的 `requestCode` 管理与空数组越界风险；
 * 2. 自动通过 [PermissionCompatResolver] 适配 Android 6.0 ~ 16+ 权限差异；
 * 3. 结合 [PermissionChecker] 做 PackageManager + AppOps 双重检测；
 * 4. 完整识别 Android 14+ 部分媒体授权及永久拒绝状态，提供一键跳转系统设置页工具方法。
 *
 * 请在 [ComponentActivity] 初始化或 `onCreate` 中实例化本类（遵循 `registerForActivityResult` 生命周期要求）。
 */
class PermissionManager(
    private val activity: ComponentActivity,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
) {
    private var pendingRequest: PendingRequest? = null

    private val multiplePermissionsLauncher: ActivityResultLauncher<Array<String>> =
        activity.registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions(),
        ) { grantResults ->
            val current = pendingRequest ?: return@registerForActivityResult
            pendingRequest = null

            val result = PermissionResultEvaluator.evaluate(
                requestedPermissions = current.permissionsToRequest,
                preGrantedStates = current.preGrantedStates,
                grantResults = grantResults,
                sdkInt = sdkInt,
                shouldShowRationale = { permission ->
                    ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
                },
                appOpsCheck = { permission ->
                    PermissionChecker.checkRawPermission(activity, permission, sdkInt)
                },
            )
            current.onResult(result)
        }

    /** 请求单个权限（自动按设备 API 级别做兼容映射）。 */
    fun request(
        permission: String,
        onResult: (PermissionResult) -> Unit,
    ) {
        request(listOf(permission), onResult)
    }

    /** 批量请求多个权限（自动按设备 API 级别映射、去重并过滤已完整授予的权限）。 */
    fun request(
        permissions: Collection<String>,
        onResult: (PermissionResult) -> Unit,
    ) {
        val resolved = PermissionCompatResolver.resolveForRequest(permissions, sdkInt)
        if (resolved.isEmpty()) {
            onResult(PermissionResult(states = emptyMap(), isCancelled = false))
            return
        }

        val hasFullVisualMedia = resolved.any {
            PermissionCompatResolver.isFullVisualMediaPermission(it)
        }

        val preGranted = LinkedHashMap<String, PermissionState>()
        val toRequest = mutableListOf<String>()

        for (permission in resolved) {
            if (hasFullVisualMedia &&
                permission == PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED
            ) {
                // 伴生权限随主视觉媒体权限一同评估，如果主权限需要请求则一并携带
                continue
            }

            val state = PermissionChecker.checkRawPermission(activity, permission, sdkInt)
            if (state == PermissionState.GRANTED) {
                preGranted[permission] = PermissionState.GRANTED
            } else {
                toRequest.add(permission)
            }
        }

        // 在 Android 14+ 上，若仍有主视觉媒体权限待请求，同时附上 READ_MEDIA_VISUAL_USER_SELECTED
        if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            toRequest.any { PermissionCompatResolver.isFullVisualMediaPermission(it) }
        ) {
            toRequest.add(PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED)
        }

        if (toRequest.isEmpty()) {
            onResult(PermissionResult(states = preGranted, isCancelled = false))
            return
        }

        pendingRequest = PendingRequest(
            permissionsToRequest = toRequest,
            preGrantedStates = preGranted,
            onResult = onResult,
        )
        multiplePermissionsLauncher.launch(toRequest.toTypedArray())
    }

    private data class PendingRequest(
        val permissionsToRequest: List<String>,
        val preGrantedStates: Map<String, PermissionState>,
        val onResult: (PermissionResult) -> Unit,
    )

    companion object {
        /**
         * 跳转当前应用的系统详情设置页，用于用户手动恢复被永久拒绝或被 AppOps 拦截的权限。
         * @return 是否成功发起跳转。
         */
        fun openAppSettings(context: Context): Boolean {
            val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(detailsIntent)
                true
            } catch (_: ActivityNotFoundException) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                    true
                }.getOrDefault(false)
            }
        }
    }
}
