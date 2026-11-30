package com.jack.jurisdiction

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.jack.compat.PermissionChecker
import com.jack.compat.PermissionCompatResolver
import com.jack.compat.PermissionManager
import com.jack.compat.PermissionResult
import com.jack.compat.PermissionState
import java.io.File

/**
 * 动态权限申请与敏感能力调用示例页面。
 *
 * 完整覆盖：
 * - 单权限申请（拨打电话）
 * - 多权限批量申请（相机 + 自动适配 Android 6~16+ 的媒体存储权限 + 拨打电话）
 * - 受权限保护的安全拍照（Activity Result API + FileProvider）
 * - 受权限保护的安全拨号（硬件能力校验 + 权限闭环 + 异常兜底）
 * - Android 15/16 Edge-to-Edge WindowInsets 适配
 */
class MainActivity : AppCompatActivity() {

    private lateinit var contentContainer: View
    private lateinit var tvDeviceInfo: TextView
    private lateinit var tvPermissionStatus: TextView
    private lateinit var tvLastResult: TextView
    private lateinit var btnSinglePermission: Button
    private lateinit var btnMultiplePermissions: Button
    private lateinit var btnTakePhoto: Button
    private lateinit var btnMakeCall: Button
    private lateinit var btnOpenSettings: Button

    private lateinit var permissionManager: PermissionManager
    private var lastCaptureFile: File? = null

    private val batchPermissions: List<String>
        get() = buildList {
            add(Manifest.permission.CAMERA)
            addAll(PermissionCompatResolver.mediaImagePermissions())
            add(Manifest.permission.CALL_PHONE)
        }

