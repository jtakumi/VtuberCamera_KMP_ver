# KMP 実装仕様（現状同期版）

最終同期日: 2026-05-15

この文書は `README.md` と実装コードを基準に、KMP camera MVP の「現時点で実装済み」と「計画中」を分離して記述します。

## 1. 現在の確定実装（2026-05-15 時点）

### 1.1 共通 (`composeApp/src/commonMain`)

- Compose Multiplatform ベースの camera 画面構成 (`CameraRoute` / `CameraScreen`)
- `CameraViewModel` による権限・プレビュー状態・レンズ向き・ズーム・アバター状態・設定の一元管理
- face tracking の共有モデル (`NormalizedFaceFrame`)
- ズーム状態管理 (`CameraZoomUiState`) と zoom ratio 更新 API
- アバター表示倍率管理 (`AvatarScaleUiState` / `AvatarScaleController`) とピンチ操作対象の切り替え (`PinchGestureTarget` / `PinchGestureController`)
- アバター表示位置管理 (`AvatarPositionUiState` / `AvatarPositionController`)。ドラッグ量を画面の幅・高さに対する割合 (`AvatarOffset`) で保持する
- ファイルピッカー結果を反映する avatar preview UI。操作バーのアバター選択ボタンは人型アイコン (`ic_avatar_picker`) で表す
- 操作 UI を隠す UI 非表示モード (`CameraUiVisibilityUiState` / `CameraUiVisibilityController`)。ON の間は上部バーと操作バーを composition から外し、全画面のピンチ検出レイヤーに足したタップ検出で再表示する
- GLB / VRM バイナリのパース (`VrmExtensionParser` / `VrmAvatarParser`)
- VRM モーフターゲット・エクスプレッション定義の正規化 (`VrmSpecNormalizer` / `VrmExpressionMap`)
- face tracking → アバター表情・ボーン状態へのマッピング (`FaceToAvatarMapper` / `AvatarMotionSmoother`)
- アバターアセット管理 (`AvatarAssetStore`)
- カメラ操作 UI の Liquid Glass 表現 (`LiquidGlassStyle` / `LiquidGlassSurface`)。透過 tint、上端の specular highlight、縁のリムライト、落ち影を重ねた面として上部バーと操作バーを描く
- 背景プリセットの明るさに追従する Liquid Glass の明暗切り替え (`LiquidGlassTone` / `CameraBackgroundMode.overlayGlassTone`)。White プリセットだけ明るいガラス + 暗い前景へ移行し、切り替えは補間してアニメーションする
- OS 製 Liquid Glass への切り替え口 (`isPlatformLiquidGlassAvailable` / `PlatformLiquidGlassBackdrop`)。OS がガラスを提供する場合は面の描画を OS 側へ委ね、提供しない場合は Compose 実装のガラスを描く。角丸は `LiquidGlassCornerStyle` として両方へ渡し、tint は `liquidGlassPlatformTintArgb` で ARGB へ畳んで受け渡す

### 1.2 Android (`composeApp/src/androidMain`)

- CameraX によるリアルタイム camera preview
- カメラ権限確認と permission request
- 設定（BGM・背景画像・雑音抑制）の永続化と、取り込んだメディアの管理
- ピンチ操作によるズーム制御（`setZoomRatio` / ズームインジケーター）
- ピンチ操作によるアバター表示倍率調整（Filament カメラ距離への反映 / カメラズームとの切り替え）
- ドラッグ操作によるアバター表示位置の移動（Filament カメラの平行移動への反映）
- `OpenDocument` を使ったファイル選択
- ML Kit Face Detection を使った face tracking 解析と共有 state への反映
- face tracking 結果をアバター状態へマッピング (`AndroidFaceTrackingToAvatarMapper`)
- Filament renderer による VRM avatar 表示基盤
- 写真撮影（CameraX `ImageCapture`）と MediaStore（`Pictures/VtuberCamera`）への保存
- 画面（カメラ映像とアバターの合成）の録画（`PixelCopy` + `MediaRecorder`、マイク音声つき）と MediaStore（`Movies/VtuberCamera`）への保存

