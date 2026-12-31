package com.example.vtubercamera_kmp_ver.camera

import com.example.vtubercamera_kmp_ver.camera.photo.PhotoCaptureBackground
import android.Manifest
import android.content.Context
import android.app.Activity
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.hardware.display.DisplayManager
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Log
import android.util.Range
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraState
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.ZoomState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.vtubercamera_kmp_ver.avatar.render.AndroidFilamentAvatarHost
import com.example.vtubercamera_kmp_ver.avatar.render.AvatarAssetLoadException
import com.example.vtubercamera_kmp_ver.avatar.render.AvatarAssetLoadFailureKind
import com.example.vtubercamera_kmp_ver.avatar.state.AvatarRenderState
import com.example.vtubercamera_kmp_ver.camera.avatar.AvatarOffset
import com.example.vtubercamera_kmp_ver.camera.background.CameraBackgroundMode
import com.example.vtubercamera_kmp_ver.camera.capturemode.CameraCaptureMode
import com.example.vtubercamera_kmp_ver.camera.settings.BackgroundImageSettings
import com.example.vtubercamera_kmp_ver.camera.settings.BgmPlayer
import com.example.vtubercamera_kmp_ver.camera.settings.CameraSettings
import com.example.vtubercamera_kmp_ver.camera.settings.CameraSettingsPlatform
import com.example.vtubercamera_kmp_ver.camera.settings.CameraSettingsRepository
import com.example.vtubercamera_kmp_ver.camera.settings.StoredMedia
import com.example.vtubercamera_kmp_ver.camera.video.VideoRecordingAudioOptions
import com.example.vtubercamera_kmp_ver.theme.spacing
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import vtubercamera_kmp_ver.composeapp.generated.resources.Res
import vtubercamera_kmp_ver.composeapp.generated.resources.avatar_preview_author_label
import vtubercamera_kmp_ver.composeapp.generated.resources.avatar_preview_version_label
import vtubercamera_kmp_ver.composeapp.generated.resources.avatar_preview_vrm_badge
import vtubercamera_kmp_ver.composeapp.generated.resources.file_picker_open_failed
import vtubercamera_kmp_ver.composeapp.generated.resources.file_picker_read_failed
import vtubercamera_kmp_ver.composeapp.generated.resources.vrm_error_invalid_format
import vtubercamera_kmp_ver.composeapp.generated.resources.vrm_error_read_failed
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Composable
actual fun rememberCameraPermissionController(): CameraPermissionController {
    val context = LocalContext.current
    var permissionGranted by remember { mutableStateOf<Boolean?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionGranted = granted
    }
    val requestPermissionActionState = rememberUpdatedState(
        newValue = {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        },
    )
    val controller = remember { createCameraPermissionController() }

    SideEffect {
        controller.updateRequestPermissionAction {
            requestPermissionActionState.value()
        }
    }

    LaunchedEffect(context) {
        permissionGranted = context.hasCameraPermission()
    }

    LaunchedEffect(permissionGranted) {
        controller.update(
            isGranted = permissionGranted == true,
            isChecking = permissionGranted == null,
        )
    }

    return controller
}

@Composable
actual fun rememberFilePickerLauncher(onFilePicked: (FilePickerResult) -> Unit): FilePickerLauncher {
    val context = LocalContext.current
    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) {
            onFilePicked(FilePickerResult.Cancelled)
            return@rememberLauncherForActivityResult
        }

        val fileName = context.resolveDisplayName(uri) ?: uri.lastPathSegment ?: "selected.glb"
        val result = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes()
            } ?: throw FilePickerException(Res.string.file_picker_read_failed)
        }.fold(
            onSuccess = { bytes ->
                VrmAvatarParser.parse(fileName = fileName, bytes = bytes).fold(
                    onSuccess = { FilePickerResult.Success(it) },
                    onFailure = { throwable -> throwable.toFilePickerError() },
                )
            },
            onFailure = { throwable -> throwable.toFilePickerError(defaultMessageRes = Res.string.file_picker_open_failed) },
        )
        onFilePicked(result)
    }

    return FilePickerLauncher(
        launch = {
            pickerLauncher.launch(arrayOf("*/*"))
        },
    )
}

