package com.example.vtubercamera_kmp_ver.camera

import com.example.vtubercamera_kmp_ver.avatar.state.AvatarRenderState
import com.example.vtubercamera_kmp_ver.camera.avatar.AvatarOffset
import com.example.vtubercamera_kmp_ver.camera.avatar.DEFAULT_AVATAR_SCALE
import com.example.vtubercamera_kmp_ver.camera.avatar.MAX_AVATAR_OFFSET
import com.example.vtubercamera_kmp_ver.camera.avatar.MAX_AVATAR_SCALE
import com.example.vtubercamera_kmp_ver.camera.background.CameraBackgroundMode
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IOSAvatarRenderSinksTest {
    private val sink = RecordingAvatarRenderSink()

    @AfterTest
    fun tearDown() {
        IOSAvatarRenderSinks.unregister(sink)
    }

    // 登録した sink は 1 回だけ配信を受け、解除後は受けない。
    @Test
    fun registeredSinkReceivesEachUpdateOnceUntilUnregistered() {
        IOSAvatarRenderSinks.register(sink)
        IOSAvatarRenderSinks.register(sink)
        assertTrue(IOSAvatarRenderSinks.isRegistered(sink))

        IOSAvatarRenderInterop.publishClearedAvatar()
        assertEquals(1, sink.clearCount)

        IOSAvatarRenderSinks.unregister(sink)
        IOSAvatarRenderInterop.publishClearedAvatar()
        assertFalse(IOSAvatarRenderSinks.isRegistered(sink))
        assertEquals(1, sink.clearCount)
    }

    // 倍率と位置は範囲内に収め、NaN は既定値に戻してから渡す。
    @Test
    fun renderFrame_sanitizesScaleAndOffset() {
        val clamped = IOSAvatarRenderInterop.renderFrame(
            AvatarRenderState(),
            avatarScale = 100f,
            avatarOffset = AvatarOffset(x = 100f, y = Float.NaN),
        )
        assertEquals(MAX_AVATAR_SCALE, clamped.avatarScale)
        assertEquals(MAX_AVATAR_OFFSET, clamped.avatarOffsetX)
        assertEquals(0f, clamped.avatarOffsetY)

        val nanScale = IOSAvatarRenderInterop.renderFrame(AvatarRenderState(), Float.NaN, AvatarOffset(0f, 0f))
        assertEquals(DEFAULT_AVATAR_SCALE, nanScale.avatarScale)
    }

    // 背景画像を出している間は、renderer を透明でクリアさせる。
    @Test
    fun backgroundModeName_usesTransparentModeWhileImageIsShown() {
        assertEquals("Camera", IOSAvatarRenderInterop.backgroundModeName(CameraBackgroundMode.Green, true))
        assertEquals("Green", IOSAvatarRenderInterop.backgroundModeName(CameraBackgroundMode.Green, false))
    }
}

private class RecordingAvatarRenderSink : AvatarRenderSink {
    var clearCount = 0

    override fun applySelectedAvatar(selection: IOSAvatarSelectionPayload) = Unit

    override fun clearAvatar() {
        clearCount += 1
    }

    override fun updateRenderFrame(frame: IOSAvatarRenderFrame) = Unit

    override fun updateBackgroundMode(modeName: String) = Unit
}
