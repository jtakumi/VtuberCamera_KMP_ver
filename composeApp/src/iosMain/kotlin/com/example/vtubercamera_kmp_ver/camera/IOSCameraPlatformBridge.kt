package com.example.vtubercamera_kmp_ver.camera

/**
 * iOS のプレビュー View が、カメラ制御や撮影・録画の部品の準備をデータ層へ知らせる口。
 *
 * 共通の [CameraPlatformBridge] に iOS 固有の通知を足したもので、[IOSCameraRepository] が実装する。
 */
internal interface IOSCameraPlatformBridge : CameraPlatformBridge {
    // ズーム操作に使うカメラ制御を渡す。顔追跡中など使えないときは null を渡す。
    fun onPlatformCameraControlReady(cameraControl: CameraControl?)

    // 写真撮影に使う capturer を渡す。プレビューを外したときは null に戻す。
    fun onPlatformPhotoCapturerReady(photoCapturer: IOSPhotoCapturer?)

    // 画面録画の開始口を渡す。画面が破棄されるときは null に戻す。
    fun onPlatformVideoRecorderReady(videoRecorder: IOSVideoRecorder?)
}

// 共有の口を iOS 固有の口として扱う。組み立てを間違えたときに黙って何もしないよう、ここで止める。
internal fun CameraPlatformBridge.requireIosBridge(): IOSCameraPlatformBridge =
    checkNotNull(this as? IOSCameraPlatformBridge) {
        "iOS のカメラプレビューには IOSCameraPlatformBridge の実装が必要です: ${this::class}"
    }
