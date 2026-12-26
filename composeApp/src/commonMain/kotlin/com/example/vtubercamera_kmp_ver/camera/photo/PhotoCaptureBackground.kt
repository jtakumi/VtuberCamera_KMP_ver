package com.example.vtubercamera_kmp_ver.camera.photo

import com.example.vtubercamera_kmp_ver.camera.background.CameraBackgroundUiState
import com.example.vtubercamera_kmp_ver.camera.background.CameraBackgroundMode
import com.example.vtubercamera_kmp_ver.camera.settings.BackgroundImageSettings

/**
 * 写真を撮る瞬間の背景。撮影処理へ引数で渡し、アバターの後ろに合成する。
 *
 * 以前は UI が背景を変えるたびに Repository へ押し込んでいたが、撮影時に渡すことで
 * Repository が UI の状態を持たずに済み、どの背景で撮ったかも呼び出し元から分かる。
 */
data class PhotoCaptureBackground(
    /** 背景画像が無いときに塗る単色の背景。 */
    val mode: CameraBackgroundMode = CameraBackgroundUiState().mode,
    /** 単色の代わりに使う背景画像と、その切り抜き。画像が無ければ単色だけを使う。 */
    val image: BackgroundImageSettings = BackgroundImageSettings(),
)
