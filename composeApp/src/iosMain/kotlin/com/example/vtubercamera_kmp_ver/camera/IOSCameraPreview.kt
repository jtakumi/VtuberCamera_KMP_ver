@file:OptIn(
    kotlinx.cinterop.BetaInteropApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

package com.example.vtubercamera_kmp_ver.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import com.example.vtubercamera_kmp_ver.avatar.state.AvatarRenderState
import com.example.vtubercamera_kmp_ver.camera.avatar.AvatarOffset
import com.example.vtubercamera_kmp_ver.camera.background.CameraBackgroundMode
import com.example.vtubercamera_kmp_ver.camera.capturemode.CameraCaptureMode
import com.example.vtubercamera_kmp_ver.camera.settings.BackgroundImageCrop
import com.example.vtubercamera_kmp_ver.camera.settings.BackgroundImageSettings
import com.example.vtubercamera_kmp_ver.camera.settings.CameraSettingsPlatform
import com.example.vtubercamera_kmp_ver.camera.settings.visibleRegion
import com.example.vtubercamera_kmp_ver.theme.spacing
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.get
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.ARKit.ARBlendShapeLocationEyeBlinkLeft
import platform.ARKit.ARBlendShapeLocationEyeBlinkRight
import platform.ARKit.ARBlendShapeLocationJawOpen
import platform.ARKit.ARBlendShapeLocationMouthSmileLeft
import platform.ARKit.ARBlendShapeLocationMouthSmileRight
import platform.ARKit.ARFaceAnchor
import platform.ARKit.ARFaceTrackingConfiguration
import platform.ARKit.ARSCNView
import platform.ARKit.ARSCNViewDelegateProtocol
import platform.ARKit.ARSession
import platform.ARKit.ARTrackingState
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceDiscoverySession
import platform.AVFoundation.AVCaptureDeviceTypeBuiltInUltraWideCamera
import platform.AVFoundation.AVCaptureDeviceTypeBuiltInWideAngleCamera
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureDevicePositionBack
import platform.AVFoundation.AVCaptureDevicePositionFront
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCapturePhoto
import platform.AVFoundation.AVCapturePhotoCaptureDelegateProtocol
import platform.AVFoundation.AVCapturePhotoOutput
import platform.AVFoundation.AVCapturePhotoSettings
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.fileDataRepresentation
import platform.AVFoundation.maxAvailableVideoZoomFactor
import platform.AVFoundation.minAvailableVideoZoomFactor
import platform.AVFoundation.requestAccessForMediaType
import platform.AVFoundation.videoZoomFactor
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.getBytes
import platform.Photos.PHAssetCreationRequest
import platform.Photos.PHAssetResourceTypePhoto
import platform.SceneKit.SCNScene
import platform.SceneKit.SCNNode
import platform.SceneKit.SCNSceneRendererProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIColor
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerMode
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImageView
import platform.UIKit.UIViewContentMode
import platform.UIKit.UIView
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create
import vtubercamera_kmp_ver.composeapp.generated.resources.Res
import vtubercamera_kmp_ver.composeapp.generated.resources.file_picker_open_failed
import vtubercamera_kmp_ver.composeapp.generated.resources.file_picker_read_failed
import vtubercamera_kmp_ver.composeapp.generated.resources.vrm_error_read_failed

private typealias IOSPhotoComposer = (UIImage, (UIImage?) -> Unit) -> Unit

@Composable
// カメラ権限の現在状態を監視し、権限要求処理を組み立てたコントローラーを保持する。
actual fun rememberCameraPermissionController(): CameraPermissionController {
    val controller = remember {
        CameraPermissionController(
            isGranted = false,
            isChecking = true,
            requestPermissionAction = {},
        )
    }

    LaunchedEffect(Unit) {
        val status = AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)
        controller.update(
            isGranted = status == AVAuthorizationStatusAuthorized,
            isChecking = false,
        )
    }

    controller.updateRequestPermissionAction {
        val current = AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)
        if (current == AVAuthorizationStatusAuthorized) {
            controller.update(
                isGranted = true,
                isChecking = false,
            )
        } else if (current != AVAuthorizationStatusNotDetermined) {
            // iOS は一度拒否された権限のダイアログを再表示しないため、
            // アプリ設定を開いてユーザーが手動で変更できるようにする。
            NSURL(string = UIApplicationOpenSettingsURLString).let { settingsUrl ->
                UIApplication.sharedApplication.openURL(
                    url = settingsUrl,
                    options = emptyMap<Any?, Any?>(),
                    completionHandler = null,
                )
            }
            controller.update(
                isGranted = false,
                isChecking = false,
            )
        } else {
            controller.update(isChecking = true)
            AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
                dispatch_async(dispatch_get_main_queue()) {
                    controller.update(
                        isGranted = granted,
                        isChecking = false,
                    )
                }
            }
        }
    }

    return controller
}

