package com.example.vtubercamera_kmp_ver.camera

import androidx.camera.core.CameraControl
import androidx.camera.core.ImageCapture
import com.example.vtubercamera_kmp_ver.camera.background.CameraBackgroundMode
import com.example.vtubercamera_kmp_ver.camera.settings.BackgroundImageSettings
import com.example.vtubercamera_kmp_ver.camera.settings.StoredMedia
import java.io.File

/**
 * Android のプレビュー View が、CameraX の部品や録画器の準備をデータ層へ知らせる口。
 *
 * 共通の [CameraPlatformBridge] に Android 固有の通知を足したもので、[AndroidCameraRepository] が実装する。
 */
internal interface AndroidCameraPlatformBridge : CameraPlatformBridge {
    // ズーム操作に使う CameraX の CameraControl を渡す。
    fun onPlatformCameraControlReady(cameraControl: CameraControl)

    // 写真撮影に使う ImageCapture を渡す。プレビューを外したときは null に戻す。
    fun onPlatformImageCaptureReady(imageCapture: ImageCapture?)

    // 撮影画像へ合成する単色の背景を知らせる。
    fun onPlatformBackgroundModeChanged(backgroundMode: CameraBackgroundMode)

    // 撮影画像へ合成する背景画像を知らせる。
    fun onPlatformBackgroundImageChanged(backgroundImage: BackgroundImageSettings)

    // 画面録画の開始口を渡す。画面が破棄されるときは null に戻す。
    fun onPlatformVideoRecorderReady(videoRecorder: AndroidVideoRecorder?)

    // 取り込み済みのメディアの実体を返す。解決できないときは null を返す。
    fun resolveStoredMediaFile(media: StoredMedia): File?
}

// 共有の口を Android 固有の口として扱う。組み立てを間違えたときに黙って何もしないよう、ここで止める。
internal fun CameraPlatformBridge.requireAndroidBridge(): AndroidCameraPlatformBridge =
    checkNotNull(this as? AndroidCameraPlatformBridge) {
        "Android のカメラプレビューには AndroidCameraPlatformBridge の実装が必要です: ${this::class}"
    }