    private val takePictureLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
            val file = lastCaptureFile
            val message = if (saved && file != null && file.exists()) {
                "拍照成功，照片已安全保存至应用缓存：${file.name}"
            } else {
                file?.delete()
                "已取消拍照或未保存图片"
            }
            updateResultAndToast(message)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_main)
        initViews()
        applySystemBarInsets()

        permissionManager = PermissionManager(this)

        renderDeviceInfo()
        bindActions()
        refreshPermissionStatus()
    }

    private fun initViews() {
        contentContainer = findViewById(R.id.contentContainer)
        tvDeviceInfo = findViewById(R.id.tvDeviceInfo)
        tvPermissionStatus = findViewById(R.id.tvPermissionStatus)
        tvLastResult = findViewById(R.id.tvLastResult)
        btnSinglePermission = findViewById(R.id.btn1)
        btnMultiplePermissions = findViewById(R.id.btn2)
        btnTakePhoto = findViewById(R.id.btn3)
        btnMakeCall = findViewById(R.id.btn4)
        btnOpenSettings = findViewById(R.id.btnOpenSettings)
    }

    override fun onResume() {
        super.onResume()
        // 从系统设置页手动更改权限返回后实时刷新状态
        refreshPermissionStatus()
    }

    private fun applySystemBarInsets() {
        val basePaddingLeft = contentContainer.paddingLeft
        val basePaddingTop = contentContainer.paddingTop
        val basePaddingRight = contentContainer.paddingRight
        val basePaddingBottom = contentContainer.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(contentContainer) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            view.updatePadding(
                left = basePaddingLeft + insets.left,
                top = basePaddingTop + insets.top,
                right = basePaddingRight + insets.right,
                bottom = basePaddingBottom + insets.bottom,
            )
            windowInsets
        }
    }

    private fun renderDeviceInfo() {
        val info = buildString {
            appendLine("系统版本：Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("媒体策略：${PermissionCompatResolver.describeStorageStrategy()}")
            append("兼容范围：minSdk 23 (Android 6.0) ~ targetSdk 36 (Android 16)")
        }
        tvDeviceInfo.text = info
    }

    private fun bindActions() {
        btnSinglePermission.setOnClickListener {
            requestSingleCallPermission()
        }
        btnMultiplePermissions.setOnClickListener {
            requestMultiplePermissions()
        }
        btnTakePhoto.setOnClickListener {
            launchCameraWithPermissionCheck()
        }
        btnMakeCall.setOnClickListener {
            placeCallWithPermissionCheck()
        }
        btnOpenSettings.setOnClickListener {
            if (!PermissionManager.openAppSettings(this)) {
                updateResultAndToast("无法打开系统设置页")
            }
        }
    }

    private fun requestSingleCallPermission() {
        permissionManager.request(Manifest.permission.CALL_PHONE) { result ->
            refreshPermissionStatus()
            handlePermissionResult(
                title = "拨打电话权限申请",
                result = result,
            )
        }
    }

    private fun requestMultiplePermissions() {
        permissionManager.request(batchPermissions) { result ->
            refreshPermissionStatus()
            handlePermissionResult(
                title = "多权限批量申请",
                result = result,
            )
        }
    }

    private fun launchCameraWithPermissionCheck() {
        val captureIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        val hasCameraApp = captureIntent.resolveActivity(packageManager) != null
        if (!hasCameraApp) {
            updateResultAndToast("当前设备未检测到可用的系统相机应用")
            return
        }

        permissionManager.request(Manifest.permission.CAMERA) { result ->
            refreshPermissionStatus()
            if (result.isAllGranted) {
                launchCameraSafely()
            } else {
                handlePermissionResult(title = "拍照权限校验", result = result)
            }
        }
    }

    private fun launchCameraSafely() {
        runCatching {
            val captureDir = File(cacheDir, "captures").apply { mkdirs() }
            val photoFile = File(captureDir, "capture_${System.currentTimeMillis()}.jpg")
            lastCaptureFile = photoFile
            val photoUri = FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                photoFile,
            )
            takePictureLauncher.launch(photoUri)
        }.onFailure { error ->
            updateResultAndToast("拉起系统相机失败：${error.message ?: error.javaClass.simpleName}")
        }
    }

    private fun placeCallWithPermissionCheck() {
        val hasTelephony = packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        if (!hasTelephony) {
            updateResultAndToast("当前设备不支持蜂窝通话功能，已改为打开拨号盘")
            openDialerFallback(DEMO_PHONE_NUMBER)
            return
        }

        permissionManager.request(Manifest.permission.CALL_PHONE) { result ->
            refreshPermissionStatus()
            if (result.isAllGranted) {
                placeDirectCallSafely(DEMO_PHONE_NUMBER)
            } else {
                handlePermissionResult(title = "拨打电话权限校验", result = result)
            }
        }
    }

    private fun placeDirectCallSafely(phoneNumber: String) {
        val callIntent = Intent(Intent.ACTION_CALL).apply {
            data = "tel:$phoneNumber".toUri()
        }
        try {
            startActivity(callIntent)
            updateResultAndToast("已发起直拨：$phoneNumber")
        } catch (_: SecurityException) {
            updateResultAndToast("系统拦截了直拨请求，请检查电话权限设置")
        } catch (_: ActivityNotFoundException) {
            updateResultAndToast("未找到可处理拨号的系统应用")
        }
    }

    private fun openDialerFallback(phoneNumber: String) {
        val dialIntent = Intent(Intent.ACTION_DIAL).apply {
            data = "tel:$phoneNumber".toUri()
        }
        runCatching { startActivity(dialIntent) }
            .onFailure { updateResultAndToast("当前设备未安装拨号应用") }
    }

    private fun handlePermissionResult(
        title: String,
        result: PermissionResult,
    ) {
        if (result.isCancelled) {
            updateResultAndToast("$title：授权流程被中断或取消")
            return
        }

        val summary = when {
            result.isAllGranted -> "$title：全部权限已完整授予"
            result.hasUsableAccess -> {
                val partialNames = result.partiallyGranted.joinToString("、", transform = ::permissionLabel)
                "$title：已获得可用访问权（部分授予：$partialNames）"
            }
            else -> {
                val details = result.states.entries.joinToString("；") { (perm, state) ->
                    "${permissionLabel(perm)}=${stateLabel(state)}"
                }
                "$title：$details"
            }
        }
        updateResultAndToast(summary)

        if (result.requiresSettingsRedirect) {
            val blocked = (result.permanentlyDenied + result.deniedByAppOp)
                .distinct()
                .joinToString("、", transform = ::permissionLabel)
            showGoToSettingsDialog(blocked)
        }
    }

    private fun showGoToSettingsDialog(blockedPermissions: String) {
        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_settings_title)
            .setMessage("以下权限已被永久拒绝或被系统安全策略拦截：$blockedPermissions。请前往系统设置手动开启以继续使用相关功能。")
            .setPositiveButton(R.string.dialog_settings_positive) { _, _ ->
                PermissionManager.openAppSettings(this)
            }
            .setNegativeButton(R.string.dialog_settings_negative, null)
            .show()
    }

    private fun refreshPermissionStatus() {
        val monitoredPermissions = listOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.CAMERA,
            PermissionCompatResolver.mediaImagePermissions().first(),
        )
        val statusText = monitoredPermissions.joinToString("\n") { permission ->
            val state = PermissionChecker.checkSelfPermission(this, permission)
            "• ${permissionLabel(permission)}（${permission.substringAfterLast('.')}）：${stateLabel(state)}"
        }
        tvPermissionStatus.text = statusText
    }

    private fun updateResultAndToast(message: String) {
        tvLastResult.text = message
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun permissionLabel(permission: String): String = when (permission) {
        Manifest.permission.CALL_PHONE -> "拨打电话"
        Manifest.permission.CAMERA -> "相机"
        Manifest.permission.WRITE_EXTERNAL_STORAGE,
        Manifest.permission.READ_EXTERNAL_STORAGE,
        PermissionCompatResolver.PERMISSION_READ_MEDIA_IMAGES,
        PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED,
        -> "媒体图片存储"
        else -> permission.substringAfterLast('.')
    }

    private fun stateLabel(state: PermissionState): String = when (state) {
        PermissionState.GRANTED -> "已完整授予"
        PermissionState.PARTIALLY_GRANTED -> "部分授予（仅所选媒体）"
        PermissionState.DENIED -> "未授予（可再次申请）"
        PermissionState.PERMANENTLY_DENIED -> "永久拒绝（需去设置开启）"
        PermissionState.DENIED_APP_OP -> "被 AppOps 拦截"
    }

    companion object {
        private const val DEMO_PHONE_NUMBER = "10086"
    }
}
