package com.jack.compat

import android.os.Build

/**
 * 权限弹窗回调结果的纯函数评估器。
 *
 * 与 Android UI 生命周期解耦，确保所有 Android 版本（API 23 ~ 36+）的状态判定逻辑
 * 均可由 JVM 单元测试 100% 确定性验证。
 */
internal object PermissionResultEvaluator {

    fun evaluate(
        requestedPermissions: List<String>,
        preGrantedStates: Map<String, PermissionState>,
        grantResults: Map<String, Boolean>,
        sdkInt: Int = Build.VERSION.SDK_INT,
        shouldShowRationale: (String) -> Boolean,
        appOpsCheck: (String) -> PermissionState,
    ): PermissionResult {
        val resultStates = LinkedHashMap<String, PermissionState>(preGrantedStates)

        // 当有权限发起请求，但系统回调返回空 Map 时，说明权限弹窗交互被系统中断或取消
        if (requestedPermissions.isNotEmpty() && grantResults.isEmpty()) {
            for (permission in requestedPermissions) {
                if (permission != PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED ||
                    !hasFullVisualMediaIn(requestedPermissions)
                ) {
                    if (!resultStates.containsKey(permission)) {
                        resultStates[permission] = PermissionState.DENIED
                    }
                }
            }
            return PermissionResult(states = resultStates, isCancelled = true)
        }

        val hasFullVisualMedia = hasFullVisualMediaIn(requestedPermissions)
        val hasPartialVisualMediaGranted =
            sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                isPartialVisualMediaGranted(grantResults, appOpsCheck)

        for (permission in requestedPermissions) {
            // 若本次同时请求了主视觉媒体权限（图片/视频），伴生权限折叠进主权限状态，避免重复上报
            if (hasFullVisualMedia &&
                permission == PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED
            ) {
                continue
            }

            val isGrantedBySystem = grantResults[permission] == true
            val evaluatedState = when {
                isGrantedBySystem -> {
                    val checked = appOpsCheck(permission)
                    if (checked == PermissionState.DENIED_APP_OP) {
                        PermissionState.DENIED_APP_OP
                    } else {
                        PermissionState.GRANTED
                    }
                }

                hasPartialVisualMediaGranted &&
                    PermissionCompatResolver.isFullVisualMediaPermission(permission) -> {
                    PermissionState.PARTIALLY_GRANTED
                }

                shouldShowRationale(permission) -> PermissionState.DENIED
                else -> PermissionState.PERMANENTLY_DENIED
            }

            resultStates[permission] = evaluatedState
        }

        return PermissionResult(states = resultStates, isCancelled = false)
    }

    private fun hasFullVisualMediaIn(permissions: Collection<String>): Boolean =
        permissions.any { PermissionCompatResolver.isFullVisualMediaPermission(it) }

    private fun isPartialVisualMediaGranted(
        grantResults: Map<String, Boolean>,
        appOpsCheck: (String) -> PermissionState,
    ): Boolean {
        val partialKey = PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED
        val systemGranted = grantResults[partialKey] == true
        if (!systemGranted) {
            return false
        }
        return appOpsCheck(partialKey) != PermissionState.DENIED_APP_OP
    }
}