@Composable
// iOS のドキュメントピッカーを起動するランチャーを生成する。
actual fun rememberFilePickerLauncher(onFilePicked: (FilePickerResult) -> Unit): FilePickerLauncher {
    val onFilePickedState = rememberUpdatedState(onFilePicked)
    val pickerDelegate = remember {
        IOSDocumentPickerDelegate { result ->
            onFilePickedState.value(result)
        }
    }

    return remember(pickerDelegate) {
        FilePickerLauncher(
            launch = {
                currentPresentedViewController()?.let { viewController ->
                    val pickerViewController = UIDocumentPickerViewController(
                        documentTypes = listOf("public.item"),
                        inMode = UIDocumentPickerMode.UIDocumentPickerModeImport,
                    )
                    pickerViewController.delegate = pickerDelegate
                    pickerViewController.allowsMultipleSelection = false
                    pickerViewController.shouldShowFileExtensions = true
                    viewController.presentViewController(
                        viewControllerToPresent = pickerViewController,
                        animated = true,
                        completion = null,
                    )
                } ?: onFilePickedState.value(FilePickerResult.Error(Res.string.file_picker_open_failed))
            },
        )
    }
}

@Composable
// Compose 上に iOS カメラプレビューを表示し、レンズ切り替えと開始停止を管理する。
actual fun CameraPreviewHost(
    modifier: Modifier,
    cameraRepository: CameraRepository,
    lensFacing: CameraLensFacing,
    backgroundMode: CameraBackgroundMode,
    backgroundImage: BackgroundImageSettings,
    // iOS の画面録画は撮影モードに依らず使え、マイク権限は ReplayKit が録画開始時に要求するため参照しない。
    captureMode: CameraCaptureMode,
    onLensFacingChanged: (CameraLensFacing) -> Unit,
    onFaceTrackingFrameChanged: (NormalizedFaceFrame?) -> Unit,
) {
    val sessionManager = remember { IOSCameraSessionManager() }
    val faceTrackingSessionManager = remember { IOSFaceTrackingSessionManager() }
    val previewView = remember { CameraPreviewContainerView() }
    val usesFaceTracking = remember(lensFacing) { lensFacing.shouldUseIosFaceTracking() }
    val currentOnFaceTrackingFrameChanged = rememberUpdatedState(onFaceTrackingFrameChanged)
    // 背景画像は native view の内側で描く。画像の読み込みは画像が変わったときだけ行う。
    val backgroundUiImage = remember(backgroundImage.image) { backgroundImage.image?.let(::loadStoredUiImage) }
    val photoComposer = rememberUpdatedState<IOSPhotoComposer>(
        newValue = { photo, onComposed ->
            val hostView = IOSAvatarRenderHost.activeHostView
            if (backgroundUiImage != null && hostView != null) {
                // UIKit flattens the transparent Metal layer against black. Read its RGBA pixels instead.
                IOSAvatarRenderHost.captureAvatarImage(hostView) { avatarImage ->
                    onComposed(avatarImage?.let {
                        photo.compositedWithBackgroundAndOverlay(
                            backgroundColor = backgroundMode.overlayColor,
                            backgroundImage = backgroundUiImage,
                            backgroundImageCrop = backgroundImage.crop,
                            overlayView = null,
                            overlayImage = it,
                        )
                    })
                }
            } else {
                onComposed(photo.compositedWithBackgroundAndOverlay(
                    backgroundColor = backgroundMode.overlayColor,
                    backgroundImage = backgroundUiImage,
                    backgroundImageCrop = backgroundImage.crop,
                    overlayView = hostView,
                ))
            }
        },
    )

    UIKitView(
        modifier = modifier.fillMaxSize(),
        factory = {
            previewView.backgroundColor = UIColor.blackColor
            // カメラ映像だけを表示し、Compose の操作とジェスチャーへタッチを渡す。
            previewView.userInteractionEnabled = false
            // UIKitView is composited above sibling Compose content on iOS. Always cover the native
            // camera image with a solid UIKit view. Keeping the
            // ARSCNView unhidden lets its renderer continue delivering face-anchor updates, and
            // painting the color here keeps it behind the glass surfaces' rounded corners.
            previewView.hidden = false
            previewView.alpha = 1.0
            previewView.showSolidBackground(backgroundMode.overlayColor)
            previewView.showBackgroundImage(backgroundUiImage, backgroundImage.crop)
            if (usesFaceTracking) {
                faceTrackingSessionManager.bindPreview(to = previewView)
            } else {
                sessionManager.bindPreview(to = previewView)
            }
            previewView
        },
        update = {
            it.userInteractionEnabled = false
            it.hidden = false
            it.alpha = 1.0
            it.showSolidBackground(backgroundMode.overlayColor)
            it.showBackgroundImage(backgroundUiImage, backgroundImage.crop)
            if (usesFaceTracking) {
                faceTrackingSessionManager.bindPreview(to = it)
            } else {
                sessionManager.bindPreview(to = it)
            }
        },
    )

    DisposableEffect(lensFacing, usesFaceTracking) {
        var isDisposed = false
        val onPreviewConfigured: (CameraLensFacing, Throwable?) -> Unit = { resolvedLens, error ->
            if (!isDisposed) {
                if (error == null) {
                    if (resolvedLens != lensFacing) {
                        onLensFacingChanged(resolvedLens)
                    }
                    // 顔追跡中は AVCaptureSession を止めているため、AVCapturePhotoOutput 側の capturer や
                    // zoom 制御を登録し直してはいけない。ARKit の snapshot 撮影を使い続ける。
                    (cameraRepository as? IOSCameraRepository)?.onPlatformCameraControlReady(
                        if (usesFaceTracking) null else sessionManager.cameraControl(),
                    )
                    (cameraRepository as? IOSCameraRepository)?.onPlatformPhotoCapturerReady(
                        if (usesFaceTracking) {
                            faceTrackingSessionManager.photoCapturer { photo, onComposed ->
                                photoComposer.value(photo, onComposed)
                            }
                        } else {
                            sessionManager.photoCapturer { photo, onComposed ->
                                photoComposer.value(photo, onComposed)
                            }
                        },
                    )
                    cameraRepository.onPlatformPreviewStarted(resolvedLens)
                } else {
                    (cameraRepository as? IOSCameraRepository)?.onPlatformCameraControlReady(null)
                    (cameraRepository as? IOSCameraRepository)?.onPlatformPhotoCapturerReady(null)
                    cameraRepository.onPlatformPreviewError(
                        lensFacing = resolvedLens,
                        error = CameraError.PreviewInitializationFailed,
                    )
                }
            }
        }

        if (usesFaceTracking) {
            faceTrackingSessionManager.stopPreview()
            sessionManager.stopPreview {
                if (!isDisposed) {
                    (cameraRepository as? IOSCameraRepository)?.onPlatformCameraControlReady(null)
                    (cameraRepository as? IOSCameraRepository)?.onPlatformPhotoCapturerReady(
                        faceTrackingSessionManager.photoCapturer { photo, onComposed ->
                            photoComposer.value(photo, onComposed)
                        },
                    )
                    faceTrackingSessionManager.startPreview(
                        onFaceTrackingFrameChanged = { frame ->
                            currentOnFaceTrackingFrameChanged.value(frame)
                        },
                        onComplete = onPreviewConfigured,
                    )
                }
            }
        } else {
            faceTrackingSessionManager.stopPreview()
            currentOnFaceTrackingFrameChanged.value(null)
            sessionManager.startPreview(
                requestedLensFacing = lensFacing,
                onComplete = onPreviewConfigured,
            )
        }

        onDispose {
            isDisposed = true
            faceTrackingSessionManager.stopPreview()
            sessionManager.stopPreview()
            (cameraRepository as? IOSCameraRepository)?.onPlatformPhotoCapturerReady(null)
            currentOnFaceTrackingFrameChanged.value(null)
        }
    }

    // 画面録画はカメラセッションや face tracking と独立した ReplayKit なので、プレビュー構成を
    // 切り替えても使い続けられるよう、画面が存在する間だけ 1 度登録する。
    DisposableEffect(cameraRepository) {
        (cameraRepository as? IOSCameraRepository)?.onPlatformVideoRecorderReady(IOSScreenVideoRecorder())
        onDispose {
            (cameraRepository as? IOSCameraRepository)?.onPlatformVideoRecorderReady(null)
        }
    }
}

