package com.example.vtubercamera_kmp_ver.camera

import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidPhotoComposingTest {
    @Test
    fun photoCropBounds_withoutPreviewAspectRatio_usesWholeCameraImage() {
        // アバターが無いときはプレビューの縦横比が分からないため、撮影画像の全体に背景を敷く。
        val bounds = photoCropBounds(cameraWidth = 3000, cameraHeight = 4000, previewAspectRatio = null)

        assertEquals(PhotoCropBounds(left = 0, top = 0, right = 3000, bottom = 4000), bounds)
    }

    @Test
    fun photoCropBounds_withNonPositivePreviewAspectRatio_usesWholeCameraImage() {
        val bounds = photoCropBounds(cameraWidth = 3000, cameraHeight = 4000, previewAspectRatio = 0f)

        assertEquals(PhotoCropBounds(left = 0, top = 0, right = 3000, bottom = 4000), bounds)
    }

    @Test
    fun photoCropBounds_withTallerPreview_cropsLeftAndRightEvenly() {
        // 3:4 の撮影画像を 9:16 のプレビューに合わせると、幅 2250 を中央から切り取る。
        val bounds = photoCropBounds(cameraWidth = 3000, cameraHeight = 4000, previewAspectRatio = 9f / 16f)

        assertEquals(PhotoCropBounds(left = 375, top = 0, right = 2625, bottom = 4000), bounds)
        assertEquals(2250, bounds.width)
        assertEquals(4000, bounds.height)
    }

    @Test
    fun photoCropBounds_withWiderPreview_cropsTopAndBottomEvenly() {
        // 3:4 の撮影画像を 1:1 のプレビューに合わせると、高さ 3000 を中央から切り取る。
        val bounds = photoCropBounds(cameraWidth = 3000, cameraHeight = 4000, previewAspectRatio = 1f)

        assertEquals(PhotoCropBounds(left = 0, top = 500, right = 3000, bottom = 3500), bounds)
    }

    @Test
    fun photoCropBounds_withSameAspectRatio_keepsWholeImage() {
        val bounds = photoCropBounds(cameraWidth = 3000, cameraHeight = 4000, previewAspectRatio = 3f / 4f)

        assertEquals(PhotoCropBounds(left = 0, top = 0, right = 3000, bottom = 4000), bounds)
    }
}
