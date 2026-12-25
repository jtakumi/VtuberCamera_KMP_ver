package com.example.vtubercamera_kmp_ver.camera

import com.example.vtubercamera_kmp_ver.avatar.mapping.VrmSpecVersion
import com.example.vtubercamera_kmp_ver.avatar.state.AvatarRenderState
import com.example.vtubercamera_kmp_ver.avatar.vrm.VrmExpressionDescriptor
import com.example.vtubercamera_kmp_ver.avatar.vrm.VrmHumanoidBoneBinding
import com.example.vtubercamera_kmp_ver.camera.avatar.AvatarOffset
import com.example.vtubercamera_kmp_ver.camera.avatar.DEFAULT_AVATAR_SCALE
import com.example.vtubercamera_kmp_ver.camera.avatar.MAX_AVATAR_OFFSET
import com.example.vtubercamera_kmp_ver.camera.avatar.MAX_AVATAR_SCALE
import com.example.vtubercamera_kmp_ver.camera.avatar.MIN_AVATAR_SCALE
import com.example.vtubercamera_kmp_ver.camera.background.CameraBackgroundMode
import platform.Foundation.NSLog
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.create

/**
 * shared Compose のアバター選択と描画状態を、iosApp が登録した [AvatarRenderSink] へ渡す。
 *
 * iosApp への逆向きの依存を作らないよう、iosApp 側が [IOSAvatarRenderSinks] に sink を登録する。
 * 渡す値は [AvatarRenderSink] の型つき引数で、NSNotification の辞書やキー名は使わない。
 */
internal object IOSAvatarRenderInterop {
    // Matches IOSAvatarBackgroundMode.camera on the Swift side, which clears to a transparent color.
    private const val transparentBackgroundModeName = "Camera"

    // Publishes the currently selected avatar asset once so the native renderer can load it.
    fun publishSelectedAvatar(avatarSelection: AvatarSelectionData): Boolean {
        val assetBytes = AvatarAssetStore.load(avatarSelection.assetHandle) ?: run {
            NSLog(
                "Failed to load avatar bytes for assetId=${avatarSelection.assetHandle.assetId} " +
                    "contentHash=${avatarSelection.assetHandle.contentHash}",
            )
            return false
        }
        val runtimeDescriptor = avatarSelection.runtimeDescriptor
        val nodeNames = runtimeDescriptor.nodeNames.map { nodeName -> nodeName.orEmpty() }
        val payload = IOSAvatarSelectionPayload(
            assetId = avatarSelection.assetHandle.assetId,
            contentHash = avatarSelection.assetHandle.contentHash,
            fileName = avatarSelection.preview.fileName,
            assetBytes = assetBytes.toNSData(),
            isVrm0 = runtimeDescriptor.specVersion == VrmSpecVersion.Vrm0,
            nodeNames = nodeNames,
            humanoidBones = runtimeDescriptor.humanoidBones.toInteropHumanoidBones(nodeNames),
            expressions = runtimeDescriptor.expressions.toInteropExpressions(),
        )
        IOSAvatarRenderSinks.forEach { sink -> sink.applySelectedAvatar(payload) }
        return true
    }

    // gltfio exposes the imported hierarchy by node name, so humanoid bones cross the bridge
    // already resolved to a name. Bones whose node has no usable name are dropped because the
    // native renderer could not bind them anyway.
    private fun List<VrmHumanoidBoneBinding>.toInteropHumanoidBones(
        nodeNames: List<String>,
    ): List<IOSAvatarHumanoidBone> = mapNotNull { bone ->
        val nodeName = nodeNames.getOrNull(bone.nodeIndex).orEmpty()
        if (bone.boneName.isEmpty() || nodeName.isEmpty()) {
            return@mapNotNull null
        }
        IOSAvatarHumanoidBone(boneName = bone.boneName, nodeName = nodeName)
    }

    // Morph binds stay keyed by node index here; the host app resolves them to Filament
    // entities once the asset is loaded.
    private fun List<VrmExpressionDescriptor>.toInteropExpressions(): List<IOSAvatarExpression> =
        map { expression ->
            IOSAvatarExpression(
                runtimeName = expression.runtimeName,
                morphTargetBinds = expression.morphTargetBinds.map { bind ->
                    IOSAvatarMorphTargetBind(
                        nodeIndex = bind.nodeIndex,
                        morphTargetIndex = bind.morphTargetIndex,
                        weight = bind.weight,
                    )
                },
            )
        }

