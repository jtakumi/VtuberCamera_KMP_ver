# VtuberCamera_KMP_ver

VTuberCamera の Kotlin Multiplatform 版リポジトリです。Android と iOS を対象に、Compose Multiplatform の共有 camera 画面、platform camera preview、face tracking、VRM / GLB avatar 表示基盤を段階的に統合しています。

現時点では、カメラ権限、カメラ映像を使った face tracking（画面には映像の代わりに背景を表示）、背景プリセット切り替え、UI 非表示モード、写真撮影と録画、設定（BGM・背景画像・雑音抑制）、ピンチズーム、ピンチ操作によるアバター表示倍率調整、VRM / GLB ファイル選択、avatar render state 連携、Liquid Glass 表現のカメラ操作 UI（iOS 26 以降は OS 製 `UIGlassEffect`、それ以外は Compose 実装）、OS の設定に追従するライト / ダークテーマまでを実装しています。

<!-- BEGIN AUTO-GENERATED README STATUS -->

## 現在の実装状況

### Android

- カメラ権限確認と権限リクエスト
- CameraX によるカメラ映像の取得（映像は画面に出さず、背景で覆う）
- 背景プリセット（黒 / 白 / 緑 / 青）の切り替え
- 操作 UI を隠す UI 非表示モード
- 設定ダイアログ（BGM の選択・音量・録画連動再生、背景画像と映す範囲、雑音抑制）
- ピンチ操作によるカメラズーム制御とズーム倍率表示（アバター未選択時）
- ピンチ操作によるアバター表示倍率調整（アバター選択後はピンチがこの操作になる）
- ドラッグ操作によるアバター表示位置の移動
- OpenDocument による VRM / GLB ファイル選択
- ML Kit Face Detection による face tracking 解析と共有 state 反映
- face tracking 結果をアバター表情・ボーン状態へマッピング
- Filament / gltfio による VRM avatar 表示基盤
- VRM morph target への表情 weight 反映
- CameraX `ImageCapture` による写真撮影（カメラ映像は写さず、背景とアバターを合成）と MediaStore（ギャラリー）への保存
- 画面（背景とアバターの合成）の音声つき録画と MediaStore（ギャラリー）への保存
- Compose Multiplatform ベースのカメラ画面
- OS の設定に追従するライト / ダークテーマ

### iOS

- Compose Multiplatform host + AVFoundation によるカメラ映像の取得（映像は画面に出さず、背景で覆う）
- 背景プリセット（黒 / 白 / 緑 / 青）の切り替え
- 操作 UI を隠す UI 非表示モード
- TrueDepth 対応デバイスの前面カメラで ARKit face tracking
- カメラ権限確認と権限リクエスト
- 設定ダイアログ（BGM の選択・音量・録画連動再生、背景画像と映す範囲、雑音抑制）
- ピンチ操作によるカメラズーム制御とズーム倍率表示（アバター未選択時）
- `UIDocumentPickerViewController` による VRM / GLB ファイル選択
- Filament renderer host view を Compose のアバターレイヤーへ提供（`IOSAvatarRenderHost`）
- avatar render state を Filament ブリッジへ伝達
- Filament による VRM avatar の表示と、head pose / 表情 morph の適用
- ピンチ操作によるアバター表示倍率を native renderer bridge へ伝達
- ドラッグ操作によるアバター表示位置を native renderer bridge へ伝達
- `AVCapturePhotoOutput` / ARKit snapshot による写真撮影（カメラ映像は写さず、背景とアバターを合成）と Photos（ギャラリー）への保存
- ReplayKit による画面（背景とアバターの合成）の音声つき録画と Photos（ギャラリー）への保存
- OS の設定に追従するライト / ダークテーマ

### 共有コードで扱っているもの

