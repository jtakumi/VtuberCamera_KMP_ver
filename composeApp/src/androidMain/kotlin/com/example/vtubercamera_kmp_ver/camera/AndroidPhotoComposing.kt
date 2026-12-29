package com.example.vtubercamera_kmp_ver.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.example.vtubercamera_kmp_ver.camera.settings.BackgroundImageCrop
import com.example.vtubercamera_kmp_ver.camera.settings.visibleRegion
import kotlin.math.roundToInt

/**
 * プレビューと同じ中央切り取りを撮影画像へ適用し、その上に透明背景のアバター画像を重ねる。
 *
 * [backgroundColor] か [backgroundImage] があるときはカメラ映像を使わず、単色、その上に背景画像の順で
 * 背景を描く。背景画像は画面と同じく、[backgroundImageCrop] の範囲だけを撮影画像の縦横比で切り出して敷く。
 *
 * [avatarBitmap] が null（アバターを表示していない）のときも、プレビューと同じく背景でカメラ映像を隠す。
 * このときはプレビューの縦横比が分からないため、iOS と同じく撮影画像の全体を写真の範囲にする。
 */
internal fun compositePhoto(
    cameraBitmap: Bitmap,
    avatarBitmap: Bitmap?,
    backgroundColor: Int? = null,
    backgroundImage: Bitmap? = null,
    backgroundImageCrop: BackgroundImageCrop = BackgroundImageCrop(),
): Bitmap {
    val bounds = photoCropBounds(
        cameraWidth = cameraBitmap.width,
        cameraHeight = cameraBitmap.height,
        previewAspectRatio = avatarBitmap?.let { it.width.toFloat() / it.height },
    )
    val crop = Rect(bounds.left, bounds.top, bounds.right, bounds.bottom)

    val result = Bitmap.createBitmap(bounds.width, bounds.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    if (backgroundColor == null && backgroundImage == null) {
        canvas.drawBitmap(cameraBitmap, crop, Rect(0, 0, result.width, result.height), paint)
    } else {
        // Compose 上の背景オーバーレイは ImageCapture の出力には含まれないため、
        // 撮影画像側でも同じ背景を先に塗ってからアバターを重ねる。
        backgroundColor?.let(canvas::drawColor)
        backgroundImage?.let { image ->
            canvas.drawBitmap(
                image,
                image.visibleSourceRect(backgroundImageCrop, result.width.toFloat() / result.height),
                Rect(0, 0, result.width, result.height),
                paint,
            )
        }
    }
    avatarBitmap?.let { avatar ->
        canvas.drawBitmap(
            avatar,
            null,
            Rect(0, 0, result.width, result.height),
            paint,
        )
    }
    return result
}

/** 撮影画像のうち写真に使う範囲。ピクセル座標で、[right] と [bottom] は範囲に含まない。 */
internal data class PhotoCropBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

// 撮影画像をプレビューの縦横比 [previewAspectRatio] で中央から切り取る範囲を返す。
// 縦横比が分からない（null か 0 以下）ときは撮影画像の全体を返す。
internal fun photoCropBounds(cameraWidth: Int, cameraHeight: Int, previewAspectRatio: Float?): PhotoCropBounds {
    if (previewAspectRatio == null || previewAspectRatio <= 0f || cameraWidth <= 0 || cameraHeight <= 0) {
        return PhotoCropBounds(0, 0, cameraWidth, cameraHeight)
    }
    val cameraAspectRatio = cameraWidth.toFloat() / cameraHeight
    return if (cameraAspectRatio > previewAspectRatio) {
        val cropWidth = (cameraHeight * previewAspectRatio).roundToInt().coerceIn(1, cameraWidth)
        val left = (cameraWidth - cropWidth) / 2
        PhotoCropBounds(left, 0, left + cropWidth, cameraHeight)
    } else {
        val cropHeight = (cameraWidth / previewAspectRatio).roundToInt().coerceIn(1, cameraHeight)
        val top = (cameraHeight - cropHeight) / 2
        PhotoCropBounds(0, top, cameraWidth, top + cropHeight)
    }
}

// 背景画像のうち [crop] が映す範囲を、画像のピクセル座標の矩形で返す。
private fun Bitmap.visibleSourceRect(crop: BackgroundImageCrop, viewportAspectRatio: Float): Rect {
    val region = crop.visibleRegion(
        imageAspectRatio = width.toFloat() / height,
        viewportAspectRatio = viewportAspectRatio,
    )
    return Rect(
        (region.left * width).roundToInt(),
        (region.top * height).roundToInt(),
        (region.right * width).roundToInt().coerceAtLeast(1),
        (region.bottom * height).roundToInt().coerceAtLeast(1),
    )
}