### 1.3 iOS

- 実 camera 実装の中心は `composeApp/src/iosMain` の `IOSCameraPreview`（AVFoundation + UIKitView）
- カメラ権限確認と permission request
- 設定（BGM・背景画像・雑音抑制）の永続化と、取り込んだメディアの管理
- ピンチ操作によるズーム制御
- `UIDocumentPickerViewController` によるファイル選択
- TrueDepth 対応デバイスの前面カメラで ARKit face tracking
- avatar render state を Filament ブリッジへ伝達 (`IOSAvatarRenderInterop` → 型つきの `AvatarRenderSink`（`IOSAvatarRenderSinks` に登録）→ `IOSAvatarRenderBridge.swift`)
- アバター表示倍率を render state 通知へ載せて native へ伝達し、static preview へ適用（Filament renderer への適用は未実装）
- iOS 26 以降で OS 製 Liquid Glass (`UIGlassEffect`) をカメラ操作 UI の背面へ差し込む (`IOSLiquidGlassBackdropHost` / `GlassEffectBackdropViewProvider.swift`)。iOS 26 未満は Compose 実装のガラスへフォールバックする
- 写真撮影（`AVCapturePhotoOutput`）と Photos への保存（add-only 権限）
- 画面（カメラ映像とアバターの合成）の録画（ReplayKit、マイク音声つき）と Photos への保存
- `iosApp` は Compose のホストアプリ（`MainViewController` 起動）
- Android は ML Kit face tracking の正規化結果を共有 `AvatarRenderState` へ変換し、Filament renderer の head bone / expression morph へ適用する。
- iOS は ARKit face tracking の正規化結果を共有 `AvatarRenderState` へ変換し、native bridge へ通知する。

## 2. 未実装 / 計画中（Phase 1 以降）

以下は将来計画であり、現時点では実装済みとして扱わない。

- 撮影した写真 / 動画の削除
- フラッシュ制御
- ギャラリー閲覧機能
- 配信向けの出力機能
- iOS native Filament renderer で選択済み avatar mesh を読み込み、head pose / expression morph を適用する実装

## 3. 共有とプラットフォーム責務の整理

- shared は UI と状態遷移の土台を担当する。
- camera デバイス制御やネイティブ API の接続は platform 実装が担当する。
- 現状は Android / iOS で実装の深さに差があるため、同一実装とは扱わない。
- Liquid Glass は 2 系統を持つ。OS がガラスを提供する iOS 26 以降では、`UIVisualEffectView` + `UIGlassEffect` を interop view として操作 UI の背面へ敷き、背後のぼかしと屈折を OS に任せる。カメラ映像とアバターは platform view として Compose の外で描画されるため、Compose の塗りではぼかせないが、UIKit の view として重ねれば OS 側からは同じ window の背景として扱える。
- OS がガラスを提供しない Android と iOS 26 未満では、Compose だけで近似する。backdrop blur は使わず、透過 tint、上端の specular highlight、縁のリムライト、落ち影の重ねで面を表す。どちらの系統でも前景色は共有の `LiquidGlassStyle` を使うため、文字とアイコンのコントラストは揃う。
- OS 側のガラスは shared から直接は作らない。`UIGlassEffect` を参照すると iOS 26 SDK が必要になるため、`iosApp` が `LiquidGlassBackdropViewProvider` として view を供給し、shared は `UIView` として位置と重ね順だけを決める。Filament renderer host view と同じ構成にしている。
- `FaceTrackingPresenter` は platform から受け取った `NormalizedFaceFrame` を `FaceToAvatarMapper` へ渡し、renderer 用 `AvatarRenderState` を更新する。
- 顔未検出または tracking confidence 低下時は `AvatarRenderState` を `NotTracked` / `Lost` へ遷移させ、前回姿勢から neutral へ平滑に戻す。
- Android renderer は共有 state に Android 向けの軽い gain / emphasis を適用してから、head bone transform と VRM expression morph weights へ反映する。
- iOS renderer bridge は共有 state を `VTCAvatarRenderState` へ変換して native 側へ渡す。`iosApp/Configuration/Filament.xcconfig` の SDK / linker 設定が空のため、native mesh loading / morph application は未実装として扱う。

