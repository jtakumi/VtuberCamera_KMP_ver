---
name: app-architecture-review
description: "Review and visualize VtuberCamera KMP architecture before feature design, during architectural review, or before refactoring. Use for class diagrams, dependencies, responsibility separation, oversized classes, ViewModel vs Presenter, typed navigation and Bundle, Compose vs Android View, SwiftUI vs UIKit, data flow, platform boundaries, lifecycle, stale dependencies and code, deprecated APIs, performance regressions, security risks, and evidence-based architecture improvements."
---

# VtuberCamera App Architecture Review

## Goal

新規機能の設計案と既存実装を図で理解し、責務の偏り、変更への弱さ、ライフサイクル上の問題を見つける。設計パターンの採用自体を目的にせず、VtuberCamera の要件に適した改善案を選ぶ。細部の実装だけに集中して全体の整合性を失ったり、機能追加のたびに単一クラスへ責務を集中させたりしないよう、図と実コードを往復して設計の誤り・考慮不足を発見する。回答は原則日本語とする。

## Review procedure

1. 対象（機能・画面・クラス・PR・アプリ全体）、新規設計か既存実装か、対象 platform、基準 revision、要件と制約を特定する。対象が未指定ならアプリ全体の概観から始め、必要な箇所へ絞る。
2. リポジトリルートから `README.md`、`docs/KMP_IMPLEMENTATION_SPEC.ja.md`、`settings.gradle.kts`、`composeApp/build.gradle.kts`、`gradle/libs.versions.toml`、`.codex/AGENTS.md`、`.github/skills/mobile-coding-conventions/SKILL.md` を必要に応じて確認する。仕様書・ガイダンスの記述は現行コードと照合し、実装済み・計画・推測を分ける。
3. 対象の宣言、呼び出し元、interface / expect-actual、状態を読む箇所と更新する箇所、引数の送信元・受信先・型・復元（Bundle の有無を含む）、テストを追う。PR は差分だけでなく影響先を確認する。確認できない部分は未確認とし、存在しないクラスや関係を補わない。
4. 現状を可視化する。Mermaid の classDiagram で主要型と実際の依存・実装関係、flowchart でモジュール / source set / レイヤー境界、sequenceDiagram または stateDiagram-v2 で代表的シナリオを示す。必要に応じて入力からロジック・データ・UI 出力までのフロー図も作る。必要な図に絞り、矢印の意味（静的依存・データ・呼び出し・状態更新）を区別する。実コード由来と提案図は別々にラベル付けする。既存実装はコードを根拠に、新規機能は実装前の計画・制約を根拠に描く。全体図から対象機能へ絞り、図に現れた依存の集中、循環、境界越え、責務・状態の重複や欠落をコードで再確認する。
5. 下記観点で設計を評価し、根拠となるファイルパス・シンボル・可能なら行番号と revision を記録する。確認済みの問題、リスク仮説、単なる好みを区別する。責務・ロジックの配置マトリックスを作り、設計意図と実装の差、設計上の問題と技術的負債を分けて記録する。意図は設計文書・PR・コミット・呼び出し方から確認し、記録がない場合は仮説または未確認とする。
6. 変更しない案も含めて改善策を比較する。影響、コスト、既存機能や両 platform の互換性、段階移行、検証方法を明示する。優先度の高い最大3件を次のアクションにする。
7. 改善後の図を示し、どの依存や責務の変化が問題を解決するか、仕様やテストへの影響を説明する。改善効果を何で検証するか（回帰テスト、実機、計測、依存更新・セキュリティ確認など）を指摘ごとに対応付ける。

## VtuberCamera-specific inspection

次を探索の起点とし、現在のパスと実装を確認してから分析する。

- `composeApp/src/commonMain`：共有 Compose UI、CameraViewModel、カメラ状態、設定永続化、avatar / face tracking モデルと状態、アセット管理。
- `composeApp/src/androidMain`：CameraX、権限、ML Kit、Filament / gltfio、撮影・録画・保存。
- `composeApp/src/iosMain`：AVFoundation、ARKit、UIKit / Compose interop、native renderer bridge、撮影・録画・保存。
- `iosApp`：Xcode host、Swift / native bridge、platform lifecycle。
- テストと CI：commonTest / platform test の実在とカバレッジ範囲、両 platform で検証できるか、実機が必要な項目。

特に、カメラ画面の離脱・再入場、権限の拒否・取消、バックグラウンド復帰、レンズ切替、録画開始・停止・失敗、モデル切替、フレーム解析と描画結果の伝達を、対象に応じて成功系と異常系で追跡する。カメラ、renderer、録画、callback、coroutine、buffer / asset の所有者と解放条件、thread / dispatcher、キャンセル、backpressure、競合を確認する。共通化のために platform API の制約を隠さない。

