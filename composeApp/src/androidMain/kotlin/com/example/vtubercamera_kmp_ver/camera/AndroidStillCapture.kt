package com.example.vtubercamera_kmp_ver.camera

import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException

// 写真 1 枚を [PhotoCaptureOutput] へ書き出す撮影口。repository のテストでは fake へ差し替える。
internal fun interface AndroidStillCapture {
    // 撮影を要求する。[onResult] は保存できたら null、失敗したら原因を受け取る。
    // カメラを他のアプリやシステムに止められている間は、結果が届かないことがある。
    fun takePicture(output: PhotoCaptureOutput, onResult: (error: Throwable?) -> Unit)
}

// CameraX の [ImageCapture] で撮影する実装。結果は CameraX の撮影スレッドから届く。
internal class ImageCaptureStillCapture(
    private val imageCapture: ImageCapture,
) : AndroidStillCapture {
    override fun takePicture(output: PhotoCaptureOutput, onResult: (error: Throwable?) -> Unit) {
        imageCapture.takePicture(
            output.options,
            Runnable::run,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    onResult(null)
                }

                override fun onError(exception: ImageCaptureException) {
                    onResult(exception)
                }
            },
        )
    }
}
