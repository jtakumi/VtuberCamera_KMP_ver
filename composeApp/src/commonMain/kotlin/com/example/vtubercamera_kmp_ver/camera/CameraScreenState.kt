package com.example.vtubercamera_kmp_ver.camera

import androidx.compose.runtime.Immutable
import com.example.vtubercamera_kmp_ver.camera.avatar.AvatarOffset
import com.example.vtubercamera_kmp_ver.camera.background.CameraBackgroundMode
import com.example.vtubercamera_kmp_ver.camera.capturemode.CameraCaptureMode
import com.example.vtubercamera_kmp_ver.camera.gesture.PinchGestureTarget
import com.example.vtubercamera_kmp_ver.camera.permission.CameraPermissionUiState
import com.example.vtubercamera_kmp_ver.camera.session.CameraSessionUiState
import com.example.vtubercamera_kmp_ver.camera.settings.CameraSettingsUiState
import org.jetbrains.compose.resources.StringResource

/**
 * [CameraScreen] が描く状態をまとめる。
 *
 * 以前は状態を 14 個の引数で渡していたが、撮影とアバターの値をそれぞれ 1 つにまとめ、
 * 画面へは 1 つの値として渡す。毎フレーム変わるアバターの描画状態は、画面全体を再コンポーズしないよう
 * ここには含めず、[CameraScreen] へ別の StateFlow として渡す。
 */
@Immutable
data class CameraScreenState(
    val session: CameraSessionUiState,
    val permission: CameraPermissionUiState,
    val zoom: CameraZoomUiState,
    val capture: CameraCaptureScreenState,
    val avatar: CameraAvatarScreenState,
    val backgroundMode: CameraBackgroundMode,
    val settings: CameraSettingsUiState,
    /** UI 非表示モード中か。true のあいだは操作 UI を描かない。 */
    val isUiHidden: Boolean,
)

/** 写真撮影と動画録画の状態。 */
@Immutable
data class CameraCaptureScreenState(
    val photoCapture: PhotoCaptureState,
    val mode: CameraCaptureMode,
    val videoRecording: VideoRecordingState,
)

/** アバターの選択・表示倍率・位置と、ピンチ操作の対象。 */
@Immutable
data class CameraAvatarScreenState(
    /** 選択中のアバター。未選択のときは null。 */
    val selection: AvatarSelectionData?,
    /** アバター選択に失敗したときに出すメッセージ。失敗していなければ null。 */
    val filePickerErrorMessageRes: StringResource?,
    /** ピンチ操作で決まったアバター表示倍率。1.0 が既定サイズを表す。 */
    val scale: Float,
    /** ドラッグ操作で決まったアバターの表示位置。 */
    val offset: AvatarOffset,
    /** ピンチ操作の対象。アバター未選択のときはカメラズームになる。 */
    val pinchTarget: PinchGestureTarget,
)

// ViewModel の状態から、画面が描く値だけを取り出す。
internal fun CameraUiState.toCameraScreenState(): CameraScreenState = CameraScreenState(
    session = session,
    permission = permission,
    zoom = zoom,
    capture = CameraCaptureScreenState(
        photoCapture = photoCapture,
        mode = captureMode.mode,
        videoRecording = videoRecording,
    ),
    avatar = CameraAvatarScreenState(
        selection = avatarSelection.avatarSelection,
        filePickerErrorMessageRes = avatarSelection.filePickerErrorMessageRes,
        scale = avatarScale.currentAvatarScale,
        offset = avatarPosition.offset,
        pinchTarget = effectivePinchTarget,
    ),
    backgroundMode = background.mode,
    settings = settings,
    isUiHidden = uiVisibility.isHidden,
)
