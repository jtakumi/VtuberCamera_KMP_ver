package com.example.vtubercamera_kmp_ver.camera.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.vtubercamera_kmp_ver.theme.LiquidGlassAppearance
import com.example.vtubercamera_kmp_ver.theme.LiquidGlassCornerStyle
import com.example.vtubercamera_kmp_ver.theme.LiquidGlassSurface
import com.example.vtubercamera_kmp_ver.theme.spacing
import org.jetbrains.compose.resources.stringResource
import vtubercamera_kmp_ver.composeapp.generated.resources.Res
import vtubercamera_kmp_ver.composeapp.generated.resources.camera_video_saving

// 録画を止めてから保存が終わるまで、画面の中央に保存中の表示を出す。
@Composable
internal fun RecordingSavingOverlay(
    glass: LiquidGlassAppearance,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        LiquidGlassSurface(
            appearance = glass,
            cornerStyle = LiquidGlassCornerStyle.Rounded(MaterialTheme.spacing.md),
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = MaterialTheme.spacing.xl,
                    vertical = MaterialTheme.spacing.lg,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
            ) {
                CircularProgressIndicator(color = glass.style.contentColor)
                Text(
                    text = stringResource(Res.string.camera_video_saving),
                    style = MaterialTheme.typography.bodyLarge,
                    color = glass.style.contentColor,
                )
            }
        }
    }
}