@Composable
// 選択中アバターの簡易プレビューを重ねて表示する。
actual fun AvatarPreviewOverlay(
    avatarPreview: AvatarPreviewData,
    modifier: Modifier,
) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Text(avatarPreview.avatarName)
    }
}

@Composable
// アバター本体のレイヤーを画面全体へ表示する。renderer host view は iosApp から受け取り、
// Compose の layer 構成へ取り込むことでカメラ操作ボタンより後ろに描画されるようにする。
actual fun AvatarBodyOverlay(
    avatarSelection: AvatarSelectionData,
    avatarRenderState: AvatarRenderState,
    avatarScale: Float,
    avatarOffset: AvatarOffset,
    backgroundMode: CameraBackgroundMode,
    isBackgroundImageActive: Boolean,
    onAvatarRenderLoadFailed: (AvatarAssetHandle, org.jetbrains.compose.resources.StringResource) -> Unit,
    modifier: Modifier,
) {
    LaunchedEffect(avatarSelection.assetHandle) {
        val didPublish = runCatching {
            IOSAvatarRenderInterop.publishSelectedAvatar(avatarSelection)
        }.getOrElse {
            false
        }
        if (!didPublish) {
            onAvatarRenderLoadFailed(
                avatarSelection.assetHandle,
                Res.string.vrm_error_read_failed,
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            IOSAvatarRenderInterop.publishClearedAvatar()
        }
    }

    LaunchedEffect(avatarRenderState, avatarScale, avatarOffset) {
        IOSAvatarRenderInterop.publishRenderState(
            avatarRenderState = avatarRenderState,
            avatarScale = avatarScale,
            avatarOffset = avatarOffset,
        )
    }

    // UIKitView は Compose の単色背景より前面に合成されるため、iOS の Filament 側でも
    // 同じ背景色をクリア色として描画する。これにより透明レイヤーの合成差で白くなるのを防ぐ。
    // 背景画像を出している間は透明でクリアし、背面の画像を隠さない。
    LaunchedEffect(backgroundMode, isBackgroundImageActive) {
        IOSAvatarRenderInterop.publishBackgroundMode(backgroundMode, isBackgroundImageActive)
    }

    val hostView = remember { IOSAvatarRenderHost.makeHostView() }

    DisposableEffect(hostView) {
        onDispose {
            hostView?.let { IOSAvatarRenderHost.releaseHostView(it) }
        }
    }

    if (hostView == null) {
        // provider 未登録時は renderer を持たないため、layer だけを確保して他の layer の
        // 重ね順を変えないようにする。
        Box(modifier = modifier.fillMaxSize())
    } else {
        UIKitView(
            modifier = modifier.fillMaxSize(),
            factory = { hostView },
        )
    }
}

// AVFoundation preview layer と ARKit preview view を切り替えて保持する UIKit コンテナ。
private class CameraPreviewContainerView : UIView(frame = CGRectZero.readValue()) {
    private var hostedPreviewLayer: AVCaptureVideoPreviewLayer? = null
    private var hostedView: UIView? = null

    // 単色背景を UIKit 側で塗る面。Compose が描く単色は、interop view の矩形ぶんだけ
    // BlendMode.Clear で抜かれる。角丸のガラス面ではその矩形の四隅が背後の UIKit 層まで透けて
    // しまうため、カメラ映像を覆う単色はこの container 自身が持つ。
    private val solidBackgroundView = UIView(frame = CGRectZero.readValue()).apply {
        userInteractionEnabled = false
        backgroundColor = UIColor.colorWithRed(
            red = CameraBackgroundMode.Green.overlayColor.red.toDouble(),
            green = CameraBackgroundMode.Green.overlayColor.green.toDouble(),
            blue = CameraBackgroundMode.Green.overlayColor.blue.toDouble(),
            alpha = 1.0,
        )
        // preview layer は後から sublayer として追加されるため、重ね順を zPosition で固定する。
        layer.zPosition = SOLID_BACKGROUND_Z_POSITION
    }

    // 背景画像を描く面。単色の覆いの上に重ね、映す範囲は layer の contentsRect で切り出す。
    private val backgroundImageView = UIImageView(frame = CGRectZero.readValue()).apply {
        userInteractionEnabled = false
        contentMode = UIViewContentMode.UIViewContentModeScaleToFill
        hidden = true
        layer.zPosition = BACKGROUND_IMAGE_Z_POSITION
    }
    private var backgroundImageAspectRatio = 0f
    private var backgroundImageCrop = BackgroundImageCrop()

    init {
        addSubview(solidBackgroundView)
        addSubview(backgroundImageView)
    }

    // 背景画像と映す範囲を反映する。[image] が null のときは画像の面を隠し、単色の覆いだけにする。
    fun showBackgroundImage(image: UIImage?, crop: BackgroundImageCrop) {
        if (backgroundImageView.image !== image) {
            backgroundImageView.image = image
        }
        backgroundImageCrop = crop
        backgroundImageAspectRatio = image?.size?.useContents { if (height > 0.0) (width / height).toFloat() else 0f } ?: 0f
        backgroundImageView.hidden = image == null
        applyBackgroundImageRegion()
    }

    // 画面の縦横比に合わせた映す範囲を、画像全体を 0〜1 に正規化した矩形として contentsRect へ設定する。
    private fun applyBackgroundImageRegion() {
        val viewAspectRatio = bounds.useContents { if (size.height > 0.0) (size.width / size.height).toFloat() else 0f }
        val region = backgroundImageCrop.visibleRegion(
            imageAspectRatio = backgroundImageAspectRatio,
            viewportAspectRatio = viewAspectRatio,
        )
        backgroundImageView.layer.contentsRect = CGRectMake(
            region.left.toDouble(),
            region.top.toDouble(),
            region.width.toDouble(),
            region.height.toDouble(),
        )
    }

    // 単色で実映像を常に覆う。
    fun showSolidBackground(color: Color) {
        solidBackgroundView.backgroundColor = UIColor.colorWithRed(
            red = color.red.toDouble(),
            green = color.green.toDouble(),
            blue = color.blue.toDouble(),
            alpha = 1.0,
        )
    }

    // AVFoundation のプレビュー層を UIKit ビューへ紐付ける。
    fun bindPreviewLayer(previewLayer: AVCaptureVideoPreviewLayer) {
        var didChangeHostedContent = false
        if (hostedView != null) {
            hostedView?.removeFromSuperview()
            hostedView = null
            didChangeHostedContent = true
        }
        if (hostedPreviewLayer !== previewLayer || previewLayer.superlayer != layer) {
            previewLayer.removeFromSuperlayer()
            layer.addSublayer(previewLayer)
            hostedPreviewLayer = previewLayer
            didChangeHostedContent = true
        }
        if (didChangeHostedContent) {
            setNeedsLayout()
        }
    }

    // ARKit preview 用の UIView をコンテナへ差し込む。
    fun bindHostedView(view: UIView) {
        var didChangeHostedContent = false
        if (hostedPreviewLayer != null) {
            hostedPreviewLayer?.removeFromSuperlayer()
            hostedPreviewLayer = null
            didChangeHostedContent = true
        }
        if (hostedView !== view || view.superview != this) {
            hostedView?.removeFromSuperview()
            view.removeFromSuperview()
            addSubview(view)
            hostedView = view
            didChangeHostedContent = true
        }
        if (didChangeHostedContent) {
            setNeedsLayout()
        }
    }

    // ビューのサイズ変更に合わせてプレビュー層の描画範囲を更新する。
    override fun layoutSubviews() {
        super.layoutSubviews()
        hostedPreviewLayer?.frame = bounds
        hostedView?.setFrame(bounds)
        solidBackgroundView.setFrame(bounds)
        backgroundImageView.setFrame(bounds)
        applyBackgroundImageRegion()
    }
}

// 単色の覆いを preview layer と ARKit view より前面に置くための zPosition。
private const val SOLID_BACKGROUND_Z_POSITION = 1.0

// 背景画像を単色の覆いのさらに前面に置くための zPosition。
private const val BACKGROUND_IMAGE_Z_POSITION = 1.5

// Adapts UIDocumentPicker callbacks into shared file-picker results.
private class IOSDocumentPickerDelegate(
    private val onFilePicked: (FilePickerResult) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {
    // ユーザーが選択したファイル URL を共有形式へ変換して返す。
    override fun documentPicker(
        controller: UIDocumentPickerViewController,
        didPickDocumentsAtURLs: List<*>,
    ) {
        val selectedUrl = didPickDocumentsAtURLs.firstOrNull() as? NSURL
        if (selectedUrl == null) {
            onFilePicked(FilePickerResult.Error(Res.string.file_picker_read_failed))
            return
        }

        onFilePicked(selectedUrl.toFilePickerResult())
    }

    // ドキュメントピッカーのキャンセル結果を呼び出し元へ通知する。
    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        onFilePicked(FilePickerResult.Cancelled)
    }
}

// 現在画面上に表示中の UIViewController をたどって取得する。
internal fun currentPresentedViewController(): UIViewController? {
    var currentViewController = UIApplication.sharedApplication.windows
        .filterIsInstance<UIWindow>()
        .firstOrNull { window -> window.isKeyWindow() }
        ?.rootViewController

    while (currentViewController?.presentedViewController != null) {
        currentViewController = currentViewController.presentedViewController
    }

    return currentViewController
}

// 選択されたファイル URL を読み込み、アバタープレビュー結果へ変換する。
private fun NSURL.toFilePickerResult(): FilePickerResult {
    val fileName = lastPathComponent ?: "selected.glb"
    val didAccessResource = startAccessingSecurityScopedResource()

    return try {
        val data = NSData.create(contentsOfURL = this)
            ?: throw FilePickerException(Res.string.file_picker_read_failed)
        VrmAvatarParser.parse(fileName = fileName, bytes = data.toByteArray()).fold(
            onSuccess = { avatarSelection -> FilePickerResult.Success(avatarSelection) },
            onFailure = { throwable -> throwable.toFilePickerError() },
        )
    } catch (throwable: Throwable) {
        throwable.toFilePickerError()
    } finally {
        if (didAccessResource) {
            stopAccessingSecurityScopedResource()
        }
    }
}

// ファイル読み込み時の例外を UI 表示用のエラー型へ変換する。
private fun Throwable.toFilePickerError(): FilePickerResult.Error {
    val messageRes = when (this) {
        is FilePickerException -> messageRes
        else -> Res.string.vrm_error_read_failed
    }
    return FilePickerResult.Error(messageRes)
}

// Owns the iOS camera session lifecycle and resolves usable lenses for preview startup.
private class IOSCameraSessionManager {
    private val session = AVCaptureSession()
    private val previewLayer = AVCaptureVideoPreviewLayer(session = session)
    private val photoOutput = AVCapturePhotoOutput()
    // Serialize capture-session work off the main thread to avoid UI stalls.
    private val sessionQueue = dispatch_queue_create("com.example.vtubercamera.camera.session", null)
    private var currentInput: AVCaptureDeviceInput? = null
    private var currentCameraControl: AVCaptureDeviceCameraControl? = null
    // main thread からのみ読み書きする。回転の追従はカメラごとに作り直す。
    private var rotationController: CameraRotationController? = null

    init {
        previewLayer.videoGravity = "AVLayerVideoGravityResizeAspectFill"
    }

    // プレビュー層を表示用ビューへ接続する。
    fun bindPreview(to: CameraPreviewContainerView) {
        to.bindPreviewLayer(previewLayer)
    }

    // 指定レンズでカメラ入力を構成し、プレビュー開始結果をコールバックする。
    fun startPreview(
        requestedLensFacing: CameraLensFacing,
        onComplete: (resolvedLens: CameraLensFacing, error: Throwable?) -> Unit,
    ) {
        val resolvedLens = resolveAvailableLens(requested = requestedLensFacing) { lensFacing ->
            cameraDevice(lensFacing.toDevicePosition()) != null
        }
            ?: return onComplete(requestedLensFacing, IllegalStateException("No available camera lens"))
        val device = cameraDevice(resolvedLens.toDevicePosition())
            ?: return onComplete(resolvedLens, IllegalStateException("Resolved camera device is unavailable"))
        val input = AVCaptureDeviceInput.deviceInputWithDevice(device, error = null)
            ?: return onComplete(resolvedLens, IllegalStateException("Failed to create camera input"))

        dispatch_async(sessionQueue) {
            session.beginConfiguration()
            val previousInput = currentInput
            previousInput?.let { session.removeInput(it) }
            if (!session.outputs.contains(photoOutput) && session.canAddOutput(photoOutput)) {
                session.addOutput(photoOutput)
            }
            if (!session.canAddInput(input)) {
                previousInput?.takeIf { session.canAddInput(it) }?.let { restoredInput ->
                    session.addInput(restoredInput)
                    currentInput = restoredInput
                }
                session.commitConfiguration()
                dispatch_async(dispatch_get_main_queue()) {
                    onComplete(resolvedLens, IllegalStateException("Failed to add camera input"))
                }
                return@dispatch_async
            }
            session.addInput(input)
            currentInput = input
            currentCameraControl = AVCaptureDeviceCameraControl(device)
            session.commitConfiguration()

            val started = runCatching {
                if (!session.running) {
                    session.startRunning()
                }
            }

            dispatch_async(dispatch_get_main_queue()) {
                rotationController?.invalidate()
                rotationController = IOSCameraRotationHost.makeRotationController(device, previewLayer)
                started.fold(
                    onSuccess = { onComplete(resolvedLens, null) },
                    onFailure = { onComplete(resolvedLens, it) },
                )
            }
        }
    }

    // 実行中のカメラプレビューを停止する。
    fun stopPreview(onStopped: () -> Unit = {}) {
        dispatch_async(sessionQueue) {
            if (session.running) {
                session.stopRunning()
            }
            dispatch_async(dispatch_get_main_queue()) {
                onStopped()
            }
        }
    }

    fun cameraControl(): CameraControl? {
        return currentCameraControl
    }

    fun photoCapturer(composePhoto: IOSPhotoComposer): IOSPhotoCapturer {
        return AVCapturePhotoOutputCapturer(
            photoOutput = photoOutput,
            composePhoto = composePhoto,
            captureRotationAngle = { rotationController?.captureRotationAngle() },
            dispatchToSessionQueue = { capture ->
                dispatch_async(sessionQueue) {
                    capture()
                }
            },
            isVideoConnectionReady = {
                val connection = photoOutput.connectionWithMediaType(AVMediaTypeVideo)
                session.running && connection?.active == true && connection.enabled
            },
        )
    }
}

private class AVCapturePhotoOutputCapturer(
    private val photoOutput: AVCapturePhotoOutput,
    private val composePhoto: IOSPhotoComposer,
    private val captureRotationAngle: () -> Double?,
    private val dispatchToSessionQueue: ((() -> Unit) -> Unit),
    private val isVideoConnectionReady: () -> Boolean,
) : IOSPhotoCapturer {
    override fun capturePhoto(onComplete: (uri: String?, error: Throwable?) -> Unit) {
        val delegate = IOSPhotoCaptureDelegate(composePhoto) { uri, error ->
            retainedPhotoDelegates.removeAll { it.didComplete }
            onComplete(uri, error)
        }
        retainedPhotoDelegates += delegate
        // 撮影操作と同じ main thread で、シャッターを押した時点の向きを読む。
        val rotationAngle = captureRotationAngle()
        dispatchToSessionQueue {
            // start/stop and lens changes share this queue, so a validated connection cannot be
            // invalidated between this check and capturePhotoWithSettings below.
            if (!isVideoConnectionReady()) {
                retainedPhotoDelegates.remove(delegate)
                onComplete(
                    null,
                    IllegalStateException("Photo capture video connection is not ready"),
                )
                return@dispatchToSessionQueue
            }
            val connection = photoOutput.connectionWithMediaType(AVMediaTypeVideo)
            if (rotationAngle != null && connection?.isVideoRotationAngleSupported(rotationAngle) == true) {
                connection.videoRotationAngle = rotationAngle
            }
            photoOutput.capturePhotoWithSettings(
                settings = AVCapturePhotoSettings.photoSettings(),
                delegate = delegate,
            )
        }
    }

    companion object {
        private val retainedPhotoDelegates = mutableListOf<IOSPhotoCaptureDelegate>()
    }
}

private class IOSPhotoCaptureDelegate(
    private val composePhoto: IOSPhotoComposer,
    private val onComplete: (uri: String?, error: Throwable?) -> Unit,
) : NSObject(), AVCapturePhotoCaptureDelegateProtocol {
    var didComplete: Boolean = false
        private set

    override fun captureOutput(
        output: AVCapturePhotoOutput,
        didFinishProcessingPhoto: AVCapturePhoto,
        error: NSError?,
    ) {
        didComplete = true
        if (error != null) {
            onComplete(null, IllegalStateException(error.localizedDescription))
            return
        }
        val imageData = didFinishProcessingPhoto.fileDataRepresentation()
        if (imageData == null) {
            onComplete(null, IllegalStateException("Captured photo data is unavailable"))
            return
        }

        // UIKit の背景とアバターは AVCapturePhotoOutput に含まれないため、main queue で合成する。
        dispatch_async(dispatch_get_main_queue()) {
            composePhoto(UIImage(data = imageData)) { photo ->
                val compositedData = photo?.let { UIImageJPEGRepresentation(it, 0.95) }
                if (compositedData == null) {
                    onComplete(null, IllegalStateException("Captured photo could not be composited"))
                } else {
                    saveToPhotoLibrary(
                        createAsset = { createPhotoAsset(compositedData) },
                        onComplete = onComplete,
                    )
                }
            }
        }
    }
}

// 写真データから Photos のアセット作成要求を出し、作成されるアセットの識別子を返す。
private fun createPhotoAsset(imageData: NSData): String? {
    val creationRequest = PHAssetCreationRequest.creationRequestForAsset()
    creationRequest.addResourceWithType(
        type = PHAssetResourceTypePhoto,
        data = imageData,
        options = null,
    )
    return creationRequest.placeholderForCreatedAsset?.localIdentifier
}

private class AVCaptureDeviceCameraControl(
    private val device: AVCaptureDevice,
) : CameraControl {
    override fun zoomState(): CameraZoomUiState {
        return CameraZoomUiState(
            currentCameraZoomRatio = device.videoZoomFactor.toFloat(),
            minCameraZoomRatio = device.minAvailableVideoZoomFactor.toFloat(),
            maxCameraZoomRatio = device.maxAvailableVideoZoomFactor.toFloat(),
        )
    }

    override fun setZoomRatio(updatedZoomRatio: Float): CameraZoomUiState? {
        val currentZoomState = zoomState()
        val resolvedZoomRatio = updatedZoomRatio.coerceInZoomRange(
            minZoomRatio = currentZoomState.minCameraZoomRatio,
            maxZoomRatio = currentZoomState.maxCameraZoomRatio,
        )
        return runCatching {
            device.lockForConfiguration(null)
            try {
                device.videoZoomFactor = resolvedZoomRatio.toDouble()
            } finally {
                device.unlockForConfiguration()
            }
            zoomState()
        }.getOrNull()
    }
}

// ARKit の front-camera preview と face tracking をまとめて管理する。
private class IOSFaceTrackingSessionManager {
    private val previewView = ARSCNView(frame = CGRectZero.readValue()).apply {
        backgroundColor = UIColor.blackColor
        scene = SCNScene()
    }
    private val sessionDelegate = IOSFaceTrackingSessionDelegate()

    init {
        // ARSCNView owns display of ARFrame camera images. Receive only anchor updates through
        // its delegate so our tracking code never retains ARFrame instances from ARSession.
        previewView.delegate = sessionDelegate
    }

    // ARKit preview view を表示用コンテナへ接続する。
    fun bindPreview(to: CameraPreviewContainerView) {
        to.bindHostedView(previewView)
    }

    // TrueDepth 対応時に ARKit face tracking を開始する。
    fun startPreview(
        onFaceTrackingFrameChanged: (NormalizedFaceFrame?) -> Unit,
        onComplete: (resolvedLens: CameraLensFacing, error: Throwable?) -> Unit,
    ) {
        startIosFaceTrackingPreview(
            isSupported = ARFaceTrackingConfiguration.isSupported,
            prepareTracking = {
                sessionDelegate.onFaceTrackingFrameChanged = onFaceTrackingFrameChanged
                sessionDelegate.clearTrackedFace()
            },
            runSession = {
                val configuration = ARFaceTrackingConfiguration().apply {
                    setLightEstimationEnabled(true)
                }
                runCatching {
                    previewView.session.runWithConfiguration(configuration)
                }.exceptionOrNull()
            },
            onComplete = onComplete,
        )
    }

    // ARKit face tracking を停止して最新フレームを破棄する。
    fun stopPreview() {
        sessionDelegate.onFaceTrackingFrameChanged = {}
        sessionDelegate.clearTrackedFace()
        previewView.session.pause()
    }

    // AVCapturePhotoOutput は ARKit セッションと併用できないため、ARSCNView の snapshot を
    // 背景とアバターの合成サイズとして使い、通常撮影と同じ経路で Photos へ保存する。
    fun photoCapturer(composePhoto: IOSPhotoComposer): IOSPhotoCapturer {
        return IOSPhotoCapturer { onComplete ->
            dispatch_async(dispatch_get_main_queue()) {
                composePhoto(previewView.snapshot()) { photo ->
                    val imageData = photo?.let { UIImageJPEGRepresentation(it, 0.95) }
                    if (imageData == null) {
                        onComplete(null, IllegalStateException("Face tracking photo could not be composited"))
                    } else {
                        saveToPhotoLibrary(
                            createAsset = { createPhotoAsset(imageData) },
                            onComplete = onComplete,
                        )
                    }
                }
            }
        }
    }
}

@Composable
// iOS 実装のカメラ関連リポジトリ群を生成して Compose に保持する。
actual fun rememberCameraRepositories(
    permissionController: CameraPermissionController,
): CameraRepositories {
    return remember(permissionController) {
        val previewState = kotlinx.coroutines.flow.MutableStateFlow<PreviewState>(PreviewState.Preparing)
        val settingsRepository = IOSCameraSettingsRepository()
        CameraRepositories(
            cameraRepository = IOSCameraRepository(
                hasLens = { lensFacing -> cameraDevice(lensFacing.toDevicePosition()) != null },
                previewState = previewState,
            ),
            permissionRepository = object : PermissionRepository {
                // 現在の iOS カメラ権限状態を共通の PermissionState へ変換する。
                private fun currentPermissionState(): PermissionState {
                    return when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
                        AVAuthorizationStatusAuthorized -> PermissionState.Granted
                        AVAuthorizationStatusNotDetermined -> PermissionState.Unknown
                        else -> PermissionState.Denied
                    }
                }

                // 現在のカメラ権限状態を確認する。
                override suspend fun checkCameraPermission(): PermissionState {
                    return currentPermissionState()
                }

                // カメラ権限要求を実行し、その後の状態を返す。
                override suspend fun requestCameraPermission(): PermissionState {
                    permissionController.requestPermission()
                    return currentPermissionState()
                }
            },
            settingsPlatform = CameraSettingsPlatform(
                settingsRepository = settingsRepository,
                bgmPlayer = IOSBgmPlayer(),
                supportsMicrophoneGain = true,
            ),
        )
    }
}

