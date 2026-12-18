package com.example.vtubercamera_kmp_ver.camera

import androidx.compose.runtime.Immutable
import com.example.vtubercamera_kmp_ver.avatar.vrm.VrmRuntimeAssetDescriptor

// ファイル選択と解析が成功したあとに表示するアバターのメタデータ。
@Immutable
data class AvatarPreviewData(
    val fileName: String,
    val avatarName: String,
    val authorName: String?,
    val vrmVersion: String?,
    val thumbnailBytes: ByteArray?,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || this::class != other::class) return false

        other as AvatarPreviewData

        if (fileName != other.fileName) return false
        if (avatarName != other.avatarName) return false
        if (authorName != other.authorName) return false
        if (vrmVersion != other.vrmVersion) return false
        // サムネイルは読み込み済みの immutable asset handle として扱う。内容比較は描画時に
        // 毎回バイト列全体を走査してしまうため、同じバッファを保持している場合だけ等価にする。
        if (thumbnailBytes !== other.thumbnailBytes) return false

        return true
    }

    override fun hashCode(): Int {
        val hashMultiplier = 31
        val defaultHashValue = 0
        var result = fileName.hashCode()
        result = hashMultiplier * result + avatarName.hashCode()
        result = hashMultiplier * result + (authorName?.hashCode() ?: defaultHashValue)
        result = hashMultiplier * result + (vrmVersion?.hashCode() ?: defaultHashValue)
        result = hashMultiplier * result + (thumbnailBytes?.hashCode() ?: defaultHashValue)
        return result
    }
}

// renderer で利用する選択済みアバターの asset handle と VRM ランタイム情報を保持する。
@Immutable
data class AvatarSelectionData(
    val preview: AvatarPreviewData,
    val assetHandle: AvatarAssetHandle,
    val runtimeDescriptor: VrmRuntimeAssetDescriptor,
)
