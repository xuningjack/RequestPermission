package com.jack.compat

import android.Manifest
import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Test

class PermissionCheckerTest {

    private class FakePermissionProbe(
        private val packageGrants: Map<String, Int> = emptyMap(),
        private val opMapping: Map<String, String> = emptyMap(),
        private val opModes: Map<String, Int> = emptyMap(),
    ) : PermissionProbe {
        override fun checkPackagePermission(permission: String): Int =
            packageGrants[permission] ?: PackageManager.PERMISSION_DENIED

        override fun permissionToOp(permission: String): String? =
            opMapping[permission]

        override fun checkSelfOpMode(op: String, sdkInt: Int): Int =
            opModes[op] ?: AppOpsCompat.MODE_DEFAULT
    }

    @Test
    fun `checkSelfPermission returns PARTIALLY_GRANTED on API 36 when only user selected visual media is granted`() {
        val probe = FakePermissionProbe(
            packageGrants = mapOf(
                PermissionCompatResolver.PERMISSION_READ_MEDIA_IMAGES to PackageManager.PERMISSION_DENIED,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED to PackageManager.PERMISSION_GRANTED,
            ),
            opMapping = mapOf(
                PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED to "android:read_media_visual_user_selected",
            ),
            opModes = mapOf(
                "android:read_media_visual_user_selected" to AppOpsCompat.MODE_ALLOWED,
            ),
        )

        val state = PermissionChecker.checkSelfPermission(
            probe = probe,
            permission = Manifest.permission.WRITE_EXTERNAL_STORAGE,
            sdkInt = 36,
        )

        assertEquals(PermissionState.PARTIALLY_GRANTED, state)
    }

    @Test
    fun `checkSelfPermission returns DENIED_APP_OP when PackageManager grants but AppOps ignores`() {
        val probe = FakePermissionProbe(
            packageGrants = mapOf(Manifest.permission.CAMERA to PackageManager.PERMISSION_GRANTED),
            opMapping = mapOf(Manifest.permission.CAMERA to "android:camera"),
            opModes = mapOf("android:camera" to AppOpsCompat.MODE_IGNORED),
        )

        val state = PermissionChecker.checkSelfPermission(
            probe = probe,
            permission = Manifest.permission.CAMERA,
            sdkInt = 36,
        )

        assertEquals(PermissionState.DENIED_APP_OP, state)
    }

    @Test
    fun `checkSelfPermission treats MODE_DEFAULT as GRANTED when PackageManager grants`() {
        val probe = FakePermissionProbe(
            packageGrants = mapOf(Manifest.permission.CALL_PHONE to PackageManager.PERMISSION_GRANTED),
            opMapping = mapOf(Manifest.permission.CALL_PHONE to "android:call_phone"),
            opModes = mapOf("android:call_phone" to AppOpsCompat.MODE_DEFAULT),
        )

        val state = PermissionChecker.checkSelfPermission(
            probe = probe,
            permission = Manifest.permission.CALL_PHONE,
            sdkInt = 28,
        )

        assertEquals(PermissionState.GRANTED, state)
    }

    @Test
    fun `checkSelfPermission returns GRANTED for POST_NOTIFICATIONS below API 33`() {
        val probe = FakePermissionProbe()

        val state = PermissionChecker.checkSelfPermission(
            probe = probe,
            permission = PermissionCompatResolver.PERMISSION_POST_NOTIFICATIONS,
            sdkInt = 32,
        )

        assertEquals(PermissionState.GRANTED, state)
    }
}
