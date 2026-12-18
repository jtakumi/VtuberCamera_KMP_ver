package com.example.vtubercamera_kmp_ver.camera

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// 最新のカメラ権限状態を保持し、この画面での権限リクエストを仲介する。
@Stable
class CameraPermissionController(
    isGranted: Boolean,
    isChecking: Boolean,
    requestPermissionAction: () -> Unit,
) {
    var isGranted by mutableStateOf(isGranted)
        internal set

    var isChecking by mutableStateOf(isChecking)
        internal set

    private var requestPermissionAction: () -> Unit = requestPermissionAction

    fun requestPermission() {
        requestPermissionAction()
    }

    internal fun updateRequestPermissionAction(requestPermissionAction: () -> Unit) {
        this.requestPermissionAction = requestPermissionAction
    }

    internal fun update(
        isGranted: Boolean = this.isGranted,
        isChecking: Boolean = this.isChecking,
    ) {
        this.isGranted = isGranted
        this.isChecking = isChecking
    }
}

@Composable
expect fun rememberCameraPermissionController(): CameraPermissionController
