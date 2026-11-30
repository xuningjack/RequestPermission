package com.jack.compat

import android.app.AppOpsManager
import android.content.Context
import android.os.Build
import android.os.Process
import androidx.annotation.RequiresApi

/**
 * 面向自身进程的 [AppOpsManager] 跨版本只读兼容封装。
 *
 * 按 Android 系统演进分三代适配：
 * - API 36+ (Android 16+)：`checkOpNoThrow(op, uid, packageName, attributionTag)`
 * - API 29~35 (Android 10~15)：`unsafeCheckOpNoThrow(op, uid, packageName)`
 * - API 23~28 (Android 6~9)：`checkOpNoThrow(op, uid, packageName)`
 *
 * 相比旧版误用 `noteProxyOp`（面向 IPC 代理且会触发 Android 11+ 数据访问审计），
 * 本封装对自身进程进行无副作用、无崩溃的只读 AppOps 检测。
 */
object AppOpsCompat {

    const val MODE_ALLOWED: Int = AppOpsManager.MODE_ALLOWED
    const val MODE_IGNORED: Int = AppOpsManager.MODE_IGNORED
    const val MODE_ERRORED: Int = AppOpsManager.MODE_ERRORED
    const val MODE_DEFAULT: Int = AppOpsManager.MODE_DEFAULT

    /** 将运行时权限名转换为对应的 AppOps 操作名，无对应项时返回 null。 */
    fun permissionToOp(permission: String): String? =
        AppOpsManager.permissionToOp(permission)

    /**
     * 检查当前应用自身的 AppOps 模式。
     * 若系统服务不可用则回退为 [MODE_DEFAULT]，交由标准 PackageManager 权限结果决定。
     */
    fun checkSelfOpNoThrow(
        context: Context,
        op: String,
        uid: Int = Process.myUid(),
        packageName: String = context.packageName,
    ): Int {
        val appOpsManager = context.getSystemService(AppOpsManager::class.java)
            ?: return MODE_DEFAULT

        return runCatching {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA -> {
                    checkOpApi36(appOpsManager, context, op, uid, packageName)
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                    checkOpApi29(appOpsManager, op, uid, packageName)
                }
                else -> {
                    @Suppress("DEPRECATION")
                    appOpsManager.checkOpNoThrow(op, uid, packageName)
                }
            }
        }.getOrDefault(MODE_DEFAULT)
    }

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    private fun checkOpApi36(
        appOpsManager: AppOpsManager,
        context: Context,
        op: String,
        uid: Int,
        packageName: String,
    ): Int = appOpsManager.checkOpNoThrow(op, uid, packageName, context.attributionTag)

    @RequiresApi(Build.VERSION_CODES.Q)
    @Suppress("DEPRECATION")
    private fun checkOpApi29(
        appOpsManager: AppOpsManager,
        op: String,
        uid: Int,
        packageName: String,
    ): Int = appOpsManager.unsafeCheckOpNoThrow(op, uid, packageName)

    /**
     * 判断 AppOps 检查结果是否明确拦截。
     * 注意：在 `checkOpNoThrow` 语义下，[MODE_ALLOWED] 与 [MODE_DEFAULT] 均表示未被 AppOps 拦截。
     */
    fun isExplicitlyDenied(mode: Int): Boolean =
        mode == MODE_IGNORED || mode == MODE_ERRORED
}
