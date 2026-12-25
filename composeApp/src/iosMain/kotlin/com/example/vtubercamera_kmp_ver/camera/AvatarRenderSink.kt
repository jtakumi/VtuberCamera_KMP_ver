package com.example.vtubercamera_kmp_ver.camera

import platform.Foundation.NSData

/**
 * iosApp の Filament renderer が、shared Compose のアバター描画状態を受け取るための契約。
 *
 * 以前は NSNotification の userInfo 辞書でキー名を両側に持っていたが、型つきの引数にすることで
 * キー名の書き間違いや型の取り違えをコンパイル時に見つけられるようにする。
 * すべての呼び出しは Compose の composition と同じ main thread から行う。
 */
interface AvatarRenderSink {
    /** 新しく選ばれたアバターのデータを読み込ませる。 */
    fun applySelectedAvatar(selection: IOSAvatarSelectionPayload)

    /** 表示中のアバターを消す。 */
    fun clearAvatar()

    /** 顔トラッキングとアバター倍率・位置の最新値を渡す。 */
    fun updateRenderFrame(frame: IOSAvatarRenderFrame)

    /** renderer がクリアに使う背景の名前（Swift 側の IOSAvatarBackgroundMode の rawValue）を渡す。 */
    fun updateBackgroundMode(modeName: String)
}

/** renderer へ渡す、選択中アバターのデータと VRM の骨・表情の情報。 */
class IOSAvatarSelectionPayload(
    val assetId: Long,
    val contentHash: Int,
    val fileName: String,
    val assetBytes: NSData,
    val isVrm0: Boolean,
    /** glTF の node 名。node index の順に並ぶ。名前の無い node は空文字。 */
    val nodeNames: List<String>,
    val humanoidBones: List<IOSAvatarHumanoidBone>,
    val expressions: List<IOSAvatarExpression>,
)

/** VRM の humanoid 骨名と、それに対応する glTF の node 名。 */
data class IOSAvatarHumanoidBone(
    val boneName: String,
    val nodeName: String,
)

/** VRM の表情 1 つと、それが動かす morph target の一覧。 */
data class IOSAvatarExpression(
    val runtimeName: String,
    val morphTargetBinds: List<IOSAvatarMorphTargetBind>,
)

/** 表情が動かす morph target 1 つ。node index は renderer 側で Filament の entity へ解決する。 */
data class IOSAvatarMorphTargetBind(
    val nodeIndex: Int,
    val morphTargetIndex: Int,
    val weight: Float,
)

/** 1 フレーム分の描画状態。倍率と位置は shared 側で範囲内に収めてから渡す。 */
data class IOSAvatarRenderFrame(
    val avatarScale: Float,
    val avatarOffsetX: Float,
    val avatarOffsetY: Float,
    val headYawDegrees: Float,
    val headPitchDegrees: Float,
    val headRollDegrees: Float,
    val bodySwayDegrees: Float,
    val bodyLeanDegrees: Float,
    val leftEyeBlink: Float,
    val rightEyeBlink: Float,
    val jawOpen: Float,
    val mouthSmile: Float,
    val trackingConfidence: Float,
    val isTracking: Boolean,
)

/**
 * iosApp が登録した [AvatarRenderSink] を保持し、shared 側からの描画状態を配る。
 *
 * host view ごとに renderer があるため、複数の sink を登録できる。登録・解除・配信はどれも
 * main thread からだけ行われるので、追加の同期は行わない。
 *
 * sink は Swift のオブジェクトで、Kotlin へ渡るたびに参照が同一になるとは限らない。そのため同じ sink かは
 * `===` ではなく `==`（Objective-C の isEqual:。NSObject の既定はポインタの比較）で判断する。
 */
object IOSAvatarRenderSinks {
    private val sinks = mutableListOf<AvatarRenderSink>()

    // 同じ sink を二重に登録しても、配信は 1 回にする。
    fun register(sink: AvatarRenderSink) {
        if (sinks.none { it == sink }) {
            sinks += sink
        }
    }

    // 登録されていない sink を解除しても何もしない。
    fun unregister(sink: AvatarRenderSink) {
        sinks.removeAll { it == sink }
    }

    // 配信中に sink が登録・解除されても安全なよう、その時点の一覧をコピーしてから呼ぶ。
    internal fun forEach(action: (AvatarRenderSink) -> Unit) {
        sinks.toList().forEach(action)
    }

    // [sink] が登録されているか。iosApp 側で接続・切断を確かめるために使う。
    fun isRegistered(sink: AvatarRenderSink): Boolean = sinks.any { it == sink }
}