## Architecture checklist

| 観点 | 確認すること |
|---|---|
| レイヤーとモジュール | UI・状態管理・ドメインロジック・データ・platform adapter の責務、依存方向、循環、抽象化の必要性。データ取得・永続化・変換、ビジネスロジック、状態管理、UI 表示の配置を追う。domain/use case/repository の追加が本当に有効か。 |
| クラス設計 | God Object や巨大クラス、複数の変更理由、凝集度、結合度、重複、状態の所有権。不要な継承、多段継承、基底クラスへの責務集中、override の必要性を確認し、委譲・合成・最小限の interface と比較する。行数やメソッド数だけで判定しない。 |
| ViewModel vs Presenter | lifecycle、状態の保持・復元、UI への依存、テスト容易性、既存 KMP 構造を比較する。なぜ ViewModel を選んだのか、Presenter では満たせない要件が本当に存在するか、逆に Presenter が適する場合は何かを具体的に比較する。名称のみで MVVM / MVP と決めない。 |
| 状態・イベント | single source of truth、UI state と一時イベント、Flow / StateFlow の更新と購読、並行更新、エラー、再試行、状態復元。 |
| 画面間データ | Bundle や型安全な navigation arguments、SavedState、ID 参照と大きなデータの受け渡し、process death、必要な場合の deep link。画面遷移がない箇所に navigation 導入を強制しない。 |
| Android UI | Compose の宣言的 UI・state hoisting・再コンポーズ・effect と Android View の命令的更新・lifecycle・interop を比較し、CameraX preview など実要件から選ぶ。 |
| iOS UI | SwiftUI の状態駆動・identity と UIKit の controller / view lifecycle、Compose native interop を比較する。既存の bridge と OS/device 制約を考慮する。 |
| KMP 境界 | commonMain と androidMain / iosMain の分離、expect/actual・interface・DI の選択、ネイティブリソース所有権、platform 間の差異。共通化率は目的にしない。 |
| Lifecycle | 画面・アプリ・native resource の lifecycle、画面再生成やバックグラウンド復帰時の状態保持・復元、購読や callback の登録解除、coroutine の scope / cancel、解放漏れ・多重起動・破棄後アクセスを確認する。 |
| 技術的負債 | 古い直接・推移依存、長期間未更新のコード、使われていない実装、互換性のための暫定処理を調べる。下記の技術的負債調査に従い、古さだけで欠陥としない。 |
| Deprecated API | Kotlin / Android / iOS の非推奨 API の実際の呼び出し箇所、非推奨の理由、対象 SDK / OS / library 版、置換候補、削除予定・互換性・移行コストを確認する。警告だけでなく実害の可能性を区別する。 |
| セキュリティ・プライバシー | 権限の最小化、入力・ファイルパス・外部アセットの検証、安全なデータ保管と通信、秘密情報やログへの漏洩、カメラ・顔データ・画像/動画の取扱い、依存の既知脆弱性を確認する。根拠・影響範囲・緩和策を示し、未検証の不安を確定脆弱性としない。 |
| 非機能要件 | カメラ・描画の latency、メモリとコピー、GPU/CPU負荷、電力、安定性、可観測性、異常系の復旧、アクセシビリティ。ボトルネック候補（メインスレッドでの重い処理、不要な再コンポーズ、過剰な allocation / コピー、フレーム滞留、I/O、resource leak）を実コードで追い、Android/iOS の profiler、フレーム時間、メモリ・CPU/GPU 使用量など対象に合った計測方法を提示する。実測には端末・OS・ビルド・操作・測定条件を付け、数値は実測と推定を区別する。測定できなければ原因候補・未検証として扱う。 |
| テスト | 副作用の分離、依存の差し替え、状態遷移・競合・解放のテスト、片 platform の成功をもう片方に一般化しない。 |

## Technical debt investigation

- 依存関係は `gradle/libs.versions.toml`、Gradle の解決済み依存、iOS の依存定義・lockfile（存在する場合）から、採用バージョン・利用箇所・直接 / 推移依存を調査する。最新安定版との差だけでなく、公式リリースノート、保守状況、サポート終了、既知脆弱性、Kotlin / Compose / Gradle / Filament / platform の互換性を確認する。公式情報が取得できない場合は未確認とする。
- 長期間未更新のコードは `git log --follow`、`git blame`、呼び出し元、テスト、関連 PR / Issue などから調査する。最終実質変更日と経過期間、現在の利用状況、仕様・OS/API の変更、回帰リスクを示す。履歴が浅い、生成コードである等の制約も明記する。安定して動くコードに対して年数だけで修正を要求しない。
- Deprecated API はコンパイラ警告、annotation、公式 API ドキュメントを確認し、警告と実際の呼び出しを対応付ける。既知脆弱性は公式 advisory などで影響バージョンと該当条件を照合する。依存が古いだけで脆弱性ありと断定しない。
- 負債は分類（依存更新・未更新コード・API 移行・設計・性能・セキュリティ）、根拠、実害 / リスク、対応優先度、変更しない場合の影響、移行と検証方法を一覧にする。