// iOS で front camera と ARKit が両方使えるときだけ face tracking を有効化する。
private fun CameraLensFacing.shouldUseIosFaceTracking(): Boolean {
    return this == CameraLensFacing.Front && ARFaceTrackingConfiguration.isSupported
}

// 共通のレンズ向きを AVFoundation のデバイス向きへ変換する。
private fun CameraLensFacing.toDevicePosition() = when (this) {
    CameraLensFacing.Front -> AVCaptureDevicePositionFront
    CameraLensFacing.Back -> AVCaptureDevicePositionBack
}

// 指定位置に対応する iOS カメラデバイスを取得する。
// iPhone Duo の front は、この条件で取得すると開閉に合わせて内側と外側を自動で切り替える仮想カメラになる。
private fun cameraDevice(position: platform.AVFoundation.AVCaptureDevicePosition): AVCaptureDevice? {
    return AVCaptureDeviceDiscoverySession.discoverySessionWithDeviceTypes(
        deviceTypes = listOf(
            AVCaptureDeviceTypeBuiltInWideAngleCamera,
            AVCaptureDeviceTypeBuiltInUltraWideCamera,
        ),
        mediaType = AVMediaTypeVideo,
        position = position,
    )
        .devices
        .filterIsInstance<AVCaptureDevice>()
        .firstOrNull()
}

