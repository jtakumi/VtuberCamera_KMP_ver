# VtuberCamera_KMP_ver の既存経路

この構成を検出した場合にだけ使う。実行時は README と対象ファイルを読み直す。番号や秘密情報を固定しない。

| 対象 | 設定と経路 |
| --- | --- |
| Android ID / 番号 | `composeApp/build.gradle.kts` の applicationId（作成時点は `jtakumi.vtubercamera`）、versionCode、versionName |
| Android AAB | `./gradlew :composeApp:bundleRelease` → `composeApp/build/outputs/bundle/release/composeApp-release.aab` |
| Android 署名 | `release-signing.properties` または `RELEASE_STORE_FILE` / `RELEASE_STORE_PASSWORD` / `RELEASE_KEY_ALIAS` / `RELEASE_KEY_PASSWORD`。値を表示しない |
| iOS ID / 番号 | `iosApp/Configuration/Config.xcconfig` の PRODUCT_BUNDLE_IDENTIFIER（作成時点は `io.github.jtakumi.vtubercamera`）、CURRENT_PROJECT_VERSION、MARKETING_VERSION |
| Xcode | project `iosApp/iosApp.xcodeproj`、scheme `iosApp` |
| iOS 前提 | `iosApp/ci_scripts/ci_post_clone.sh`、`scripts/setup_filament_ios.sh`、Gradle JVM 設定、Xcode 配布設定を確認 |

`saveReleaseBundleWithDate` は元 AAB をリネームするので、使う場合はログに出た実際のパスを使用する。

`.github/workflows/increment-android-version-code.yml` は両 OS の番号を上げる PR を作成する。Android 専用と判断しない。PR が未マージなら番号は現在のソースに未反映。二重加算を避ける。

`.github/workflows/ios-ci.yml` は simulator、`android-ci.yml` は debug の検証で、ストアアップロード経路ではない。Xcode Cloud 等の設定や実行結果から配布経路を確認する。

## 既存の審査提出

以下はアップロード済み成果物を扱い、バイナリーをアップロードしない。審査提出も依頼された場合に利用する。Actions の submit は `main` 限定。同じ対象番号でまず dry-run を実行し、成功後に許可された submit を実行する。

- iOS: `.github/workflows/ios-review-submit.yml` / `scripts/submit_app_store_review.py`。入力は `version`、`build_number`、`mode`。対象バージョンを事前作成し、Processing を完了させる。submit は指定ビルドを関連付け、公開方法を手動にして審査提出する。Environment `app-store-connect` の `ASC_KEY_ID` / `ASC_ISSUER_ID` / `ASC_PRIVATE_KEY` を使用。
- Android: `.github/workflows/android-review-submit.yml` / `scripts/submit_play_release.py`。入力は `version_code`、`release_notes_ja`（必須）、`release_notes_en` / `_ko` / `_zh_cn` / `_zh_tw` / `_zh_hk`（任意。空欄は送らない）、`track`、`mode`。ノートは 1 言語 500 文字以内。追加言語はストアの掲載情報にある言語だけを入力する。既定は `internal` だがユーザーの指定先を優先する。Environment `google-play` の `PLAY_SERVICE_ACCOUNT_JSON` を使用。
- Android の dry-run も一時 edit を作成して破棄する。完全な読み取り専用ではない。commit 時の審査中判定は dry-run 成功では保証できない。競合時に審査を取り消して続けない。
- `production` は `PLAY_PRODUCTION_SUBMISSION_ENABLED=true` が必要。無効なら制約を報告し、許可なく Variable を変更しない。

CLI 使用時は各スクリプトの `--help` と README の「ストア審査提出の自動化」を確認する。GitHub Secrets の値をローカルから取り出せると仮定しない。workflow dispatch は対象 ref・入力を指定し、run URL と結果を記録する。