@Composable
@ExperimentalGetImage
@ExperimentalCamera2Interop
actual fun CameraPreviewHost(
    modifier: Modifier,
    platformBridge: CameraPlatformBridge,
    lensFacing: CameraLensFacing,
    backgroundMode: CameraBackgroundMode,
    backgroundImage: BackgroundImageSettings,
    captureMode: CameraCaptureMode,
    onLensFacingChanged: (CameraLensFacing) -> Unit,
    onFaceTrackingFrameChanged: (NormalizedFaceFrame?) -> Unit,
) {
    if (LocalInspectionMode.current) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Camera Preview Placeholder",
                color = Color.White
            )
        }
        return
    }

    // backgroundMode と backgroundImage は iOS が native view の内側で背景を描くための値。Android は背景を
    // Compose 側で描き、写真の背景は撮影時に CameraRepository.capturePhoto へ渡すので、ここでは使わない。
    val bridge = remember(platformBridge) { platformBridge.requireAndroidBridge() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraProviderFuture = remember(context) { ProcessCameraProvider.getInstance(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val onFaceTrackingFrameChangedState = rememberUpdatedState(onFaceTrackingFrameChanged)
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            // CameraX の surface は維持しつつ、実映像を View 自身から一切描画しない。
            alpha = 0f
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { previewView },
    )

    // カメラを止められた後に開き直すための要求番号。増やすと下の DisposableEffect が use case を結び直す。
    var cameraRebindRequest by remember { mutableIntStateOf(0) }
    // 続けて開き直した回数。カメラが開けたら 0 へ戻す。待ち時間を延ばすのに使う。
    val cameraReopenAttempt = remember { intArrayOf(0) }

    DisposableEffect(lifecycleOwner, previewView, cameraProviderFuture, lensFacing, cameraRebindRequest) {
        val executor = ContextCompat.getMainExecutor(context)
        val mainHandler = Handler(Looper.getMainLooper())
        val requestCameraRebind = Runnable { cameraRebindRequest++ }
        // 結んだカメラの LiveData から外す処理。同じカメラの CameraInfo は結び直しても同じなので、外さないと observer が溜まる。
        var removeCameraObservers: (() -> Unit)? = null
        // Activity を再生成しない構成変更（回転・折りたたみ/展開・リサイズ）では use case が作り直されないため、
        // 表示の向きが変わったら撮影・解析の targetRotation を追従させる。
        var boundImageCapture: ImageCapture? = null
        var boundAnalysis: ImageAnalysis? = null
        val displayManager = context.getSystemService(DisplayManager::class.java)
        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                val rotation = previewView.display?.rotation ?: return
                boundImageCapture?.targetRotation = rotation
                boundAnalysis?.targetRotation = rotation
            }
        }
        displayManager?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        val listener = Runnable {
            var attemptedLensFacing = lensFacing
            runCatching {
                val cameraProvider = cameraProviderFuture.get()
                val resolvedLensFacing = cameraProvider.resolveLensFacing(lensFacing)
                attemptedLensFacing = resolvedLensFacing
                if (resolvedLensFacing != lensFacing) {
                    onLensFacingChanged(resolvedLensFacing)
                }

                val selector = resolvedLensFacing.toCameraSelector()
                if (!cameraProvider.hasCameraSafely(selector)) {
                    cameraProvider.unbindAll()
                    bridge.onPlatformPreviewError(
                        lensFacing = resolvedLensFacing,
                        error = CameraError.CameraUnavailable,
                    )
                    return@Runnable
                }

                val faceTrackingAnalyzer = AndroidFaceTrackingAnalyzer(
                    lensFacing = resolvedLensFacing,
                    onFaceFrame = { frame ->
                        executor.execute {
                            onFaceTrackingFrameChangedState.value(frame)
                        }
                    },
                )

                val preview = Preview.Builder()
                    .build()
                    .also { it.surfaceProvider = previewView.surfaceProvider }

                val analysisBuilder = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                // 描画と ML Kit の更新を 30 fps に揃え、60 fps センサーで不要な解析をしない。
                Camera2Interop.Extender(analysisBuilder).setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                    Range(TARGET_ANALYSIS_FRAME_RATE, TARGET_ANALYSIS_FRAME_RATE),
                )
                val analysis = analysisBuilder.build().also {
                    it.setAnalyzer(analysisExecutor, faceTrackingAnalyzer)
                }

                val imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()

                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    analysis,
                    imageCapture,
                )
                boundImageCapture = imageCapture
                boundAnalysis = analysis
                previewView.display?.rotation?.let { rotation ->
                    imageCapture.targetRotation = rotation
                    analysis.targetRotation = rotation
                }
                bridge.onPlatformCameraControlReady(camera.cameraControl)
                bridge.onPlatformImageCaptureReady(imageCapture)
                // 現在の倍率をLiveDataで監視する
                val zoomLiveData = camera.cameraInfo.zoomState
                val zoomObserver = Observer<ZoomState> { zoomState ->
                    bridge.onPlatformZoomStateChanged(
                        zoomUiState = CameraZoomUiState(
                            currentCameraZoomRatio = zoomState.zoomRatio ,
                            minCameraZoomRatio = zoomState.minZoomRatio ,
                            maxCameraZoomRatio = zoomState.maxZoomRatio ,
                        )
                    )
                }
                zoomLiveData.observe(lifecycleOwner,zoomObserver)
                // OS にカメラを止められたなど、CameraX が自分では開き直さない止まり方をしたら、待ってから結び直す。
                val cameraStateLiveData = camera.cameraInfo.cameraState
                val cameraStateObserver = Observer<CameraState> { cameraState ->
                    if (cameraState.type == CameraState.Type.OPEN) {
                        cameraReopenAttempt[0] = 0
                        mainHandler.removeCallbacks(requestCameraRebind)
                        return@Observer
                    }
                    val reopenDelayMillis = cameraReopenDelayMillisOrNull(
                        type = cameraState.type,
                        errorCode = cameraState.error?.code,
                        attempt = cameraReopenAttempt[0],
                    ) ?: return@Observer
                    Log.w(
                        CAMERA_PREVIEW_TAG,
                        "Camera stopped (${cameraState.type}, error ${cameraState.error?.code}); " +
                            "reopening in $reopenDelayMillis ms",
                    )
                    cameraReopenAttempt[0]++
                    mainHandler.removeCallbacks(requestCameraRebind)
                    mainHandler.postDelayed(requestCameraRebind, reopenDelayMillis)
                }
                cameraStateLiveData.observe(lifecycleOwner, cameraStateObserver)
                removeCameraObservers = {
                    zoomLiveData.removeObserver(zoomObserver)
                    cameraStateLiveData.removeObserver(cameraStateObserver)
                }

                (previewView.tag as? AndroidFaceTrackingAnalyzer)?.close()
                previewView.tag = faceTrackingAnalyzer
                bridge.onPlatformPreviewStarted(resolvedLensFacing)
            }.onFailure {
                (previewView.tag as? AndroidFaceTrackingAnalyzer)?.close()
                previewView.tag = null
                bridge.onPlatformImageCaptureReady(null)
                onFaceTrackingFrameChangedState.value(null)
                bridge.onPlatformPreviewError(
                    lensFacing = attemptedLensFacing,
                    error = CameraError.PreviewInitializationFailed,
                )
            }
        }

        cameraProviderFuture.addListener(listener, executor)

        onDispose {
            mainHandler.removeCallbacks(requestCameraRebind)
            removeCameraObservers?.invoke()
            removeCameraObservers = null
            displayManager?.unregisterDisplayListener(displayListener)
            boundImageCapture = null
            boundAnalysis = null
            (previewView.tag as? AndroidFaceTrackingAnalyzer)?.close()
            previewView.tag = null
            onFaceTrackingFrameChangedState.value(null)
            if (cameraProviderFuture.isDone) {
                cameraProviderFuture.get().unbindAll()
            }
            bridge.onPlatformImageCaptureReady(null)
        }
    }

    // 画面録画はカメラのバインドとは独立しているため、画面（ウィンドウ）が存在する間だけ登録する。
    val screenRecorderView = LocalView.current
    DisposableEffect(bridge, context, screenRecorderView) {
        val screenRecorder = AndroidScreenVideoRecorder(
            context = context,
            windowProvider = { screenRecorderView.context.findActivity()?.window },
            // 録画開始のたびに権限を確かめ、許可されていれば音声も録る。
            isMicrophonePermitted = { context.hasMicrophonePermission() },
            resolveMediaFile = { media ->
                bridge.resolveStoredMediaFile(media)
            },
        )
        bridge.onPlatformVideoRecorderReady(screenRecorder)
        onDispose {
            bridge.onPlatformVideoRecorderReady(null)
        }
    }

    // 動画モードへ切り替えた時点でマイク権限を要求し、録画の開始時に権限ダイアログで中断されないようにする。
    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        // 拒否されても録画は止めない。結果は保持せず、録画開始時に権限を確かめ直して映像のみで録画する。
    }
    LaunchedEffect(captureMode) {
        if (captureMode == CameraCaptureMode.Video && !context.hasMicrophonePermission()) {
            microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(analysisExecutor) {
        onDispose {
            analysisExecutor.shutdown()
        }
    }
}

private const val TARGET_ANALYSIS_FRAME_RATE = 30
private const val CAMERA_PREVIEW_TAG = "CameraPreviewHost"

@Composable
actual fun AvatarPreviewOverlay(
    avatarPreview: AvatarPreviewData,
    modifier: Modifier,
) {
    val thumbnailBitmap = rememberAvatarBitmap(avatarPreview)

    Surface(
        modifier = modifier.fillMaxWidth(0.72f),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        tonalElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier.padding(MaterialTheme.spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (thumbnailBitmap != null) {
                Image(
                    bitmap = thumbnailBitmap,
                    contentDescription = avatarPreview.avatarName,
                    modifier = Modifier.size(96.dp),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .background(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(Res.string.avatar_preview_vrm_badge),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Column(
                modifier = Modifier.heightIn(min = 96.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = avatarPreview.avatarName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = avatarPreview.fileName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                avatarPreview.authorName?.let { author ->
                    Text(
                        text = stringResource(Res.string.avatar_preview_author_label, author),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                avatarPreview.vrmVersion?.let { version ->
                    Text(
                        text = stringResource(Res.string.avatar_preview_version_label, version),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

// アバターの表示可能領域は CameraScreen から渡された layer 全体、つまり画面全体とする。
// ボタン類は Compose 側でより手前の layer に置かれるため、拡大したアバターに隠されない。
@Composable
actual fun AvatarBodyOverlay(
    avatarSelection: AvatarSelectionData,
    avatarRenderState: AvatarRenderState,
    avatarScale: Float,
    avatarOffset: AvatarOffset,
    backgroundMode: CameraBackgroundMode,
    isBackgroundImageActive: Boolean,
    onAvatarRenderLoadFailed: (AvatarAssetHandle, StringResource) -> Unit,
    platformBridge: CameraPlatformBridge,
    modifier: Modifier,
) {
    val bridge = remember(platformBridge) { platformBridge.requireAndroidBridge() }
    AvatarRendererHostView(
        avatarSelection = avatarSelection,
        avatarRenderState = avatarRenderState,
        avatarScale = avatarScale,
        avatarOffset = avatarOffset,
        onAvatarRenderLoadFailed = onAvatarRenderLoadFailed,
        platformBridge = bridge,
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
private fun AvatarRendererHostView(
    avatarSelection: AvatarSelectionData,
    avatarRenderState: AvatarRenderState,
    avatarScale: Float,
    avatarOffset: AvatarOffset,
    onAvatarRenderLoadFailed: (AvatarAssetHandle, StringResource) -> Unit,
    platformBridge: AndroidCameraPlatformBridge,
    modifier: Modifier = Modifier,
) {
    AndroidFilamentAvatarHost(
        avatarSelection = avatarSelection,
        avatarRenderState = avatarRenderState,
        avatarScale = avatarScale,
        avatarOffset = avatarOffset,
        onAvatarLoadFailure = { throwable ->
            onAvatarRenderLoadFailed(
                avatarSelection.assetHandle,
                throwable.toAvatarRenderErrorMessageRes(),
            )
        },
        platformBridge = platformBridge,
        modifier = modifier,
    )
}

private fun Context.hasMicrophonePermission(): Boolean {
    return ContextCompat.checkSelfPermission(
        this,
        Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED
}

// Compose の View から、ラップされた Context をたどって所属する Activity を探す。
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun Context.hasCameraPermission(): Boolean {
    return ContextCompat.checkSelfPermission(
        this,
        Manifest.permission.CAMERA,
    ) == PackageManager.PERMISSION_GRANTED
}

internal fun Context.resolveDisplayName(uri: Uri): String? {
    return contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0 && cursor.moveToFirst()) {
                cursor.getString(nameIndex)
            } else {
                null
            }
        }
}

private fun Throwable.toFilePickerError(defaultMessageRes: StringResource = Res.string.vrm_error_read_failed): FilePickerResult.Error {
    return when (this) {
        is FilePickerException -> FilePickerResult.Error(messageRes)
        else -> FilePickerResult.Error(defaultMessageRes)
    }
}

private fun AvatarAssetLoadException.toAvatarRenderErrorMessageRes():
        StringResource {
    return when (kind) {
        AvatarAssetLoadFailureKind.AssetUnavailable -> Res.string.vrm_error_read_failed
        AvatarAssetLoadFailureKind.InvalidAsset -> Res.string.vrm_error_invalid_format
        AvatarAssetLoadFailureKind.ResourceLoadFailed -> Res.string.vrm_error_read_failed
        AvatarAssetLoadFailureKind.SceneSetupFailed -> Res.string.vrm_error_read_failed
    }
}

@Composable
private fun rememberAvatarBitmap(avatarPreview: AvatarPreviewData) =
    remember(avatarPreview.thumbnailBytes) {
        avatarPreview.thumbnailBytes?.let { bytes ->
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
    }

@Composable
actual fun rememberCameraRepositories(
    permissionController: CameraPermissionController,
): CameraRepositories {
    val context = LocalContext.current
    if (LocalInspectionMode.current) {
        return remember { createMockCameraRepositories() }
    }
    // Activity が再生成されても ViewModel と同じ寿命で repository を保持し、撮影先が古い instance に残るのを防ぐ。
    val holder: AndroidCameraRepositoriesHolder = viewModel {
        AndroidCameraRepositoriesHolder(context.applicationContext, permissionController)
    }
    SideEffect { holder.updatePermissionController(permissionController) }
    return holder.repositories
}

private fun createMockCameraRepositories(): CameraRepositories {
    return CameraRepositories(
        cameraRepository = object : CameraRepository {
            override suspend fun startPreview(lensFacing: CameraLensFacing): Result<CameraLensFacing> =
                Result.success(lensFacing)

            override suspend fun stopPreview() {}
            override suspend fun resolveInitialLens(preferred: CameraLensFacing): Result<CameraLensFacing> =
                Result.success(preferred)

            override fun observePreviewState(): Flow<PreviewState> = emptyFlow()
            override fun observePhotoCaptureState(): Flow<PhotoCaptureState> = emptyFlow()
            override suspend fun capturePhoto(background: PhotoCaptureBackground): Result<String?> =
                Result.success(null)
            override fun observeVideoRecordingState(): Flow<VideoRecordingState> = emptyFlow()
            override suspend fun startVideoRecording(audioOptions: VideoRecordingAudioOptions): Result<Unit> =
                Result.success(Unit)
            override suspend fun stopVideoRecording(): Result<String?> = Result.success(null)
            override fun observeZoomState(): Flow<CameraZoomUiState> = emptyFlow()
            override fun setZoomRatio(updatedZoomRatio: Float) {}
        },
        // プレビュー表示ではカメラを開かないため、通知は受け取っても何もしない。
        platformBridge = object : CameraPlatformBridge {
            override fun onPlatformPreviewStarted(lensFacing: CameraLensFacing) {}
            override fun onPlatformPreviewError(lensFacing: CameraLensFacing, error: CameraError) {}
            override fun onPlatformZoomStateChanged(zoomUiState: CameraZoomUiState) {}
        },
        permissionRepository = object : PermissionRepository {
            override suspend fun checkCameraPermission(): PermissionState = PermissionState.Granted
            override suspend fun requestCameraPermission(): PermissionState = PermissionState.Granted
        },
        settingsPlatform = createMockCameraSettingsPlatform(),
    )
}

// プレビュー用の設定。保存せず、BGM も鳴らさない。
private fun createMockCameraSettingsPlatform(): CameraSettingsPlatform {
    return CameraSettingsPlatform(
        settingsRepository = object : CameraSettingsRepository {
            override fun load(): Result<CameraSettings> = Result.success(CameraSettings())
            override fun save(settings: CameraSettings): Result<Unit> = Result.success(Unit)
            override fun deleteMedia(media: StoredMedia): Result<Unit> = Result.success(Unit)
            override fun read(media: StoredMedia): ByteArray? = null
        },
        bgmPlayer = object : BgmPlayer {
            override var onPlaybackFailed: (() -> Unit)? = null
            override val isPlaying: Boolean = false
            override val positionMs: Long = 0L
            override fun play(track: StoredMedia, volume: Float, startPositionMs: Long): Result<Unit> =
                Result.success(Unit)

            override fun stop() {}
            override fun setVolume(volume: Float) {}
            override fun release() {}
        },
    )
}

private fun createCameraPermissionController(): CameraPermissionController {
    return CameraPermissionController(
        isGranted = false,
        isChecking = true,
        requestPermissionAction = {},
    )
}

internal fun createCameraRepositories(
    context: Context,
    permissionController: () -> CameraPermissionController,
): CameraRepositories {
    val previewState = MutableStateFlow<PreviewState>(PreviewState.Preparing)
    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
    val settingsRepository = AndroidCameraSettingsRepository(context)
    val settingsPlatform = CameraSettingsPlatform(
        settingsRepository = settingsRepository,
        bgmPlayer = AndroidBgmPlayer(resolveFile = settingsRepository::resolveMediaFile),
    )
    val cameraRepository = AndroidCameraRepository(
        cameraAvailabilityProvider = {
            ProcessCameraProviderLensAvailability(cameraProviderFuture.await())
        },
        previewState = previewState,
        photoOutputFactory = ::createTempFilePhotoOutput,
        photoBitmapSaver = { bitmap -> savePhotoBitmapToGallery(context.contentResolver, bitmap) },
        storedMediaFileResolver = settingsRepository::resolveMediaFile,
    )
    return CameraRepositories(
        // ViewModel 向けの口とプレビュー向けの口を、同じ repository が実装する。
        cameraRepository = cameraRepository,
        platformBridge = cameraRepository,
        permissionRepository = object : PermissionRepository {
            override suspend fun checkCameraPermission(): PermissionState {
                val currentController = permissionController()
                return when {
                    currentController.isChecking -> PermissionState.Unknown
                    currentController.isGranted -> PermissionState.Granted
                    else -> PermissionState.Denied
                }
            }

            override suspend fun requestCameraPermission(): PermissionState {
                permissionController().requestPermission()
                return checkCameraPermission()
            }
        },
        settingsPlatform = settingsPlatform,
    )
}

private suspend fun ListenableFuture<ProcessCameraProvider>.await(): ProcessCameraProvider =
    suspendCancellableCoroutine { continuation ->
        addListener(
            {
                runCatching { get() }
                    .onSuccess { continuation.resume(it) }
                    .onFailure { continuation.resumeWithException(it) }
            },
            { runnable -> runnable.run() },
        )
    }