- Compose Multiplatform のアプリ入口
- カメラ画面の基本 UI
- `CameraViewModel` による画面状態管理（権限・プレビュー・ズーム・アバター状態）
- レンズ向き状態 (`Back` / `Front`) と、設定 (`CameraSettings`) の保持・永続化
- ズーム状態 (`CameraZoomUiState`) と zoom ratio の更新
- アバター表示倍率 (`AvatarScaleUiState`) とピンチ操作対象 (`PinchGestureTarget`) の管理
- アバター表示位置 (`AvatarPositionUiState`) のドラッグ操作による管理
- face tracking の共有モデルと avatar 反映 state
- VRM / GLB バイナリのパースと選択済み avatar metadata 抽出
- VRM runtime descriptor による humanoid bone / expression / lookAt 情報の保持
- アバターアセット管理 (`AvatarAssetStore`) と renderer slot への受け渡し
- Android で face tracking 結果を avatar renderer の head pose / expression morph に反映する end-to-end 統合
- iOS で ARKit face tracking 結果を共有 render state と native bridge へ伝達する統合
- 写真 / 動画の撮影モード切り替え (`CameraCaptureMode`) と録画状態 (`VideoRecordingState`) の管理
- 背景プリセットと UI 非表示モードの状態管理
- 骨の回転配分を計算する `AvatarPoseSolver`
- 権限文言のリソース管理

### まだ未実装の主な機能

- 撮影した写真 / 動画の削除
- フラッシュ制御
- ギャラリー閲覧機能
- 配信向けの出力機能
- フロント / バックカメラを切り替える操作
- アバター選択後にカメラズームへ切り替える操作

## リポジトリ構成

- [composeApp](./composeApp)
  Kotlin Multiplatform のアプリ本体です。共通 UI と Android 実装を含みます。
- [composeApp/src/commonMain](./composeApp/src/commonMain)
  共有 UI、状態、テーマ、リソース定義を配置しています。
- [composeApp/src/androidMain](./composeApp/src/androidMain)
  Android の CameraX 実装、権限処理、`MainActivity` を配置しています。
- [composeApp/src/iosMain](./composeApp/src/iosMain)
  iOS 向けの KMP エントリポイントを配置しています。AVFoundation preview と ARKit face tracking をここで担います。
- [iosApp](./iosApp)
  Xcode のホストアプリです。`MainViewController` を起動して Compose 画面を表示します。
- [docs/KMP_IMPLEMENTATION_SPEC.ja.md](./docs/KMP_IMPLEMENTATION_SPEC.ja.md)
  KMP 版の実装方針と今後の拡張計画をまとめた仕様書です。
- [docs/spec-sync-rules.md](./docs/spec-sync-rules.md)
  README / 仕様書 / 実装 / CI 設定の同期確認ルールをまとめています。
- [scripts/update_readme.py](./scripts/update_readme.py)
  README の自動生成ステータスブロックを現行実装から更新します。
- [scripts/spec_sync_check.py](./scripts/spec_sync_check.py)
  README と実装仕様のドリフトを report-only で確認します。
- [.github/workflows/readme-sync.yml](./.github/workflows/readme-sync.yml)
  README の自動生成ブロックが更新済みか CI で確認します。
- [discord-codex-bot](./discord-codex-bot)
  Discord から Codex task と Android debug build を実行する補助 Bot です。

## 採用ライブラリ

Gradle Version Catalog で主に以下を管理しています。