## 3.1 CameraViewModel の責務分割

`CameraViewModel` は肥大化を避けるため、ドメインごとの controller / presenter へ責務を委譲する薄い coordinator として実装する。`CameraScreen` から見た公開 API は、11 個のコールバックと `uiState: StateFlow<CameraUiState>`、それに毎フレーム変わるアバターの描画状態だけを分けた `avatarRenderState: StateFlow<AvatarRenderState>` の 2 本の状態で、内部はドメインごとに分割している。`avatarRenderState` はアバターの描画レイヤーだけが購読し、顔トラッキングのたびに画面全体が再コンポーズされないようにしている。`CameraRoute` は ViewModel の操作を `CameraScreenActions` にまとめて 1 度だけ作り、`CameraScreen` から下の階層へは 1 つの値として渡す（設定画面の操作は `CameraSettingsActions`）。状態も同じく、`CameraUiState.toCameraScreenState()` で画面が描く値だけを `CameraScreenState`（撮影は `CameraCaptureScreenState`、アバターは `CameraAvatarScreenState`）にまとめて渡す。メッセージバナーは `ui/CameraMessageBanner.kt`、録画の保存中表示は `ui/RecordingSavingOverlay.kt` に分けている。

- **CameraSessionController** (`camera/session`): プレビュー開始 / 再試行と `observePreviewState()` による repository state 同期を担う。依存は `CameraRepository`。
- **CameraPermissionCoordinator** (`camera/permission`): 権限の確認・要求・状態反映を担う。`PermissionChange`（`GrantedEntered` / `GrantedRefreshed` / `DeniedReceived` / `UnknownReceived`）を発行し、`CameraViewModel` が session 側のエフェクトへ wiring する。依存は `PermissionRepository`。
- **CameraZoomController** (`camera/zoom`): ズーム倍率の計算・反映と `observeZoomState()` を担う。依存は `CameraRepository`。
- **FaceTrackingPresenter** (`camera/facetracking`): `NormalizedFaceFrame` から `AvatarRenderState` への変換を担う。`FaceToAvatarMapper` への委譲もここに寄せている。
- **AvatarSelectionController** (`camera/avatar`): ファイル選択結果の反映、`AvatarAssetStore` 上のアセット寿命管理、読み込み失敗時の選択解除を担う。
- **CameraUiVisibilityController** (`camera/uivisibility`): 操作 UI を隠す UI 非表示モードの ON / OFF（`onHideUi` / `onShowUi`）を担う。

`CameraUiState` はこれらに対応する sub-state（`session` / `permission` / `zoom` / `avatarSelection` / `uiVisibility` など）を束ねる composite として再構成している。各 controller は自前の `StateFlow` を持ち、`CameraViewModel` がそれらを `uiState` へ同期合成する。ドメイン横断の唯一の結線点は「権限が Granted へ遷移した際に session のプレビュー開始を起動する」箇所で、`CameraViewModel.applyPermissionChange()` に集約している。

## 4. ドキュメント更新ルール

- present tense（実装済み）を記述する場合は、必ず README と現行コードで確認する。
- 将来計画は「計画中」「未実装」と明示し、実装済みの文脈へ混在させない。
- `composeApp/src/iosMain` と `iosApp` の責務（実装本体 vs ホスト）を混同しない。

## 5. README との差分運用

README は onboarding 向け要約、ここは実装同期向けの詳細基準とする。
README と矛盾が出た場合は、まず現行コードに合わせて README と本仕様書を同時更新する。
