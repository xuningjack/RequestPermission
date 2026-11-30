package com.jack.compat

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionResultEvaluatorTest {

    @Test
    fun `empty grantResults marks request as cancelled without throwing`() {
        val result = PermissionResultEvaluator.evaluate(
            requestedPermissions = listOf(Manifest.permission.CALL_PHONE),
            preGrantedStates = mapOf(Manifest.permission.CAMERA to PermissionState.GRANTED),
            grantResults = emptyMap(),
            sdkInt = 36,
            shouldShowRationale = { false },
            appOpsCheck = { PermissionState.GRANTED },
        )

        assertTrue(result.isCancelled)
        assertFalse(result.isAllGranted)
        assertEquals(PermissionState.GRANTED, result.states[Manifest.permission.CAMERA])
        assertEquals(PermissionState.DENIED, result.states[Manifest.permission.CALL_PHONE])
    }

    @Test
    fun `Android 14+ selected photos access evaluates READ_MEDIA_IMAGES as PARTIALLY_GRANTED`() {
        val result = PermissionResultEvaluator.evaluate(
            requestedPermissions = listOf(
                Manifest.permission.CAMERA,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_IMAGES,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED,
            ),
            preGrantedStates = emptyMap(),
            grantResults = mapOf(
                Manifest.permission.CAMERA to true,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_IMAGES to false,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED to true,
            ),
            sdkInt = 36,
            shouldShowRationale = { false },
            appOpsCheck = { PermissionState.GRANTED },
        )

        assertFalse(result.isCancelled)
        assertFalse(result.isAllGranted)
        assertTrue(result.hasUsableAccess)
        assertFalse(result.hasPermanentlyDenied)
        assertEquals(
            mapOf(
                Manifest.permission.CAMERA to PermissionState.GRANTED,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_IMAGES to PermissionState.PARTIALLY_GRANTED,
            ),
            result.states,
        )
    }

    @Test
    fun `distinguishes DENIED vs PERMANENTLY_DENIED vs DENIED_APP_OP accurately`() {
        val result = PermissionResultEvaluator.evaluate(
            requestedPermissions = listOf(
                Manifest.permission.CAMERA,
                Manifest.permission.CALL_PHONE,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_IMAGES,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED,
            ),
            preGrantedStates = emptyMap(),
            grantResults = mapOf(
                Manifest.permission.CAMERA to true,
                Manifest.permission.CALL_PHONE to false,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_IMAGES to false,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED to false,
            ),
            sdkInt = 35,
            shouldShowRationale = { it == Manifest.permission.CALL_PHONE },
            appOpsCheck = { permission ->
                if (permission == Manifest.permission.CAMERA) {
                    PermissionState.DENIED_APP_OP
                } else {
                    PermissionState.GRANTED
                }
            },
        )

        assertEquals(PermissionState.DENIED_APP_OP, result.states[Manifest.permission.CAMERA])
        assertEquals(PermissionState.DENIED, result.states[Manifest.permission.CALL_PHONE])
        assertEquals(
            PermissionState.PERMANENTLY_DENIED,
            result.states[PermissionCompatResolver.PERMISSION_READ_MEDIA_IMAGES],
        )
        assertFalse(
            result.states.containsKey(PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED),
        )
        assertTrue(result.hasPermanentlyDenied)
        assertTrue(result.requiresSettingsRedirect)
        assertEquals(listOf(Manifest.permission.CAMERA), result.deniedByAppOp)
    }

    @Test
    fun `merges preGranted permissions with newly granted permissions`() {
        val result = PermissionResultEvaluator.evaluate(
            requestedPermissions = listOf(Manifest.permission.CALL_PHONE),
            preGrantedStates = mapOf(Manifest.permission.CAMERA to PermissionState.GRANTED),
            grantResults = mapOf(Manifest.permission.CALL_PHONE to true),
            sdkInt = 36,
            shouldShowRationale = { false },
            appOpsCheck = { PermissionState.GRANTED },
        )

        assertTrue(result.isAllGranted)
        assertTrue(result.hasUsableAccess)
        assertEquals(
            listOf(Manifest.permission.CAMERA, Manifest.permission.CALL_PHONE),
            result.granted,
        )
    }
}