- 共通: Kotlin Coroutines, Compose Multiplatform, Lifecycle Compose, Kotlin Test, Turbine, kotlinx-serialization-json
- Android: CameraX (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`), Activity Compose, ExifInterface, ML Kit Face Detection, Filament (`filament-android`, `filament-utils-android`, `gltfio-android`)
- iOS: AVFoundation, ARKit, SwiftUI, UIKit

依存関係の詳細は [gradle/libs.versions.toml](./gradle/libs.versions.toml) を参照してください。

## ビルド方法

### Android デバッグビルド

macOS / Linux:

```shell
./gradlew :composeApp:assembleDebug
```

Windows:

```powershell
.\gradlew.bat :composeApp:assembleDebug
```

### Android リリースビルド（Google Play）

Google Play Console へアップロードする場合は、署名済み Android App Bundle（AAB）を作成します。Release variant は常に利用できますが、アップロード可能な成果物にするには、初回リリース時に作成した upload key を使って署名してください。debug keystore は使用しません。ローカルではルートの `release-signing.properties` に署名設定を保存できます。このファイルと指定した keystore は Git 管理対象外です。Mac でビルドするときは両方を安全にコピーしてください。CI では同じ値を Secret または環境変数に設定します。

```shell
export RELEASE_STORE_FILE=/secure/path/vtubercamera-upload-key.p12
export RELEASE_STORE_PASSWORD='keystore のパスワード'
export RELEASE_KEY_ALIAS='vtubercamera-upload'
export RELEASE_KEY_PASSWORD='鍵のパスワード'
./gradlew :composeApp:bundleRelease
```

生成物は `composeApp/build/outputs/bundle/release/composeApp-release.aab` です。keystore と `release-signing.properties` は安全な場所にバックアップし、すべてのリリースで同じ upload key を使用してください。ローカルで署名情報を設定せずにビルドした場合も release variant は作成されますが、成果物は未署名のため Play Console にはアップロードできません。

### README 同期チェック

```shell
python3 scripts/update_readme.py --check
```

### Spec 同期レポート

```shell
python3 scripts/spec_sync_check.py --format markdown
```

### Android unit test

```shell
./gradlew :composeApp:testDebugUnitTest
```

### iOS シミュレータ向けビルド

iOS でアバターを Filament で表示するには、clone 後に Filament SDK を取得します（未取得でもビルドは通り、静的なアバタープレビューになります）。

```shell
scripts/setup_filament_ios.sh
```

Xcode 26 系のツールチェーンで Xcode で [iosApp](./iosApp) を開いて実行するか、ターミナルから次を実行します。

```shell
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' build
```

## CI / Bot

- CI では README 自動生成ブロックの同期確認, spec sync の report-only 確認, Android の lint / unit test / debug build, iOS simulator の build / unit test を扱います。
- Dependabot PR は差分サイズと更新種別に応じて自動マージ可否を判定します。
- `discord-codex-bot` は Discord の slash command から Codex task と Android debug build を起動するための補助ツールです。

## 実装上の補足

- Android は `composeApp` の Compose UI がそのままアプリ画面として動作します。
- iOS の実カメラ実装は `composeApp/src/iosMain` にあり、`CameraPreviewHost` が AVFoundation preview と ARKit face tracking を担当します。
- `iosApp` は現在も Compose Multiplatform host と Xcode プロジェクトの役割を持ちます。
- Android / iOS とも、選択した VRM / GLB の raw bytes は `AvatarAssetStore` に置き、共有 state には軽量 handle と metadata を保持します。
- Android applicationId は `jtakumi.vtubercamera`、iOS bundle identifier は `io.github.jtakumi.vtubercamera` です。
<!-- END AUTO-GENERATED README STATUS -->

## ストア審査提出の自動化（手動実行）

GitHub Actions の手動実行（`workflow_dispatch`）で、App Store / Google Play への審査提出を行います。iOS と Android は別々のワークフローで、既存の iOS CI / Android CI とビルド番号の自動加算には影響しません。

| 対象 | ワークフロー | 指定するもの | 提出先 |
| --- | --- | --- | --- |
| iOS | [ios-review-submit.yml](./.github/workflows/ios-review-submit.yml) | 公開バージョン、ビルド番号 | App Store の審査 |
| Android | [android-review-submit.yml](./.github/workflows/android-review-submit.yml) | versionCode、リリースノート（日本語は必須）、トラック | Google Play の指定トラック |

どちらも `mode` の既定は **`dry-run`（事前確認のみ）** です。`submit` を明示して選んだときだけ実際に提出します。`submit` は `main` ブランチからのみ実行できます（`dry-run` は任意のブランチで実行できます）。実行結果（成功・失敗、対象のバージョン・ビルド番号 / versionCode）は、ジョブのログと Actions の実行結果ページ（ジョブサマリー）に出力されます。

### セットアップ

認証情報は **GitHub Environments の Secrets** に登録します（リポジトリの Settings → Environments）。ワークフローは Secrets を提出スクリプトの実行ステップにだけ渡し、トークンはログ上でマスクされます。

#### iOS（Environment: `app-store-connect`）

App Store Connect の「ユーザとアクセス」→「統合」→「App Store Connect API」で API キーを作成します（ロールは審査提出が可能な `App Manager` 以上）。

| 種類 | 名前 | 値 |
| --- | --- | --- |
| Secret | `ASC_KEY_ID` | キー ID |
| Secret | `ASC_ISSUER_ID` | Issuer ID |
| Secret | `ASC_PRIVATE_KEY` | ダウンロードした `.p8` ファイルの中身（`-----BEGIN PRIVATE KEY-----` から末尾まで） |

#### Android（Environment: `google-play`）

Google Cloud でサービスアカウントを作成して JSON キーを発行し、Play Console の「ユーザーと権限」でそのサービスアカウントを招待します（対象アプリへの、リリース管理の権限が必要です。本番トラックを使う場合は本番へのリリース権限も付与してください）。

| 種類 | 名前 | 値 |
| --- | --- | --- |
| Secret | `PLAY_SERVICE_ACCOUNT_JSON` | サービスアカウントの JSON キーの中身 |
| Variable | `PLAY_PRODUCTION_SUBMISSION_ENABLED` | 本番アクセスの承認後に `true` を設定（それまでは未設定のまま） |

#### Environment の保護設定（推奨）

- **Deployment branches** を `main` のみに制限すると、任意のブランチのコードに Secrets が渡りません。ワークフローの動作を `main` へのマージ前に確認したい間だけ、一時的にそのブランチを許可してください。
- **Required reviewers** を設定すると、実行前に承認が必要になります（`dry-run` も承認待ちになります）。

### iOS: 審査に提出する

1. Xcode / CI でビルドを App Store Connect にアップロードし、処理（Processing）が終わるのを待ちます。
2. App Store Connect で、提出するバージョンを**事前に作成**し、掲載情報・スクリーンショット・プライバシー情報を入力しておきます（スクリプトはバージョンを作成せず、これらを変更しません）。
3. Actions の「iOS Review Submission」を実行します。まず `mode = dry-run` で `version`（例 `1.0`）と `build_number`（例 `13`）を指定して確認し、問題なければ `mode = submit` で同じ値を指定して実行します。

`submit` では、指定したバージョンの「公開方法を手動」に設定し、指定したビルドを紐づけて審査に提出します。**審査に通過しても自動では公開されません。** App Store Connect で手動で公開してください。最新ビルドは自動選択せず、指定したビルドが無い（未処理・期限切れ含む）場合は失敗します。すでに審査中・処理中の提出がある場合は、何も変更せずに失敗します。

### Android: 指定トラックに提出する

1. 署名済み AAB（[Android リリースビルド](#android-リリースビルドgoogle-play)）を Play Console にアップロードします。このワークフローは AAB のアップロードは行わず、指定した `version_code` の AAB が登録済みであることを確認します。
2. Actions の「Android Review Submission」を実行します。`track` の既定は `internal`（内部テスト）です。`alpha`（クローズドテスト）や `beta`（オープンテスト）も選べます。`release_notes_ja` は必須です。英語・韓国語・中国語（簡体字、台湾、香港）の `release_notes_en` / `_ko` / `_zh_cn` / `_zh_tw` / `_zh_hk` は任意で、空欄の言語は送りません。どれも 1 言語 500 文字以内で、改行は `\n` と入力します。追加の言語は、Play Console のストアの掲載情報にその言語があることを確認してから入力してください（掲載情報にない言語を送った場合の扱いは、公式ドキュメントに記載がありません）。まず `mode = dry-run` で確認し、問題なければ `submit` で実行します。
3. `dry-run` では、編集（edit）を作成してリリース内容を検証し、commit せずに破棄します。

トラックの更新は、そのトラックのリリースを置き換えます。そのため、段階的公開中・停止中のリリースや、別の下書きリリースがあるトラックには、上書きせずに失敗します。commit では `changesInReviewBehavior=ERROR_IF_IN_REVIEW` を常に指定するため、**審査中の変更がある場合はキャンセルせずに失敗します**（Play の API は審査状態の取得手段を持たないため、この確認は `submit` の commit 時に行われ、`dry-run` では検出できません）。

#### 本番トラックの有効化

`track = production` は、Google Play の本番アクセス承認後に Environment `google-play` の Variable `PLAY_PRODUCTION_SUBMISSION_ENABLED` を `true` にするまで、`dry-run` も含めて拒否されます。有効化する前に、テストトラックで `dry-run` → `submit` の流れを一通り確認してください。

### ローカルでのテスト

ストア API はモックに差し替えてテストしており、実際の提出や公開は行いません。

```shell
python3 -m pip install -r scripts/requirements-store-review.txt
python3 -m unittest discover -s scripts/tests -t scripts
```

## Dependabot 運用ポリシー

- Dependabot の Pull Request では GitHub Actions で Android / iOS ビルドを自動実行します。
- 自動マージ対象は `patch` / `minor` 相当の更新で、かつ差分が `10` ファイル以内・追加削除合計 `300` 行以内のものに限定します。
- `major` 更新や大きな差分の更新は `manual-review-required` ラベルを付け、人間の確認を必須にします。

## 今後の整理候補

- 撮影した写真 / 動画の削除、フラッシュ、ギャラリー閲覧機能を段階的に追加する
- 配信向けの出力機能を設計する
