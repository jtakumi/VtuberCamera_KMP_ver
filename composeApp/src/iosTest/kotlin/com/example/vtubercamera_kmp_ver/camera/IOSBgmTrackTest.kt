@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.vtubercamera_kmp_ver.camera

import com.example.vtubercamera_kmp_ver.camera.settings.StoredMedia
import com.example.vtubercamera_kmp_ver.camera.video.RecordingBgm
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.AVMediaTypeAudio
import platform.AVFoundation.AVMutableComposition
import platform.AVFoundation.timeRange
import platform.AVFoundation.tracksWithMediaType
import platform.CoreMedia.CMTimeGetSeconds
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSUUID
import platform.Foundation.create
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class IOSBgmTrackTest {
    @Test
    fun addBgmTrack_loopsTheAudioFileToTheVideoLength() {
        val media = StoredMedia(fileName = "bgm-test-${NSUUID().UUIDString}.wav", displayName = "test.wav")
        val path = assertNotNull(resolveStoredMediaPath(media))
        NSFileManager.defaultManager.createDirectoryAtPath(
            path.substringBeforeLast('/'),
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        NSFileManager.defaultManager.createFileAtPath(path, contents = silentWav(seconds = 1).toNSData(), attributes = null)
        try {
            val composition = AVMutableComposition()

            val parameters = addBgmTrack(composition, RecordingBgm(media, 0.5f, 250L), videoSeconds = 3.5)

            assertNotNull(parameters)
            val track = composition.tracksWithMediaType(AVMediaTypeAudio).single() as AVAssetTrack
            val duration = track.timeRange.useContents { CMTimeGetSeconds(duration.readValue()) }
            assertEquals(3.5, duration, absoluteTolerance = 0.01)
        } finally {
            deleteFile(path)
        }
    }

    @Test
    fun addBgmTrack_withAMissingFile_addsNothing() {
        val composition = AVMutableComposition()
        val media = StoredMedia(fileName = "missing-${NSUUID().UUIDString}.wav", displayName = "missing.wav")

        assertNull(addBgmTrack(composition, RecordingBgm(media, 0.5f, 0L), videoSeconds = 1.0))
        assertEquals(0, composition.tracksWithMediaType(AVMediaTypeAudio).size)
    }

    // 8kHz・16bit・モノラルの無音 WAV。
    private fun silentWav(seconds: Int): ByteArray {
        val dataSize = 8_000 * 2 * seconds
        fun int(value: Int) = ByteArray(4) { (value shr (8 * it)).toByte() }
        fun short(value: Int) = ByteArray(2) { (value shr (8 * it)).toByte() }
        return "RIFF".encodeToByteArray() + int(36 + dataSize) + "WAVEfmt ".encodeToByteArray() +
            int(16) + short(1) + short(1) + int(8_000) + int(16_000) + short(2) + short(16) +
            "data".encodeToByteArray() + int(dataSize) + ByteArray(dataSize)
    }

    private fun ByteArray.toNSData(): NSData = usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
    }
}
