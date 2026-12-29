#!/usr/bin/env python3
"""Update the auto-generated README status block from the current repo state."""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
README_PATH = ROOT / "README.md"
BEGIN_MARKER = "<!-- BEGIN AUTO-GENERATED README STATUS -->"
END_MARKER = "<!-- END AUTO-GENERATED README STATUS -->"
COMMON_DIR = "composeApp/src/commonMain/kotlin/com/example/vtubercamera_kmp_ver"
ANDROID_DIR = "composeApp/src/androidMain/kotlin/com/example/vtubercamera_kmp_ver"
IOS_DIR = "composeApp/src/iosMain/kotlin/com/example/vtubercamera_kmp_ver"
SETTINGS_ITEM = "設定ダイアログ（BGM の選択・音量・録画連動再生、背景画像と映す範囲、雑音抑制）"
SYSTEM_THEME_ITEM = "OS の設定に追従するライト / ダークテーマ"
PHOTO_COMPOSITE_NOTE = "（カメラ映像は写さず、背景とアバターを合成）"


def read_text(relative_path: str) -> str:
    path = ROOT / relative_path
    if not path.exists():
        return ""
    return path.read_text(encoding="utf-8")


def all_in(text: str, needles: tuple[str, ...]) -> bool:
    return all(needle in text for needle in needles)


def build_section(title: str, items: list[str], blank_after_indexes: tuple[int, ...] = ()) -> list[str]:
    lines = [title, ""]
    for index, item in enumerate(items):
        lines.append(f"- {item}")
        if index in blank_after_indexes:
            lines.append("")
    lines.append("")
    return lines


ANDROID_RELEASE_BUILD_LINES = [
    "### Android リリースビルド（Google Play）",
    "",
    "Google Play Console へアップロードする場合は、署名済み Android App Bundle（AAB）を作成します。Release variant は常に利用できますが、アップロード可能な成果物にするには、初回リリース時に作成した upload key を使って署名してください。debug keystore は使用しません。ローカルではルートの `release-signing.properties` に署名設定を保存できます。このファイルと指定した keystore は Git 管理対象外です。Mac でビルドするときは両方を安全にコピーしてください。CI では同じ値を Secret または環境変数に設定します。",
    "",
    "```shell",
    "export RELEASE_STORE_FILE=/secure/path/vtubercamera-upload-key.p12",
    "export RELEASE_STORE_PASSWORD='keystore のパスワード'",
    "export RELEASE_KEY_ALIAS='vtubercamera-upload'",
    "export RELEASE_KEY_PASSWORD='鍵のパスワード'",
    "./gradlew :composeApp:bundleRelease",
    "```",
    "",
    "生成物は `composeApp/build/outputs/bundle/release/composeApp-release.aab` です。keystore と `release-signing.properties` は安全な場所にバックアップし、すべてのリリースで同じ upload key を使用してください。ローカルで署名情報を設定せずにビルドした場合も release variant は作成されますが、成果物は未署名のため Play Console にはアップロードできません。",
]


