package com.example.vtubercamera_kmp_ver.camera

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IOSBgmLoopSegmentsTest {
    @Test
    fun shorterVideo_takesOneSegmentFromTheStartPosition() {
        assertEquals(listOf(BgmSegment(2.0, 5.0)), bgmLoopSegments(2.0, bgmSeconds = 10.0, videoSeconds = 5.0))
    }

    @Test
    fun longerVideo_repeatsTheBgmFromItsHead() {
        assertEquals(
            listOf(BgmSegment(8.0, 2.0), BgmSegment(0.0, 10.0), BgmSegment(0.0, 3.0)),
            bgmLoopSegments(8.0, bgmSeconds = 10.0, videoSeconds = 15.0),
        )
    }

    @Test
    fun startBeyondTheBgm_wrapsAround() {
        assertEquals(listOf(BgmSegment(3.0, 4.0)), bgmLoopSegments(23.0, bgmSeconds = 10.0, videoSeconds = 4.0))
    }

    @Test
    fun unusableDurations_haveNoSegments() {
        assertTrue(bgmLoopSegments(0.0, bgmSeconds = 0.0, videoSeconds = 5.0).isEmpty())
        assertTrue(bgmLoopSegments(0.0, bgmSeconds = Double.NaN, videoSeconds = 5.0).isEmpty())
        assertTrue(bgmLoopSegments(0.0, bgmSeconds = 10.0, videoSeconds = 0.0).isEmpty())
    }
}