## Best-practice comparison

必要な場合は現行の公式 Android Developers の App architecture / Compose state / Navigation、Kotlin Multiplatform、Apple Developer の SwiftUI / UIKit / lifecycle、および CameraX・Filament 等の採用バージョンに適合する公式資料を確認する。参照URLと確認した推奨内容、プロジェクトの制約、採用しない理由を示す。アクセスできなければ未確認と記載する。公式推奨との違いだけを欠陥とせず、設計意図・当時と現在の制約、代替案のトレードオフ、改善効果を検討する。差分は「推奨」「現状」「差の理由（確認済み / 仮説 / 未確認）」「影響」「採否と根拠」の形式で整理する。

## Report format

- **結論**：対象 revision、範囲、現状の評価、優先する変更。
- **現状の設計**：主要クラス / 依存図、必要な操作のシーケンス / 状態図（Mermaid）。
- **責務マトリックス**：クラス / source set、責務、状態・リソース所有者、依存先、変更理由。
- **ロジック配置マトリックス**：ロジック / 処理（例：入力検証・変換・永続化・描画・権限）を行、UI / 状態管理 / ドメイン / データ / platform adapter を列とし、実際の配置・所有者・依存関係を記す。重複、責務越境、不明な所有者を明示し、必要に応じて改善後の配置を別表で示す。
- **設計意図と推奨との差**：ViewModel vs Presenter、画面間引数（Bundle 等）、Compose vs Android View、SwiftUI vs UIKit、継承・合成、KMP 境界など対象に関係する選択を比較する。現状の採用理由、代替案、制約、公式推奨との違いを説明する。
- **技術的負債・非機能リスク**：依存の古さ、未更新コード、Deprecated API、lifecycle、性能、セキュリティの対象・根拠・確度・対処を一覧化し、該当なし / 未確認も区別する。
- **指摘一覧**：優先度（P0=機能停止等の重大な実害、P1=高リスク、P2=保守性改善）、確度、根拠（ファイルパス・該当コード/シンボル・可能なら行番号・revision）、影響、対応案、検証方法。根拠のない断定や架空の行番号は避ける。
- **改善案比較**：現状維持を含む選択肢、メリット・デメリット、採否の理由、移行コスト、改善後の Mermaid 図。
- **次のアクション**：最大3件、実施順序、完了条件と Android / iOS の検証項目、未調査事項。

新規設計レビューでは現状の図と追加予定の設計を区別し、確認できる既存拡張ポイントと新規要件を対応付ける。実装がなければ未実装を欠陥としない。対象が小さい場合に関係のない全項目を羅列しない。

## Guardrails

- 原則 read-only。レポートは回答に出す。明示依頼なしにアプリのコード、テスト、ドキュメント、Issue、PR を変更しない。静的レビューは実機・動作検証の代わりにしない。
- 分離・抽象化・MVVM・Clean Architecture・共通化を目的化せず、単純な案も比較する。既存コードの意図を証拠なしに推測しない。ViewModel や Compose の採用を目的にせず、過剰な KMP 共通化や不要な継承を避ける。古いコードや公式推奨と異なる設計をその事実だけで問題と判定しない。性能・セキュリティの推測を確認済みの事実と混同しない。
- 実装依頼を別途受けた場合は mobile-coding-conventions と関連仕様を確認し、変更範囲に適切なテスト計画を出す。
- この定義は `.github/skills/app-architecture-review/SKILL.md`、`.codex/skills/app-architecture-review/SKILL.md`、`.claude/skills/app-architecture-review/SKILL.md` で同一内容を保つ。

## Example requests

- `/app-architecture-review CameraViewModel の責務が大きくなっていないかクラス図で確認して`
- `/app-architecture-review 録画機能追加前の Android / iOS 設計をレビューして`
- `/app-architecture-review face tracking から Filament へのデータフローと所有権を整理して`
- `/app-architecture-review 画面遷移に Bundle を使う案と型安全な引数を比較して`
- `/app-architecture-review アプリ全体を図にして責務・ロジック配置と設計意図を整理し、技術的負債を優先順位付きで調査して`
- `/app-architecture-review lifecycle・Deprecated API・長期間未更新のコード・性能・セキュリティのリスクを確認して`
