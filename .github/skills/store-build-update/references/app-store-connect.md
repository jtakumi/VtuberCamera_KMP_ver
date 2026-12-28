# App Store Connect / TestFlight

## ビルドとアップロード

1. Bundle ID、Apple のチーム、対象アプリレコード、scheme、Release 構成、署名方法を実設定で確認する。公開バージョンは `CFBundleShortVersionString` / `MARKETING_VERSION`、ビルド番号は `CFBundleVersion` / `CURRENT_PROJECT_VERSION`。CI の採番や設定上書きがあれば成果物の値を確認する。
2. 既存の Xcode Cloud / Fastlane 等の配布経路を再利用する。simulator CI の成功を配布ビルドやストア登録の証明にしない。
3. ローカルなら Xcode、Java/KMP 等の前提と署名資材を確認する。device 向け Release archive を作り、既存 ExportOptions または Xcode Organizer の App Store Connect 配布手順を使う。project / workspace、scheme、archivePath は実プロジェクトから選ぶ。
4. archive または IPA の Info.plist と署名から Bundle ID・公開バージョン・番号・配布署名を検証する。simulator 用成果物は使わない。
5. Xcode Organizer、Transporter、既存の配布 CLI/CI の利用可能な経路でアップロードする。CLI の仕様はその環境の help と公式資料で確認し、未確認の API や古いオプションを組み立てない。
6. App Store Connect / TestFlight で対象バージョン・番号を確認し、Processing 完了または具体的な失敗理由まで追う。輸出コンプライアンス等はプロジェクトの事実に基づいて回答し、不明なら質問する。

## 審査提出・配布が依頼されている場合

アップロードは既存バイナリーの上書きではない。新しいビルドを登録し、依頼された対象バージョンへの関連付けを更新する。TestFlight グループ追加や外部テスト提出も配布操作として依頼範囲を確認する。

App Store 審査提出では対象バージョン、選択ビルド、必要な掲載情報、公開方法を照合する。処理中・審査中の提出を自動で取り消さない。公開方法の変更やリリース操作は依頼範囲で行う。

## 現行仕様の確認先

SDK/Xcode の提出要件やコマンド仕様が必要になった時点で公式資料を確認する。

- [Apple: Upload builds](https://developer.apple.com/help/app-store-connect/manage-builds/upload-builds/)
- [Apple: App Store Connect Help](https://developer.apple.com/help/app-store-connect/)
