package com.example.vtubercamera_kmp_ver.camera.settings

import kotlin.test.Test
import kotlin.test.assertEquals

class MediaFileExtensionTest {
    @Test
    fun asciiExtensionIsLowercased() {
        assertEquals("mp3", safeMediaExtension("Song.MP3", fallback = "audio"))
    }

    @Test
    fun japaneseFileNameWithAsciiExtensionKeepsExtension() {
        assertEquals("mp3", safeMediaExtension("君の名は.mp3", fallback = "audio"))
    }

    @Test
    fun nonAsciiExtensionFallsBack() {
        assertEquals("audio", safeMediaExtension("01.君の名は", fallback = "audio"))
    }

    @Test
    fun nonAsciiCharactersInsideExtensionAreDropped() {
        assertEquals("mp3", safeMediaExtension("曲.mp3あ", fallback = "audio"))
    }

    @Test
    fun fullWidthAlphanumericIsNotAccepted() {
        assertEquals("audio", safeMediaExtension("曲.ＭＰ３", fallback = "audio"))
    }

    @Test
    fun missingExtensionFallsBack() {
        assertEquals("audio", safeMediaExtension("録音", fallback = "audio"))
    }

    @Test
    fun longExtensionIsTruncated() {
        assertEquals("abcde", safeMediaExtension("a.abcdefgh", fallback = "audio"))
    }
}