// ARSCNView delegate から shared face-tracking frame へ変換して Compose 側へ流す。
private class IOSFaceTrackingSessionDelegate : NSObject(), ARSCNViewDelegateProtocol {
    var onFaceTrackingFrameChanged: (NormalizedFaceFrame?) -> Unit = {}
    private val delegateCore = IOSFaceTrackingDelegateCore<ARFaceAnchor>(
        firstFaceAnchor = { anchors -> anchors.firstNotNullOfOrNull { it as? ARFaceAnchor } },
        convertFaceAnchor = { anchor, trackingConfidence, previousFrame ->
            anchor.toNormalizedFaceFrame(
                trackingConfidence = trackingConfidence,
                previousFrame = previousFrame,
            )
        },
        currentTimeSeconds = { platform.QuartzCore.CACurrentMediaTime() },
        onFaceTrackingFrameChanged = { frame ->
            dispatch_async(dispatch_get_main_queue()) {
                onFaceTrackingFrameChanged(frame)
            }
        },
    )

    // 追加された face anchor を shared frame として通知する。
    @ObjCSignatureOverride
    override fun renderer(
        renderer: SCNSceneRendererProtocol,
        didAddNode: SCNNode,
        forAnchor: platform.ARKit.ARAnchor,
    ) {
        delegateCore.didAddAnchors(listOf(forAnchor))
    }

