# Google Play Console

## ビルドとアップロード

1. `applicationId`、`versionName`、`versionCode`、Release 構成、upload key の設定を確認する。ストアの全関連トラック・登録済み成果物と照合し、番号重複なく更新可能な versionCode を選ぶ。トラックは文脈から特定し、不明なら質問する。
2. 既存 upload key と Console のアップロード証明書を照合する。Play App Signing の配布鍵と upload key を区別し、署名不一致を新しい keystore 生成で回避しない。
3. 既存の Release AAB 作成タスクを実行する。利用可能な bundletool 等で manifest の package・versionName・versionCode を確認し、署名も検証する。debug APK や未署名 AAB を配布しない。
4. 既存 CI/Fastlane または API ツールでアップロードする。API の edit 内の bundle upload と track 更新・validate・commit は別操作。edit 内だけの結果を永続的な登録として報告しない。審査提出スクリプトをアップロード用スクリプトとして代用しない。
5. API 経路は既存実装と現行ドキュメントで永続化方法を確認する。アップロードだけの依頼で公開を伴う commit をしない。ブラウザーなら対象アプリの指定トラックで AAB を登録し、保存後の状態と自動送信・公開の有無を確認する。アップロードだけなら下書きまでに留める。
6. App bundle explorer や対象リリースで versionCode の登録・処理結果・警告を確認する。ターゲット API 等の要件は現在の Console と公式資料で確認し、固定した古い値を採用しない。

## 提出・公開が依頼されている場合

対象トラックの既存リリース、段階的公開、停止中、下書き、審査中の変更を確認する。track の releases 全置換で他リリースを消さない。指定 versionCode、ノート、公開割合、Managed publishing を照合し、許可された状態まで進める。審査提出後の自動公開があり得るため、iOS の手動公開と同じ挙動だと仮定しない。

番号重複や通信切断時はまず登録状況を確認する。初回セットアップ、権限、本番アクセス承認が不足すれば具体的な不足を報告する。

## 現行仕様の確認先

- [Google: アプリの作成と設定、App bundle の管理](https://support.google.com/googleplay/android-developer/answer/9859152?hl=en)
- [Google Play Developer API: edits.bundles.upload](https://developers.google.com/android-publisher/api-ref/rest/v3/edits.bundles/upload)
