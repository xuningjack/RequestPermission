package com.jack.compat

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build

/**
 * 跨 Android 版本（API 23 ~ 36+）运行时权限策略解析器。
 *
 * 解决 Android 10 分区存储、Android 13 细粒度媒体权限以及 Android 14+ 部分媒体授权带来的碎片化差异，
 * 让业务层无需在各处散落 `Build.VERSION.SDK_INT` 判断。
 */
object PermissionCompatResolver {

    const val PERMISSION_READ_MEDIA_IMAGES = "android.permission.READ_MEDIA_IMAGES"
    const val PERMISSION_READ_MEDIA_VIDEO = "android.permission.READ_MEDIA_VIDEO"
    const val PERMISSION_READ_MEDIA_AUDIO = "android.permission.READ_MEDIA_AUDIO"
    const val PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED =
        "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
    const val PERMISSION_POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"

    /**
     * 获取当前设备版本下读取/访问图片媒体所需的运行时权限集合。
     */
    @SuppressLint("InlinedApi")
    fun mediaImagePermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> = when {
        sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> listOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        sdkInt == Build.VERSION_CODES.TIRAMISU -> listOf(
            Manifest.permission.READ_MEDIA_IMAGES,
        )
        sdkInt >= Build.VERSION_CODES.Q -> listOf(
            Manifest.permission.READ_EXTERNAL_STORAGE,
        )
        else -> listOf(
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        )
    }

    /**
     * 将业务请求的权限集合按目标设备的 [sdkInt] 解析为合法、去重、顺序稳定的运行时权限列表。
     */
    @SuppressLint("InlinedApi")
    fun resolveForRequest(
        permissions: Collection<String>,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): List<String> {
        val resolved = LinkedHashSet<String>()

        for (permission in permissions) {
            when (permission) {
                Manifest.permission.WRITE_EXTERNAL_STORAGE -> {
                    when {
                        sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                            resolved.add(Manifest.permission.READ_MEDIA_IMAGES)
                            resolved.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                        }
                        sdkInt == Build.VERSION_CODES.TIRAMISU -> {
                            resolved.add(Manifest.permission.READ_MEDIA_IMAGES)
                        }
                        sdkInt >= Build.VERSION_CODES.Q -> {
                            // Android 10-12L 分区存储下写入公共媒体通过 MediaStore 无需 WRITE 权限
                            resolved.add(Manifest.permission.READ_EXTERNAL_STORAGE)
                        }
                        else -> {
                            resolved.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        }
                    }
                }

                Manifest.permission.READ_EXTERNAL_STORAGE -> {
                    when {
                        sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                            resolved.add(Manifest.permission.READ_MEDIA_IMAGES)
                            resolved.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                        }
                        sdkInt == Build.VERSION_CODES.TIRAMISU -> {
                            resolved.add(Manifest.permission.READ_MEDIA_IMAGES)
                        }
                        else -> {
                            resolved.add(Manifest.permission.READ_EXTERNAL_STORAGE)
                        }
                    }
                }

                PERMISSION_READ_MEDIA_IMAGES -> {
                    when {
                        sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                            resolved.add(Manifest.permission.READ_MEDIA_IMAGES)
                            resolved.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                        }
                        sdkInt == Build.VERSION_CODES.TIRAMISU -> {
                            resolved.add(Manifest.permission.READ_MEDIA_IMAGES)
                        }
                        sdkInt >= Build.VERSION_CODES.Q -> {
                            resolved.add(Manifest.permission.READ_EXTERNAL_STORAGE)
                        }
                        else -> {
                            resolved.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        }
                    }
                }

                PERMISSION_READ_MEDIA_VIDEO -> {
                    when {
                        sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                            resolved.add(Manifest.permission.READ_MEDIA_VIDEO)
                            resolved.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                        }
                        sdkInt == Build.VERSION_CODES.TIRAMISU -> {
                            resolved.add(Manifest.permission.READ_MEDIA_VIDEO)
                        }
                        sdkInt >= Build.VERSION_CODES.Q -> {
                            resolved.add(Manifest.permission.READ_EXTERNAL_STORAGE)
                        }
                        else -> {
                            resolved.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        }
                    }
                }

                PERMISSION_READ_MEDIA_AUDIO -> {
                    when {
                        sdkInt >= Build.VERSION_CODES.TIRAMISU -> {
                            resolved.add(Manifest.permission.READ_MEDIA_AUDIO)
                        }
                        sdkInt >= Build.VERSION_CODES.Q -> {
                            resolved.add(Manifest.permission.READ_EXTERNAL_STORAGE)
                        }
                        else -> {
                            resolved.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        }
                    }
                }

                PERMISSION_READ_MEDIA_VISUAL_USER_SELECTED -> {
                    if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        resolved.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                    }
                }

                PERMISSION_POST_NOTIFICATIONS -> {
                    if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
                        resolved.add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                else -> resolved.add(permission)
            }
        }

        return resolved.toList()
    }

    /** 是否属于支持 Android 14+ 部分媒体访问降级的视觉媒体权限。 */
    fun isFullVisualMediaPermission(permission: String): Boolean =
        permission == PERMISSION_READ_MEDIA_IMAGES || permission == PERMISSION_READ_MEDIA_VIDEO

    /** 返回当前 Android 版本的媒体/存储权限兼容策略说明。 */
    fun describeStorageStrategy(sdkInt: Int = Build.VERSION.SDK_INT): String = when {
        sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
            "Android 14+ (API $sdkInt)：细粒度媒体权限 + 部分照片选择授权 (READ_MEDIA_IMAGES + READ_MEDIA_VISUAL_USER_SELECTED)"
        sdkInt == Build.VERSION_CODES.TIRAMISU ->
            "Android 13 (API 33)：细粒度媒体权限 (READ_MEDIA_IMAGES)"
        sdkInt >= Build.VERSION_CODES.Q ->
            "Android 10-12L (API $sdkInt)：分区存储模式 (READ_EXTERNAL_STORAGE + MediaStore)"
        else ->
            "Android 6-9 (API $sdkInt)：传统外部存储权限 (WRITE_EXTERNAL_STORAGE)"
    }
}