    // Publishes render-state updates independently so tracking changes do not resend the full asset.
    // The pinch-driven avatar scale and the drag-driven avatar offset ride along here because the
    // native renderer applies them to the same frame as the tracking values.
    fun publishRenderState(avatarRenderState: AvatarRenderState, avatarScale: Float, avatarOffset: AvatarOffset) {
        val frame = renderFrame(avatarRenderState, avatarScale, avatarOffset)
        IOSAvatarRenderSinks.forEach { sink -> sink.updateRenderFrame(frame) }
    }

    // 描画状態を 1 フレーム分の値にまとめる。倍率と位置はここで範囲内に収める。
    internal fun renderFrame(
        avatarRenderState: AvatarRenderState,
        avatarScale: Float,
        avatarOffset: AvatarOffset,
    ): IOSAvatarRenderFrame = IOSAvatarRenderFrame(
        avatarScale = avatarScale.sanitizedAvatarScale(),
        avatarOffsetX = avatarOffset.x.sanitizedAvatarOffset(),
        avatarOffsetY = avatarOffset.y.sanitizedAvatarOffset(),
        headYawDegrees = avatarRenderState.rig.headYawDegrees,
        headPitchDegrees = avatarRenderState.rig.headPitchDegrees,
        headRollDegrees = avatarRenderState.rig.headRollDegrees,
        bodySwayDegrees = avatarRenderState.rig.bodySwayDegrees,
        bodyLeanDegrees = avatarRenderState.rig.bodyLeanDegrees,
        leftEyeBlink = avatarRenderState.expressions.leftEyeBlink,
        rightEyeBlink = avatarRenderState.expressions.rightEyeBlink,
        jawOpen = avatarRenderState.expressions.jawOpen,
        mouthSmile = avatarRenderState.expressions.mouthSmile,
        trackingConfidence = avatarRenderState.trackingConfidence,
        isTracking = avatarRenderState.isTracking,
    )

    // UIKit interop views draw over sibling Compose content on iOS, so the native renderer must
    // clear to the selected solid background instead of relying on the Compose layer behind it.
    // While a background image is shown, the renderer clears to transparent ("Camera") so the image
    // drawn behind it by the camera preview container stays visible.
    fun publishBackgroundMode(backgroundMode: CameraBackgroundMode, isBackgroundImageActive: Boolean) {
        val modeName = backgroundModeName(backgroundMode, isBackgroundImageActive)
        IOSAvatarRenderSinks.forEach { sink -> sink.updateBackgroundMode(modeName) }
    }

    // renderer へ渡す背景の名前。背景画像を出している間は透明でクリアさせる。
    internal fun backgroundModeName(
        backgroundMode: CameraBackgroundMode,
        isBackgroundImageActive: Boolean,
    ): String = if (isBackgroundImageActive) transparentBackgroundModeName else backgroundMode.name

    // Clears the native renderer when the current avatar selection leaves composition.
    fun publishClearedAvatar() {
        IOSAvatarRenderSinks.forEach { sink -> sink.clearAvatar() }
    }

    // Keeps NaN or out-of-range scales from reaching the native renderer, which would otherwise
    // receive an unusable transform for the avatar.
    private fun Float.sanitizedAvatarScale(): Float = when {
        isNaN() -> DEFAULT_AVATAR_SCALE
        else -> coerceIn(MIN_AVATAR_SCALE, MAX_AVATAR_SCALE)
    }

    // Keeps NaN or out-of-range offsets from reaching the native renderer, which would otherwise
    // move the camera to an unusable position.
    private fun Float.sanitizedAvatarOffset(): Float = when {
        isNaN() -> 0f
        else -> coerceIn(-MAX_AVATAR_OFFSET, MAX_AVATAR_OFFSET)
    }

    // Copies avatar bytes into NSData so the host app can hand them to gltfio without another copy.
    @OptIn(BetaInteropApi::class, ExperimentalForeignApi::class)
    private fun ByteArray.toNSData(): NSData {
        if (isEmpty()) {
            return NSData.create(bytes = null, length = 0u)
        }

        // Pin the ByteArray while Foundation copies from its backing memory into NSData. This
        // copy is synchronous and thread-safe for the provided ByteArray contents, but it still
        // assumes the selected asset fits in memory. Asset-store misses are converted into the
        // existing render-load callback, while native allocation failures from NSData.create are
        // allowed to surface immediately instead of being swallowed here.
        return usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
        }
    }
}