def render_generated_block() -> str:
    build_gradle = read_text("composeApp/build.gradle.kts")
    versions = read_text("gradle/libs.versions.toml")
    manifest = read_text("composeApp/src/androidMain/AndroidManifest.xml")
    android_preview = read_text("composeApp/src/androidMain/kotlin/com/example/vtubercamera_kmp_ver/camera/AndroidCameraPreview.kt")
    android_avatar_host = read_text("composeApp/src/androidMain/kotlin/com/example/vtubercamera_kmp_ver/avatar/render/AndroidFilamentAvatarHost.kt")
    android_avatar_runtime_controller = read_text("composeApp/src/androidMain/kotlin/com/example/vtubercamera_kmp_ver/avatar/render/AndroidAvatarRuntimeController.kt")
    ios_preview = read_text("composeApp/src/iosMain/kotlin/com/example/vtubercamera_kmp_ver/camera/IOSCameraPreview.kt")
    ios_avatar_interop = read_text("composeApp/src/iosMain/kotlin/com/example/vtubercamera_kmp_ver/camera/IOSAvatarRenderInterop.kt")
    camera_screen = read_text("composeApp/src/commonMain/kotlin/com/example/vtubercamera_kmp_ver/camera/CameraScreen.kt")
    camera_view_model = read_text("composeApp/src/commonMain/kotlin/com/example/vtubercamera_kmp_ver/camera/CameraViewModel.kt")
    camera_session_controller = read_text(
        "composeApp/src/commonMain/kotlin/com/example/vtubercamera_kmp_ver/camera/session/CameraSessionController.kt",
    )
    camera_zoom_controller = read_text(
        "composeApp/src/commonMain/kotlin/com/example/vtubercamera_kmp_ver/camera/zoom/CameraZoomController.kt",
    )
    face_tracking_presenter = read_text(
        "composeApp/src/commonMain/kotlin/com/example/vtubercamera_kmp_ver/camera/facetracking/FaceTrackingPresenter.kt",
    )
    camera_shared_definitions = read_text(
        "composeApp/src/commonMain/kotlin/com/example/vtubercamera_kmp_ver/camera/CameraSharedDefinitions.kt",
    )
    # Aggregate of the per-domain camera modules so feature-detection patterns survive the
    # responsibility split introduced by issue #149.
    camera_module = (
        camera_view_model
        + camera_session_controller
        + camera_zoom_controller
        + face_tracking_presenter
        + camera_shared_definitions
    )
    vrm_avatar_parser = read_text("composeApp/src/commonMain/kotlin/com/example/vtubercamera_kmp_ver/camera/VrmAvatarParser.kt")
    vrm_runtime_descriptor = read_text("composeApp/src/commonMain/kotlin/com/example/vtubercamera_kmp_ver/avatar/vrm/VrmRuntimeAssetDescriptor.kt")
    app_theme = read_text(f"{COMMON_DIR}/theme/AppTheme.kt")
    background_mode = read_text(f"{COMMON_DIR}/camera/background/CameraBackgroundMode.kt")
    camera_settings = read_text(f"{COMMON_DIR}/camera/settings/CameraSettings.kt")
    camera_ui_state = read_text(f"{COMMON_DIR}/camera/CameraUiState.kt")
    pose_solver = read_text(f"{COMMON_DIR}/avatar/pose/AvatarPoseSolver.kt")
    android_repository = read_text(f"{ANDROID_DIR}/camera/AndroidCameraRepository.kt")
    ios_repository = read_text(f"{IOS_DIR}/camera/IOSCameraRepository.kt")
    ios_sink = read_text(f"{IOS_DIR}/camera/AvatarRenderSink.kt")
    ios_render_host = read_text(f"{IOS_DIR}/camera/IOSAvatarRenderHost.kt")
    ios_filament_bridge = read_text("iosApp/iosApp/VTCFilamentRendererBridge.mm")
    ios_filament_setup = read_text("scripts/setup_filament_ios.sh")
    content_view = read_text("iosApp/iosApp/ContentView.swift")
    android_ci_workflow = read_text(".github/workflows/android-ci.yml")
    ios_ci_workflow = read_text(".github/workflows/ios-ci.yml")
    readme_sync_workflow = read_text(".github/workflows/readme-sync.yml")
    spec_sync_workflow = read_text(".github/workflows/spec-sync.yml")

    camera_image_hidden = "hidesCameraImage" in background_mode and "get() = true" in background_mode
    recorded_layers = "背景とアバター" if camera_image_hidden else "カメラ映像とアバター"
    has_background_presets = "fun onToggleBackgroundMode" in camera_view_model
    has_ui_hidden_mode = "fun onHideUi" in camera_view_model
    has_settings_dialog = "CameraSettingsDialog(" in camera_screen
    has_lens_toggle = "onToggleLensFacing" in camera_view_model
    has_pinch_toggle = "onTogglePinchTarget" in camera_view_model
    # With no toggle, the pinch target follows whether an avatar is selected.
    pinch_follows_avatar = not has_pinch_toggle and "effectivePinchTarget" in camera_ui_state
    zoom_suffix = "（アバター未選択時）" if pinch_follows_avatar else ""
    follows_system_theme = "isSystemInDarkTheme()" in app_theme
    ios_applies_avatar_pose = all_in(ios_filament_bridge, ("applyHeadPose", "applyExpressions", "setMorphWeights"))
    background_items = []
    if has_background_presets:
        background_items.append("背景プリセット（黒 / 白 / 緑 / 青）の切り替え")
    if has_ui_hidden_mode:
        background_items.append("操作 UI を隠す UI 非表示モード")

    android_items: list[str] = []
    if "android.permission.CAMERA" in manifest and "ActivityResultContracts.RequestPermission" in android_preview:
        android_items.append("カメラ権限確認と権限リクエスト")
    if all_in(
        build_gradle,
        (
            "libs.androidx.camera.core",
            "libs.androidx.camera.camera2",
            "libs.androidx.camera.lifecycle",
            "libs.androidx.camera.view",
        ),
    ) and all_in(android_preview, ("ProcessCameraProvider", "PreviewView")):
        android_items.append(
            "CameraX によるカメラ映像の取得（映像は画面に出さず、背景で覆う）"
            if camera_image_hidden
            else "CameraX によるリアルタイムプレビュー"
        )
    android_items.extend(background_items)
    if has_settings_dialog:
        android_items.append(SETTINGS_ITEM)
    if has_lens_toggle and "toCameraSelector()" in android_repository:
        android_items.append("フロント / バックカメラ切り替え")
    if all_in(camera_module, ("observeZoomState", "setZoomRatio")) and "onPlatformZoomStateChanged" in android_preview:
        android_items.append(f"ピンチ操作によるカメラズーム制御とズーム倍率表示{zoom_suffix}")
    if "avatarScale" in android_avatar_host and "AvatarScaleController" in camera_view_model:
        scale_note = "アバター選択後はピンチがこの操作になる" if pinch_follows_avatar else "カメラズームとの切り替え式"
        android_items.append(f"ピンチ操作によるアバター表示倍率調整（{scale_note}）")
    if "avatarOffset" in android_avatar_host and "AvatarPositionController" in camera_view_model:
        android_items.append("ドラッグ操作によるアバター表示位置の移動")
    if "ActivityResultContracts.OpenDocument" in android_preview:
        android_items.append("OpenDocument による VRM / GLB ファイル選択")
    if "libs.mlkit.face.detection" in build_gradle and "AndroidFaceTrackingAnalyzer" in android_preview:
        android_items.append("ML Kit Face Detection による face tracking 解析と共有 state 反映")
    if "FaceToAvatarMapper" in camera_module:
        android_items.append("face tracking 結果をアバター表情・ボーン状態へマッピング")
    if all_in(build_gradle, ("libs.filament.android", "libs.gltfio.android")) and "VrmAvatarParser.parse" in android_preview and all_in(
        android_avatar_host,
        ("AndroidFilamentAvatarRenderer", "avatarSelection", "avatarRenderState"),
    ):
        android_items.append("Filament / gltfio による VRM avatar 表示基盤")
    if all_in(android_avatar_runtime_controller, ("VrmMorphBindingResolver", "setMorphWeights")):
        android_items.append("VRM morph target への表情 weight 反映")
    if all_in(read_text("composeApp/src/androidMain/kotlin/com/example/vtubercamera_kmp_ver/camera/AndroidPhotoOutput.kt"), ("MediaStore.Images.Media", "ImageCapture.OutputFileOptions")):
        composite = PHOTO_COMPOSITE_NOTE if "PhotoCaptureBackground" in android_repository else ""
        android_items.append(f"CameraX `ImageCapture` による写真撮影{composite}と MediaStore（ギャラリー）への保存")
    if all_in(read_text("composeApp/src/androidMain/kotlin/com/example/vtubercamera_kmp_ver/camera/AndroidScreenVideoRecorder.kt"), ("PixelCopy", "MediaRecorder", "MediaStore.Video.Media")):
        android_items.append(f"画面（{recorded_layers}の合成）の音声つき録画と MediaStore（ギャラリー）への保存")
    if "fun CameraScreen(" in camera_screen:
        android_items.append("Compose Multiplatform ベースのカメラ画面")
    if follows_system_theme:
        android_items.append(SYSTEM_THEME_ITEM)

    ios_items: list[str] = []
    if "MainViewControllerKt.MainViewController()" in content_view and "AVCaptureVideoPreviewLayer" in ios_preview:
        ios_items.append(
            "Compose Multiplatform host + AVFoundation によるカメラ映像の取得（映像は画面に出さず、背景で覆う）"
            if camera_image_hidden
            else "Compose Multiplatform host + AVFoundation によるネイティブカメラプレビュー"
        )
    ios_items.extend(background_items)
    if all_in(
        ios_preview,
        (
            "ARFaceTrackingConfiguration",
            "ARSCNView",
            "shouldUseIosFaceTracking",
        ),
    ):
        ios_items.append("TrueDepth 対応デバイスの前面カメラで ARKit face tracking")
    if "requestAccessForMediaType" in ios_preview:
        ios_items.append("カメラ権限確認と権限リクエスト")
    if has_settings_dialog:
        ios_items.append(SETTINGS_ITEM)
    if has_lens_toggle and "requestedLensFacing" in ios_preview:
        ios_items.append("フロント / バックカメラ切り替え")
    if all_in(ios_preview, ("videoZoomFactor", "setZoomRatio")):
        ios_items.append(f"ピンチ操作によるカメラズーム制御とズーム倍率表示{zoom_suffix}")
    if "UIDocumentPickerViewController" in ios_preview:
        ios_items.append("`UIDocumentPickerViewController` による VRM / GLB ファイル選択")
    if "IOSAvatarRenderHost" in ios_render_host:
        ios_items.append("Filament renderer host view を Compose のアバターレイヤーへ提供（`IOSAvatarRenderHost`）")
    if "avatarRenderState" in ios_avatar_interop:
        ios_items.append("avatar render state を Filament ブリッジへ伝達")
    if ios_applies_avatar_pose:
        ios_items.append("Filament による VRM avatar の表示と、head pose / 表情 morph の適用")
    if "val avatarScale" in ios_sink:
        ios_items.append("ピンチ操作によるアバター表示倍率を native renderer bridge へ伝達")
    if "val avatarOffsetX" in ios_sink:
        ios_items.append("ドラッグ操作によるアバター表示位置を native renderer bridge へ伝達")
    if all_in(ios_preview, ("AVCapturePhotoOutput", "saveToPhotoLibrary")):
        capture = "`AVCapturePhotoOutput` / ARKit snapshot" if "snapshot" in ios_preview else "`AVCapturePhotoOutput`"
        composite = PHOTO_COMPOSITE_NOTE if "PhotoCaptureBackground" in ios_repository else ""
        ios_items.append(f"{capture} による写真撮影{composite}と Photos（ギャラリー）への保存")
    if all_in(read_text("composeApp/src/iosMain/kotlin/com/example/vtubercamera_kmp_ver/camera/IOSScreenVideoRecorder.kt"), ("RPScreenRecorder", "saveToPhotoLibrary")):
        ios_items.append(f"ReplayKit による画面（{recorded_layers}の合成）の音声つき録画と Photos（ギャラリー）への保存")
    if follows_system_theme:
        ios_items.append(SYSTEM_THEME_ITEM)

    shared_items: list[str] = []
    if "fun CameraRoute(" in camera_screen:
        shared_items.append("Compose Multiplatform のアプリ入口")
    if "fun CameraScreen(" in camera_screen:
        shared_items.append("カメラ画面の基本 UI")
    if "class CameraViewModel" in camera_view_model:
        shared_items.append("`CameraViewModel` による画面状態管理（権限・プレビュー・ズーム・アバター状態）")
    if "lensFacing" in camera_module:
        settings_note = "と、設定 (`CameraSettings`) の保持・永続化" if "class CameraSettings" in camera_settings else ""
        shared_items.append(f"レンズ向き状態 (`Back` / `Front`) {settings_note}")
    if all_in(camera_module, ("zoomUiState", "onCameraZoomChanged")):
        shared_items.append("ズーム状態 (`CameraZoomUiState`) と zoom ratio の更新")
    if all_in(camera_view_model, ("onAvatarScaleChanged", "PinchGestureController")):
        shared_items.append(
            "アバター表示倍率 (`AvatarScaleUiState`) とピンチ操作対象 (`PinchGestureTarget`) の管理",
        )
    if "onAvatarDragged" in camera_view_model:
        shared_items.append("アバター表示位置 (`AvatarPositionUiState`) のドラッグ操作による管理")
    if all_in(camera_module, ("FaceTrackingPresenter", "FaceToAvatarMapper")):
        shared_items.append("face tracking の共有モデルと avatar 反映 state")
    if all_in(vrm_avatar_parser, ("supportedExtensions", "vrm", "glb")):
        shared_items.append("VRM / GLB バイナリのパースと選択済み avatar metadata 抽出")
    if all_in(vrm_runtime_descriptor, ("VrmRuntimeAssetDescriptor", "humanoidBones", "expressions")):
        shared_items.append("VRM runtime descriptor による humanoid bone / expression / lookAt 情報の保持")
    if all_in(vrm_avatar_parser, ("AvatarAssetStore.store", "AvatarSelectionData")):
        shared_items.append("アバターアセット管理 (`AvatarAssetStore`) と renderer slot への受け渡し")
    android_runtime_controller = read_text(
        "composeApp/src/androidMain/kotlin/com/example/vtubercamera_kmp_ver/avatar/render/AndroidAvatarRuntimeController.kt"
    )
    has_shared_avatar_mapping = all_in(camera_module, ("FaceToAvatarMapper", "AvatarRenderState"))
    if has_shared_avatar_mapping and "AndroidAvatarRuntimeController" in android_runtime_controller:
        shared_items.append("Android で face tracking 結果を avatar renderer の head pose / expression morph に反映する end-to-end 統合")
    if has_shared_avatar_mapping and "IOSAvatarRenderInterop" in ios_avatar_interop:
        shared_items.append("iOS で ARKit face tracking 結果を共有 render state と native bridge へ伝達する統合")
    if "onToggleCaptureMode" in camera_view_model and "onToggleVideoRecording" in camera_view_model:
        shared_items.append("写真 / 動画の撮影モード切り替え (`CameraCaptureMode`) と録画状態 (`VideoRecordingState`) の管理")
    if has_background_presets and has_ui_hidden_mode:
        shared_items.append("背景プリセットと UI 非表示モードの状態管理")
    if "object AvatarPoseSolver" in pose_solver:
        shared_items.append("骨の回転配分を計算する `AvatarPoseSolver`")
    if "camera_error_permission_denied" in camera_module:
        shared_items.append("権限文言のリソース管理")

    not_implemented_items = [
        "撮影した写真 / 動画の削除",
        "フラッシュ制御",
        "ギャラリー閲覧機能",
        "配信向けの出力機能",
    ]
    if not has_lens_toggle:
        not_implemented_items.append("フロント / バックカメラを切り替える操作")
    if pinch_follows_avatar:
        not_implemented_items.append("アバター選択後にカメラズームへ切り替える操作")
    if not ios_applies_avatar_pose:
        not_implemented_items.append("iOS native Filament renderer で選択済み avatar mesh へ head pose / expression morph を適用する実装")

    structure_items = [
        "[composeApp](./composeApp)\n  Kotlin Multiplatform のアプリ本体です。共通 UI と Android 実装を含みます。",
        "[composeApp/src/commonMain](./composeApp/src/commonMain)\n  共有 UI、状態、テーマ、リソース定義を配置しています。",
        "[composeApp/src/androidMain](./composeApp/src/androidMain)\n  Android の CameraX 実装、権限処理、`MainActivity` を配置しています。",
        "[composeApp/src/iosMain](./composeApp/src/iosMain)\n  iOS 向けの KMP エントリポイントを配置しています。AVFoundation preview と ARKit face tracking をここで担います。",
        "[iosApp](./iosApp)\n  Xcode のホストアプリです。`MainViewController` を起動して Compose 画面を表示します。",
        "[docs/KMP_IMPLEMENTATION_SPEC.ja.md](./docs/KMP_IMPLEMENTATION_SPEC.ja.md)\n  KMP 版の実装方針と今後の拡張計画をまとめた仕様書です。",
        "[docs/spec-sync-rules.md](./docs/spec-sync-rules.md)\n  README / 仕様書 / 実装 / CI 設定の同期確認ルールをまとめています。",
        "[scripts/update_readme.py](./scripts/update_readme.py)\n  README の自動生成ステータスブロックを現行実装から更新します。",
        "[scripts/spec_sync_check.py](./scripts/spec_sync_check.py)\n  README と実装仕様のドリフトを report-only で確認します。",
        "[.github/workflows/readme-sync.yml](./.github/workflows/readme-sync.yml)\n  README の自動生成ブロックが更新済みか CI で確認します。",
        "[discord-codex-bot](./discord-codex-bot)\n  Discord から Codex task と Android debug build を実行する補助 Bot です。",
    ]

    common_libraries: list[str] = []
    if "kotlinx-coroutines-core" in versions:
        common_libraries.append("Kotlin Coroutines")
    if "composeMultiplatform" in versions:
        common_libraries.append("Compose Multiplatform")
    if "androidx-lifecycle-viewmodelCompose" in versions:
        common_libraries.append("Lifecycle Compose")
    if "kotlin-test" in versions:
        common_libraries.append("Kotlin Test")
    if "turbine" in versions:
        common_libraries.append("Turbine")
    if "kotlinx-serialization-json" in versions:
        common_libraries.append("kotlinx-serialization-json")

    android_libraries: list[str] = []
    if all_in(
        versions,
        (
            "androidx-camera-core",
            "androidx-camera-camera2",
            "androidx-camera-lifecycle",
            "androidx-camera-view",
        ),
    ):
        android_libraries.append("CameraX (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`)")
    if "androidx-activity-compose" in versions:
        android_libraries.append("Activity Compose")
    if "androidx-exifinterface" in versions:
        android_libraries.append("ExifInterface")
    if "mlkit-face-detection" in versions:
        android_libraries.append("ML Kit Face Detection")
    if all_in(versions, ("filament-android", "filament-utils-android", "gltfio-android")):
        android_libraries.append("Filament (`filament-android`, `filament-utils-android`, `gltfio-android`)")

    ios_libraries: list[str] = []
    if "AVCaptureSession" in ios_preview:
        ios_libraries.append("AVFoundation")
    if "ARFaceTrackingConfiguration" in ios_preview:
        ios_libraries.append("ARKit")
    if "import SwiftUI" in content_view:
        ios_libraries.append("SwiftUI")
    if "import UIKit" in content_view:
        ios_libraries.append("UIKit")

    ci_items = []
    if readme_sync_workflow:
        ci_items.append("README 自動生成ブロックの同期確認")
    if spec_sync_workflow:
        ci_items.append("spec sync の report-only 確認")
    android_steps = [
        label
        for task, label in (("lintDebug", "lint"), ("testDebugUnitTest", "unit test"), ("assembleDebug", "debug build"))
        if task in android_ci_workflow
    ]
    if android_steps:
        ci_items.append(f"Android の {' / '.join(android_steps)}")
    ios_steps = ["build"] if "xcodebuild" in ios_ci_workflow else []
    if "-scheme iosAppTest" in ios_ci_workflow:
        ios_steps.append("unit test")
    if ios_steps:
        ci_items.append(f"iOS simulator の {' / '.join(ios_steps)}")

    filament_setup_lines = []
    if ios_filament_setup:
        filament_setup_lines = [
            "iOS でアバターを Filament で表示するには、clone 後に Filament SDK を取得します（未取得でもビルドは通り、静的なアバタープレビューになります）。",
            "",
            "```shell",
            "scripts/setup_filament_ios.sh",
            "```",
            "",
        ]

    lines = [
        "## 現在の実装状況",
        "",
        *build_section("### Android", android_items),
        *build_section("### iOS", ios_items),
        *build_section("### 共有コードで扱っているもの", shared_items),
        *build_section("### まだ未実装の主な機能", not_implemented_items),
        "## リポジトリ構成",
        "",
        *[f"- {item}" for item in structure_items],
        "",
        "## 採用ライブラリ",
        "",
        "Gradle Version Catalog で主に以下を管理しています。",
        "",
        f"- 共通: {', '.join(common_libraries)}",
        f"- Android: {', '.join(android_libraries)}",
        f"- iOS: {', '.join(ios_libraries)}",
        "",
        "依存関係の詳細は [gradle/libs.versions.toml](./gradle/libs.versions.toml) を参照してください。",
        "",
        "## ビルド方法",
        "",
        "### Android デバッグビルド",
        "",
        "macOS / Linux:",
        "",
        "```shell",
        "./gradlew :composeApp:assembleDebug",
        "```",
        "",
        "Windows:",
        "",
        "```powershell",
        ".\\gradlew.bat :composeApp:assembleDebug",
        "```",
        "",
        *ANDROID_RELEASE_BUILD_LINES,
        "",
        "### README 同期チェック",
        "",
        "```shell",
        "python3 scripts/update_readme.py --check",
        "```",
        "",
        "### Spec 同期レポート",
        "",
        "```shell",
        "python3 scripts/spec_sync_check.py --format markdown",
        "```",
        "",
        "### Android unit test",
        "",
        "```shell",
        "./gradlew :composeApp:testDebugUnitTest",
        "```",
        "",
        "### iOS シミュレータ向けビルド",
        "",
        *filament_setup_lines,
        "Xcode 26 系のツールチェーンで Xcode で [iosApp](./iosApp) を開いて実行するか、ターミナルから次を実行します。",
        "",
        "```shell",
        "xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' build",
        "```",
        "",
        "## CI / Bot",
        "",
        f"- CI では {', '.join(ci_items)} を扱います。",
        "- Dependabot PR は差分サイズと更新種別に応じて自動マージ可否を判定します。",
        "- `discord-codex-bot` は Discord の slash command から Codex task と Android debug build を起動するための補助ツールです。",
        "",
        "## 実装上の補足",
        "",
        "- Android は `composeApp` の Compose UI がそのままアプリ画面として動作します。",
        "- iOS の実カメラ実装は `composeApp/src/iosMain` にあり、`CameraPreviewHost` が AVFoundation preview と ARKit face tracking を担当します。",
        "- `iosApp` は現在も Compose Multiplatform host と Xcode プロジェクトの役割を持ちます。",
        "- Android / iOS とも、選択した VRM / GLB の raw bytes は `AvatarAssetStore` に置き、共有 state には軽量 handle と metadata を保持します。",
        "- Android applicationId は `jtakumi.vtubercamera`、iOS bundle identifier は `io.github.jtakumi.vtubercamera` です。",
    ]
    return "\n".join(lines)


def replace_generated_block(readme: str, generated_block: str) -> str:
    begin_index = readme.find(BEGIN_MARKER)
    end_index = readme.find(END_MARKER)
    if begin_index == -1 or end_index == -1 or end_index < begin_index:
        raise ValueError("README.md is missing the auto-generated block markers.")

    before = readme[: begin_index + len(BEGIN_MARKER)]
    after = readme[end_index:]
    return f"{before}\n\n{generated_block.rstrip()}\n{after}"


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--check",
        action="store_true",
        help="Fail when README.md is not up to date.",
    )
    args = parser.parse_args()

    readme = README_PATH.read_text(encoding="utf-8")
    updated_readme = replace_generated_block(readme, render_generated_block())

    if args.check:
        if updated_readme != readme:
            print("README.md is out of date. Run `python3 scripts/update_readme.py`.", file=sys.stderr)
            return 1
        print("README.md is up to date.")
        return 0

    if updated_readme != readme:
        README_PATH.write_text(updated_readme, encoding="utf-8")
        print("Updated README.md")
    else:
        print("README.md already up to date.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