    // 継続中の face anchor 更新を shared frame として通知する。
    @ObjCSignatureOverride
    override fun renderer(
        renderer: SCNSceneRendererProtocol,
        didUpdateNode: SCNNode,
        forAnchor: platform.ARKit.ARAnchor,
    ) {
        delegateCore.didUpdateAnchors(listOf(forAnchor))
    }

    // face anchor が消えたときに tracking state を初期化する。
    @ObjCSignatureOverride
    override fun renderer(
        renderer: SCNSceneRendererProtocol,
        didRemoveNode: SCNNode,
        forAnchor: platform.ARKit.ARAnchor,
    ) {
        delegateCore.didRemoveAnchors(listOf(forAnchor))
    }

    // ARKit tracking が不安定になったときは shared face state を破棄する。
    override fun session(session: ARSession, cameraDidChangeTrackingState: platform.ARKit.ARCamera) {
        val trackingState = when (cameraDidChangeTrackingState.trackingState) {
            ARTrackingState.ARTrackingStateNormal -> IOSFaceTrackingState.Normal
            ARTrackingState.ARTrackingStateLimited -> IOSFaceTrackingState.Limited
            else -> IOSFaceTrackingState.Unavailable
        }
        delegateCore.didChangeTrackingState(trackingState)
    }

