# Android 折りたたみ・大画面の Tier 3 対応と検証（進行中）

Issue #239 の対応内容と、折りたたみ・リサイズ・マルチウィンドウの検証手順をまとめる。
[Google Play の発表](https://developer.android.com/blog/posts/google-play-adaptive-quality-standards)によると、2027年4月から標準アプリに Tier 3（Adaptive ready）と折りたたみ端末用スクリーンショットが必須になり、2027年8月からは targetSdk 37（Android 17）が必須になる。API 37 では、大画面で向きの固定やリサイズ制限を指定しても無視される。

## 対応内容

| 項目 | 内容 |
| --- | --- |
| SDK | `gradle/libs.versions.toml` の `android-compileSdk` / `android-targetSdk` を 37 に上げる |
| Activity の再生成 | `MainActivity` に `android:configChanges`（orientation / screenSize / smallestScreenSize / screenLayout / density / keyboard / keyboardHidden / navigation）を指定し、回転・折りたたみ/展開・リサイズ・マルチウィンドウでは再生成しない |
| Repository の寿命 | Android の `CameraRepositories` を ViewModel と同じ寿命で保持する。フォント倍率などで Activity が再生成されても、撮影と録画の呼び出し先を新しい Activity の CameraX / Window へ接続し直す |
| CameraX の向き | `DisplayManager.DisplayListener` で表示の回転を監視し、`ImageCapture` / `ImageAnalysis` の `targetRotation` を追従させる（`AndroidCameraPreview.kt`） |
| 録画中の折りたたみ | 折りたたんだ直後はウィンドウの描画面が一時的に無くなり、`PixelCopy` が例外を投げて録画全体が失敗していた。これを複製の失敗として数え、描画面が戻れば録画を続けるようにした（`AndroidScreenVideoRecorder.kt`） |
| 録画中の縦横比変更 | 録画解像度は開始時のまま保持し、変更後のウィンドウを黒い余白の内側へ元の縦横比で描く。固定サイズの `PixelCopy` 出力をそのまま全面に描いて被写体が伸びる問題を修正した（`AndroidScreenVideoRecorder.kt`） |
| 向き・リサイズ制限 | Manifest に `screenOrientation` / `resizeableActivity="false"` / `maxAspectRatio` の指定がないことを確認済み（letterbox の原因になる指定なし） |

### Activity を再生成しない理由

Activity を再生成しない構成にした理由は次のとおり。

- `CameraViewModel` と `CameraRepository` の寿命を合わせても、録画中に Activity が再生成されると、`AndroidScreenVideoRecorder` が複製している古い `Window` は失われる。録画中の折りたたみと回転では同じ Activity を維持する。
- フォント倍率など、対象外の構成変更で再生成された場合も、ViewModel が保持する repository を新しいプレビューと録画器へ再接続する。権限要求先は新しい Activity の controller へ更新する。

`configChanges` を指定すると、サイズの変化は Compose の再コンポーズと各 View のリサイズで処理される。

- 設定ダイアログの開閉（`rememberSaveable`）、アバターの位置・スケール、録画状態（`CameraViewModel` 内）はそのまま残る。
- プレビューは `PreviewView`（`FILL_CENTER`）が新しいサイズに合わせて変換を作り直す。
- Filament の描画面は `TextureView` + `UiHelper` の `onResized` で viewport とカメラの投影を更新し、`onNativeWindowChanged` で SwapChain を作り直す。描画器の破棄は `DisposableEffect` の `onDispose` で行う。
- 背景画像の切り出し比率（`screenAspectRatio`）は `onSizeChanged` で更新される。

### 残っている制約

- 折りたたんだ後、外側の画面の「上にスワイプして続行」を約 5 秒（複製の失敗 150 回）以上そのままにすると、録画はそこで終わる。それまでに撮れた分は保存され、失敗にはならない。

- 録画中にウィンドウサイズが変わっても録画の解像度は開始時のまま固定。縦横比が変わった後の映像には黒い余白が入る。実機で映像の向きと比率を確認する必要がある。
- `configChanges` に含めていない構成変更（言語、ダークモード、フォントサイズなど）では Activity が再生成される。再生成後の撮影と録画開始は確認したが、録画中の再生成は現在の録画を中断する可能性がある。

## 検証手順

### エミュレータの準備

Android Studio の Device Manager で、次のプロファイルの AVD を作成する（システムイメージは API 37）。

| 名前 | ハードウェアプロファイル | 確認したい比率 |
| --- | --- | --- |
| Fold_1_1_API37 | `foldable_1_1`（展開時 2106×2106） | 展開時 1:1、折りたたみ時 縦長 |
| Fold_4_3_API37 | `foldable_4_3`（展開時 2688×2016） | 展開時 4:3（横長が基本の向き） |

コマンドラインで作る場合（システムイメージは `system-images;android-37.0;google_apis;arm64-v8a`）:

```bash
avdmanager create avd -n Fold_1_1_API37 -k "system-images;android-37.0;google_apis;arm64-v8a" -d foldable_1_1
emulator -avd Fold_1_1_API37 -no-audio -camera-front emulated -camera-back virtualscene
```

`-no-audio` と仮想カメラの指定は、ホストのカメラ・マイクの許可待ちでエミュレータが止まるのを避けるため。

折りたたみ/展開はエミュレータのツールバーの「Fold / Unfold」（または `adb emu fold` / `adb emu unfold`）、回転は `adb shell settings put system user_rotation 1`、リサイズとマルチウィンドウはフリーフォームウィンドウ（`settings put global enable_freeform_support 1` の後に `am start --windowingMode 5` と `am task resize <taskId> l t r b`）で行う。Activity が再生成されていないことは、`adb logcat -b events` の `wm_on_create_called` が起動時の 1 回だけであることで確認する。

### 確認項目

各プロファイルで、次の操作をプレビュー中・録画中の両方で行う。

| # | 操作 | 期待する結果 |
| --- | --- | --- |
| 1 | 縦 ↔ 横に回転（90° と 180°） | プレビューが画面全体を埋める。黒帯・letterbox なし。撮影した写真の向きが正しい |
| 2 | 折りたたみ ↔ 展開 | 録画が続く。設定ダイアログの開閉、アバターの位置・スケールが残る |
| 3 | 分割画面に入る・出る、境界をドラッグしてリサイズ | クラッシュしない。アバターの描画が新しいサイズに合う |
| 4 | 分割画面でもう片方にカメラアプリを開く | 焦点を移すとカメラを相手へ譲り、戻すと再接続する |
| 5 | 上記の後に写真を撮影・録画を開始/停止 | 撮影と保存が成功する |
| 6 | 顔トラッキングを有効にして回転 | 回転後もアバターの顔の向きが追従する（解析の `targetRotation` 追従の確認） |
| 7 | 操作を繰り返した後に `adb shell dumpsys meminfo <package>` | Graphics / Native のメモリが増え続けない（Filament のリークがない） |

### 検証結果

2026-12-07 に、targetSdk 37 の debug ビルドを API 37（`android-37.0` google_apis arm64）のエミュレータで確認した。アバターは未選択、カメラは仮想カメラ。

| プロファイル | # | 結果 | 備考 |
| --- | --- | --- | --- |
| Fold_1_1_API37 | 起動 | OK | 展開時に画面全体を埋める。黒帯・letterbox なし |
| Fold_1_1_API37 | 1, 2 | OK | 録画中に折りたたみ → 外側の画面で続行 → 横 → 縦 → 展開。録画は途切れず 20.3 秒で保存。Activity の再生成なし |
| Fold_1_1_API37 | 2 | OK（修正後） | 修正前は、折りたたんで外側の画面がロック画面のままだと `PixelCopy` の例外で録画全体が失敗した。修正後は撮れた分（8.7 秒）が保存される |
| Fold_1_1_API37 | 3 | OK | フリーフォームで録画中にサイズと縦横比を 3 回変更。録画は 15.8 秒で保存（解像度は開始時の 1000×1400）。クラッシュなし |
| Fold_1_1_API37 | 5 | OK | 折りたたみ・回転・リサイズの後でも写真の撮影・保存が成功 |
| Fold_4_3_API37 | 起動 | OK | 横長 4:3 で画面全体を埋める |
| Fold_4_3_API37 | 2 | OK | 設定画面を開いたまま折りたたみ → 展開しても開いたまま。録画中の折りたたみ → 展開で録画が 13.7 秒で保存 |
| Fold_4_3_API37 | 5 | 要実機確認 | 撮影・保存は成功。ただし写真が縦長（1440×1920）になる。このエミュレータの仮想カメラが、横長が基本の向きの端末なのにスマホ向けのセンサーの向き（背面 90° / 前面 270°）を返すためで、変更前と同じ挙動。実機の向きはエミュレータでは確認できない |

2026-12-10 に、追加の repository 寿命修正を含む debug ビルドを `Fold_1_1_API37` で確認した。

| 操作 | 結果 |
| --- | --- |
| 展開画面で起動 → 折りたたみ → 外側画面で続行 | OK。両画面で操作 UI が画面内に収まり、letterbox なし |
| 設定ダイアログを開いた状態でフォント倍率 1.0 → 1.15 | OK。イベントログに `MainActivity` の destroy / create を確認。ダイアログは開いたまま |
| 再生成後に写真を撮影 | OK。`Pictures/VtuberCamera` に JPEG を保存 |
| 再生成後に動画を開始・停止 | OK。`Movies/VtuberCamera` に MP4 を保存 |
| 検証後 | フォント倍率を 1.0 に戻した |

同日、`Fold_4_3_API37`（仮想背面カメラ）でカメラと録画を追加確認した。録画の縦横比修正については修正前後の debug ビルドを比較した。

| 操作 | 結果 |
| --- | --- |
| 展開時（2688×2016）と折りたたみ後（1260×2016）の写真撮影 | どちらも JPEG が保存された。仮想カメラの画像は 1440×1920 の縦長で、実機センサーでの向きは未判定 |
| 標準カメラを起動 → 本アプリに戻る → 写真撮影 | `dumpsys media.camera` で本アプリのカメラ接続の退避と再接続を確認し、復帰後の JPEG も保存された |
| 両アプリをフリーフォームで同時表示し、焦点を往復 | 両 Activity が `RESUMED` のまま、焦点がある側へカメラ所有者が切り替わった。本アプリ側へ戻すと再接続した |
| 縦長ウィンドウで録画開始 → 4:3 にリサイズ → 停止 | 修正前後とも MP4 保存に成功。修正後は 11.7 秒・998×1726 の動画を Android の動画プレイヤーで再生し、後半が黒い余白の内側へ 4:3 の比率で収まることを確認 |

### Tier 3 の残りの確認

Google の [Tier 3 公式チェックリスト](https://developer.android.com/develop/adaptive-apps/quality-guidelines/adaptive-app-quality/tier-3) に照らし、以下はまだ合格判定していない。

| 基準 | 残っている確認 |
| --- | --- |
| Config_Changes / Config_Combinations | 1:1 と 4:3 の両方で、折りたたみ・回転・分割画面リサイズの組み合わせと設定状態の維持を再確認する |
| Multi-Window_Functionality / Multi-Resume | カメラ資源の解放と復帰は 4:3 エミュレータのフリーフォームで確認済み。マイク資源の競合は未確認 |
| Camera_Preview | 実機でカメラ画像・撮影方向・アバター描画を確認する。通常の画面ではカメラ映像を意図的に不透明な背景で覆っている |
| Mouse_Trackpad_Basic / Stylus_Basic | ボタン、設定スクロール、スライダー、アバター操作を外部入力で確認する |
| Keyboard_Input / Stylus_Text_Input | 現在のアプリにはテキスト入力欄がないため対象外 |
| Media_Projection | Android の録画は `PixelCopy` を使い、MediaProjection API を使用しないため対象外 |

Google Play への新規公開・更新では、Tier 3 とは別に折りたたみ端末用スクリーンショットの提出状況も確認する。

未実施の項目:

- 6（顔トラッキングの回転追従）: 仮想カメラに顔が映らないため
- 7（Filament のリーク）: アバターを読み込んでいないため
- 実機での確認
