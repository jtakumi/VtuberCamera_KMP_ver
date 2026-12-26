package com.example.vtubercamera_kmp_ver.camera

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.vtubercamera_kmp_ver.avatar.state.AvatarRenderState
import com.example.vtubercamera_kmp_ver.camera.avatar.AvatarOffset
import com.example.vtubercamera_kmp_ver.camera.background.CameraBackgroundMode
import com.example.vtubercamera_kmp_ver.camera.capturemode.CameraCaptureMode
import com.example.vtubercamera_kmp_ver.camera.settings.BackgroundImageSettings
import org.jetbrains.compose.resources.StringResource

// [captureMode] が動画のときは、プラットフォーム側が録画に必要なマイク権限を先に要求する。
// [backgroundImage] は、native view が Compose の描画より前面に出るプラットフォームで、その内側へ背景画像を描くために渡す。
@Composable
expect fun CameraPreviewHost(
    modifier: Modifier = Modifier,
    platformBridge: CameraPlatformBridge,
    lensFacing: CameraLensFacing,
    backgroundMode: CameraBackgroundMode,
    backgroundImage: BackgroundImageSettings,
    captureMode: CameraCaptureMode,
    onLensFacingChanged: (CameraLensFacing) -> Unit,
    onFaceTrackingFrameChanged: (NormalizedFaceFrame?) -> Unit,
)

@Composable
expect fun AvatarPreviewOverlay(
    avatarPreview: AvatarPreviewData,
    modifier: Modifier = Modifier,
)

@Composable
expect fun AvatarBodyOverlay(
    avatarSelection: AvatarSelectionData,
    avatarRenderState: AvatarRenderState,
    avatarScale: Float,
    avatarOffset: AvatarOffset,
    backgroundMode: CameraBackgroundMode,
    isBackgroundImageActive: Boolean,
    onAvatarRenderLoadFailed: (AvatarAssetHandle, StringResource) -> Unit,
    platformBridge: CameraPlatformBridge,
    modifier: Modifier = Modifier,
)
