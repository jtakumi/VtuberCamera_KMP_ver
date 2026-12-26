package com.example.vtubercamera_kmp_ver.avatar.render

import android.graphics.Bitmap

/**
 * 表示中の Filament アバターを、写真へ合成するための 1 枚の画像として読み出す口。
 *
 * アバターの描画レイヤーが [com.example.vtubercamera_kmp_ver.camera.AndroidCameraPlatformBridge] 経由で
 * データ層へ渡す。グローバルな object を介さないので、テストでは任意の画像を返す実装に差し替えられる。
 */
internal fun interface AndroidAvatarFrameSource {
    // 現在のアバターの描画結果を返す。まだ描画できないときは null を返す。main thread から呼ぶ。
    fun captureFrame(): Bitmap?
}
