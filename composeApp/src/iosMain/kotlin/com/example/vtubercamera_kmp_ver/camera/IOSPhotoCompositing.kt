@file:OptIn(
    kotlinx.cinterop.BetaInteropApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

package com.example.vtubercamera_kmp_ver.camera

import androidx.compose.ui.graphics.Color
import com.example.vtubercamera_kmp_ver.camera.settings.BackgroundImageCrop
import com.example.vtubercamera_kmp_ver.camera.settings.visibleRegion
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIColor
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImage
import platform.UIKit.UIView

/** Draw the same solid color, cropped background image, and avatar as the iOS preview. */
internal fun UIImage.compositedWithBackgroundAndOverlay(
    backgroundColor: Color,
    backgroundImage: UIImage?,
    backgroundImageCrop: BackgroundImageCrop,
    overlayView: UIView?,
    overlayImage: UIImage? = null,
): UIImage? {
    val imageRect = size.useContents { CGRectMake(0.0, 0.0, width, height) }
    val imageAspectRatio = backgroundImage?.size?.useContents {
        if (height > 0.0) (width / height).toFloat() else 0f
    } ?: 0f
    val outputAspectRatio = size.useContents {
        if (height > 0.0) (width / height).toFloat() else 0f
    }

    UIGraphicsBeginImageContextWithOptions(size, true, scale)
    try {
        UIColor.colorWithRed(
            red = backgroundColor.red.toDouble(),
            green = backgroundColor.green.toDouble(),
            blue = backgroundColor.blue.toDouble(),
            alpha = 1.0,
        ).setFill()
        platform.UIKit.UIRectFill(imageRect)
        if (backgroundImage != null) {
            val region = backgroundImageCrop.visibleRegion(imageAspectRatio, outputAspectRatio)
            val source = backgroundImage.size.useContents {
                CGRectMake(
                    region.left * width,
                    region.top * height,
                    region.width * width,
                    region.height * height,
                )
            }
            val cropped = backgroundImage.CGImage?.let {
                platform.CoreGraphics.CGImageCreateWithImageInRect(it, source)
            }
            if (cropped != null) {
                UIImage.imageWithCGImage(cropped).drawInRect(imageRect)
                platform.CoreGraphics.CGImageRelease(cropped)
            }
        }
        if (overlayImage != null) {
            overlayImage.drawInRect(imageRect)
        } else if (overlayView != null && overlayView.bounds.useContents { size.width > 0.0 && size.height > 0.0 }) {
            overlayView.drawViewHierarchyInRect(imageRect, afterScreenUpdates = false)
        }
        return UIGraphicsGetImageFromCurrentImageContext()
    } finally {
        UIGraphicsEndImageContext()
    }
}
