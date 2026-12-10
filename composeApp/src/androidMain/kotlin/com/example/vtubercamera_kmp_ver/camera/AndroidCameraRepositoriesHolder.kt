package com.example.vtubercamera_kmp_ver.camera

import android.content.Context
import androidx.lifecycle.ViewModel

/**
 * Activity の構成変更をまたいで camera repository を保持する。
 * 権限要求は現在の Activity に紐付く controller へ渡し、破棄済み Activity を参照しない。
 */
internal class AndroidCameraRepositoriesHolder(
    applicationContext: Context,
    initialPermissionController: CameraPermissionController,
) : ViewModel() {
    private var permissionController = initialPermissionController

    val repositories: CameraRepositories = createCameraRepositories(
        context = applicationContext,
        permissionController = { permissionController },
    )

    // 再生成された Activity の権限 launcher へ参照を更新する。
    fun updatePermissionController(controller: CameraPermissionController) {
        permissionController = controller
    }
}
