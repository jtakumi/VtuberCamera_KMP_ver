package com.example.vtubercamera_kmp_ver.camera

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import org.jetbrains.compose.resources.StringResource

// 共有 UI から呼び出せるように、プラットフォーム側のファイルピッカー起動処理を公開する。
@Stable
data class FilePickerLauncher(
    val launch: () -> Unit,
)

sealed interface FilePickerResult {
    data class Success(val avatarSelection: AvatarSelectionData) : FilePickerResult
    data class Error(val messageRes: StringResource) : FilePickerResult
    data object Cancelled : FilePickerResult
}

// プラットフォーム側のファイル選択で発生した検証エラーや IO エラーを、共有状態へローカライズ済みで返す。
class FilePickerException(
    val messageRes: StringResource,
) : IllegalArgumentException()

@Composable
expect fun rememberFilePickerLauncher(onFilePicked: (FilePickerResult) -> Unit): FilePickerLauncher
