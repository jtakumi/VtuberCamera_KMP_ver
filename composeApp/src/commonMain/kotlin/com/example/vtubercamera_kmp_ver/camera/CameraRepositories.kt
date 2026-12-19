package com.example.vtubercamera_kmp_ver.camera

import androidx.compose.runtime.Composable
import com.example.vtubercamera_kmp_ver.camera.settings.CameraSettingsPlatform

// 共有の画面ルートへ注入する、プラットフォーム側のカメラ関連リポジトリをまとめる。
data class CameraRepositories(
    val cameraRepository: CameraRepository,
    // プレビュー View だけが使う、プラットフォーム側からの通知の口。
    val platformBridge: CameraPlatformBridge,
    val permissionRepository: PermissionRepository,
    val settingsPlatform: CameraSettingsPlatform,
)

@Composable
expect fun rememberCameraRepositories(
    permissionController: CameraPermissionController,
): CameraRepositories