    // セッション失敗時に tracking state を破棄する。
    override fun session(session: ARSession, didFailWithError: NSError) {
        delegateCore.didFailOrInterrupt()
    }

    // セッション中断時に tracking state を破棄する。
    override fun sessionWasInterrupted(session: ARSession) {
        delegateCore.didFailOrInterrupt()
    }

    // 中断復帰後に古い tracking state を持ち越さないよう初期化する。
    override fun sessionInterruptionEnded(session: ARSession) {
        delegateCore.didFailOrInterrupt()
    }

    // 保持中の前回フレームを破棄する。
    fun clearTrackedFace(resetTrackingConfidence: Boolean = true) {
        delegateCore.clearTrackedFace(resetTrackingConfidence = resetTrackingConfidence)
    }
}

// ARKit face anchor を shared face-tracking frame へ変換する。
private fun ARFaceAnchor.toNormalizedFaceFrame(
    trackingConfidence: Float,
    previousFrame: NormalizedFaceFrame?,
): NormalizedFaceFrame {
    val blendShapes = blendShapes
    val pose = transform.toHeadPoseDegrees()
    return pose.toNormalizedFaceFrame(
        timestampMillis = currentMonotonicTimestampMillis(),
        trackingConfidence = trackingConfidence,
        blendShapes = IOSFaceTrackingBlendShapeValues(
            leftEyeBlink = blendShapes.floatValue(ARBlendShapeLocationEyeBlinkLeft),
            rightEyeBlink = blendShapes.floatValue(ARBlendShapeLocationEyeBlinkRight),
            jawOpen = blendShapes.floatValue(ARBlendShapeLocationJawOpen),
            smileLeft = blendShapes.floatValue(ARBlendShapeLocationMouthSmileLeft),
            smileRight = blendShapes.floatValue(ARBlendShapeLocationMouthSmileRight),
        ),
        previousFrame = previousFrame,
    )
}

// ARKit の blendShapes map から 0..1 の値を安全に読み出す。
private fun Map<Any?, *>.floatValue(key: Any?): Float {
    val number = this[key] as? NSNumber ?: return 0f
    return number.floatValue.coerceIn(0f, 1f)
}

// ARSession.currentFrame を参照すると ARFrame を保持しやすいため、delegate では単調時刻だけを使う。
private fun currentMonotonicTimestampMillis(): Long {
    return (platform.QuartzCore.CACurrentMediaTime() * 1000.0).toLong()
}
