package com.example.vtubercamera_kmp_ver.camera.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.vtubercamera_kmp_ver.camera.CameraMessage
import com.example.vtubercamera_kmp_ver.camera.CameraMessageType
import com.example.vtubercamera_kmp_ver.theme.LiquidGlassAppearance
import com.example.vtubercamera_kmp_ver.theme.LiquidGlassCornerStyle
import com.example.vtubercamera_kmp_ver.theme.LiquidGlassSurface
import com.example.vtubercamera_kmp_ver.theme.spacing
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

// メッセージバナーを出しておく時間。
private const val CAMERA_MESSAGE_DURATION_MILLIS = 3_000L

/**
 * [cameraMessage] が変わったら、それを一定時間だけ返す。時間が過ぎるか null になると null を返す。
 */
@Composable
internal fun rememberVisibleCameraMessage(cameraMessage: CameraMessage?): CameraMessage? {
    var visibleCameraMessage by remember { mutableStateOf<CameraMessage?>(null) }

    LaunchedEffect(cameraMessage) {
        visibleCameraMessage = cameraMessage
        if (cameraMessage != null) {
            delay(CAMERA_MESSAGE_DURATION_MILLIS)
            visibleCameraMessage = null
        }
    }
    return visibleCameraMessage
}

// 撮影の結果やセッションの案内を、操作バーの上に短く出す。エラーはエラー色で表示する。
@Composable
internal fun CameraMessageBanner(
    message: CameraMessage,
    glass: LiquidGlassAppearance,
    modifier: Modifier = Modifier,
) {
    LiquidGlassSurface(
        appearance = glass,
        cornerStyle = LiquidGlassCornerStyle.Rounded(MaterialTheme.spacing.md),
        modifier = modifier,
    ) {
        Text(
            text = stringResource(
                message.messageRes,
                *message.formatArgs.toTypedArray(),
            ),
            modifier = Modifier.padding(
                horizontal = MaterialTheme.spacing.md,
                vertical = MaterialTheme.spacing.sm,
            ),
            color = if (message.type == CameraMessageType.Error) {
                MaterialTheme.colorScheme.error
            } else {
                glass.style.contentColor
            },
        )
    }
}
