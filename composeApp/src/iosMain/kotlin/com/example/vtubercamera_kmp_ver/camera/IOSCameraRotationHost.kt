package com.example.vtubercamera_kmp_ver.camera

import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.Foundation.NSLog

/**
 * 端末の向きや表示中の画面に合わせてカメラ映像の回転を追従させる処理を、iosApp から差し込むための契約。
 *
 * 追従には AVCaptureDevice.RotationCoordinator の KVO を使う。Swift で扱うほうが素直なため iosApp が実装する。
 */
interface CameraRotationProvider {

    /** [device] の映像を映す [previewLayer] の回転を追従し始める。main thread から呼ぶ。 */
    fun makeRotationController(
        device: AVCaptureDevice,
        previewLayer: AVCaptureVideoPreviewLayer,
    ): CameraRotationController
}

/** 1 台のカメラに対する回転の追従。 */
interface CameraRotationController {

    /** 撮影結果を水平に保つための回転角 (度)。 */
    fun captureRotationAngle(): Double

    /** 追従をやめる。カメラを切り替えるときに呼ぶ。 */
    fun invalidate()
}

/** iosApp が登録した [CameraRotationProvider] を保持する。 */
object IOSCameraRotationHost {
    private var provider: CameraRotationProvider? = null

    // iosApp の起動時に main thread から登録する。
    fun registerProvider(provider: CameraRotationProvider) {
        this.provider = provider
    }

    internal fun makeRotationController(
        device: AVCaptureDevice,
        previewLayer: AVCaptureVideoPreviewLayer,
    ): CameraRotationController? {
        val currentProvider = provider ?: run {
            NSLog("Camera rotation provider is not registered; the preview will not follow device rotation")
            return null
        }
        return currentProvider.makeRotationController(device, previewLayer)
    }
}
