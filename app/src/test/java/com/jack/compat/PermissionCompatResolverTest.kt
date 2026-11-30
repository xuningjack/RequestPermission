package com.jack.compat

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionCompatResolverTest {

    @Test
    fun `resolve storage permission on Android 6 to 9 (API 23-28) uses WRITE_EXTERNAL_STORAGE`() {
        for (sdk in listOf(23, 26, 28)) {
            val resolved = PermissionCompatResolver.resolveForRequest(
                permissions = listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                sdkInt = sdk,
            )
            assertEquals(listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), resolved)
            assertEquals(
                listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                PermissionCompatResolver.mediaImagePermissions(sdk),
            )
        }
    }

    @Test
    fun `resolve storage permission on Android 10 to 12L (API 29-32) maps to READ_EXTERNAL_STORAGE`() {
        for (sdk in listOf(29, 30, 31, 32)) {
            val resolved = PermissionCompatResolver.resolveForRequest(
                permissions = listOf(
                    Manifest.permission.CAMERA,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    Manifest.permission.CALL_PHONE,
                ),
                sdkInt = sdk,
            )
            assertEquals(
                listOf(
                    Manifest.permission.CAMERA,
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.CALL_PHONE,
                ),
                resolved,
            )
        }
    }

    @Test
    fun `resolve storage permission on Android 13 (API 33) maps to READ_MEDIA_IMAGES`() {
        val resolved = PermissionCompatResolver.resolveForRequest(
            permissions = listOf(
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED,
            ),
            sdkInt = 33,
        )
        assertEquals(
            listOf(PermissionCompatResolver.PERMISSION_READ_MEDIA_IMAGES),
            resolved,
        )
    }

    @Test
    fun `resolve storage permission on Android 14 to 17 (API 34-37) appends READ_MEDIA_VISUAL_USER_SELECTED`() {
        for (sdk in listOf(34, 35, 36, 37)) {
            val resolved = PermissionCompatResolver.resolveForRequest(
                permissions = listOf(
                    Manifest.permission.CAMERA,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    Manifest.permission.CALL_PHONE,
                ),
                sdkInt = sdk,
            )
            assertEquals(
                listOf(
                    Manifest.permission.CAMERA,
                    PermissionCompatResolver.PERMISSION_READ_MEDIA_IMAGES,
                    PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED,
                    Manifest.permission.CALL_PHONE,
                ),
                resolved,
            )
        }
    }

    @Test
    fun `notifications permission is filtered below API 33 and kept from API 33`() {
        assertTrue(
            PermissionCompatResolver.resolveForRequest(
                permissions = listOf(PermissionCompatResolver.PERMISSION_POST_NOTIFICATIONS),
                sdkInt = 32,
            ).isEmpty(),
        )
        assertEquals(
            listOf(PermissionCompatResolver.PERMISSION_POST_NOTIFICATIONS),
            PermissionCompatResolver.resolveForRequest(
                permissions = listOf(PermissionCompatResolver.PERMISSION_POST_NOTIFICATIONS),
                sdkInt = 33,
            ),
        )
    }

    @Test
    fun `duplicate permissions are deduplicated while preserving order`() {
        val resolved = PermissionCompatResolver.resolveForRequest(
            permissions = listOf(
                Manifest.permission.CAMERA,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_IMAGES,
                Manifest.permission.CAMERA,
            ),
            sdkInt = 36,
        )
        assertEquals(
            listOf(
                Manifest.permission.CAMERA,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_IMAGES,
                PermissionCompatResolver.PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED,
            ),
            resolved,
        )
    }
}
