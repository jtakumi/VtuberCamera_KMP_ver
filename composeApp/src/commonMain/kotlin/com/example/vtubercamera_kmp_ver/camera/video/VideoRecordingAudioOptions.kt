package com.example.vtubercamera_kmp_ver.camera.video

import com.example.vtubercamera_kmp_ver.camera.settings.StoredMedia
import com.example.vtubercamera_kmp_ver.camera.settings.DEFAULT_MICROPHONE_VOLUME

/**
 * 録画する音声の構成。録画の開始時点で確定し、録画の途中では変わらない。
 *
 * 録画中の BGM はスピーカーから鳴らさないため、録画へ入る BGM は [bgm] を録画側が混ぜたものだけになる。
 * [bgm] が null のとき、録画へ BGM を入れない。
 */
data class VideoRecordingAudioOptions(
    val bgm: RecordingBgm? = null,
    val isNoiseSuppressionEnabled: Boolean = false,
    /** 録画へ入れるマイク音量。Android では 100% を 1.0 とし、0〜200% を扱う。 */
    val microphoneGain: Float = DEFAULT_MICROPHONE_VOLUME,
)

/**
 * 録画へ混ぜる BGM。[volume] は 0〜1 の音量、[startPositionMs] は録画の頭に重ねる BGM 内の位置。
 * 録画開始と同時に入れるときは 0、開始前に流していたときはその位置になる。
 */
data class RecordingBgm(
    val track: StoredMedia,
    val volume: Float,
    val startPositionMs: Long,
)
