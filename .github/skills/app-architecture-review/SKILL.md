---
name: app-architecture-review
description: "Review and visualize VtuberCamera KMP architecture before feature design, during architectural review, or before refactoring. Use for class diagrams, dependencies, responsibility separation, oversized classes, ViewModel vs Presenter, typed navigation and Bundle, Compose vs Android View, SwiftUI vs UIKit, data flow, platform boundaries, lifecycle, and evidence-based architecture improvements."
---

# VtuberCamera App Architecture Review

## Goal

新規機能の設計案と既存実装を図で理解し、責務の偏り、変更への弱さ、ライフサイクル上の問題を見つける。設計パターンの採用自体を目的にせず、VtuberCamera の要件に適した改善案を選ぶ。回答は原則日本語とする。

## Review procedure

1. 対象（機能・画面・クラス・PR・アプリ全体）、新規設計か既存実装か、対象 platform、基準 revision、要件と制約を特定する。対象が未指定ならアプリ全体の概観から始め、必要な箇所へ絞る。
2. リポジトリルートから `README.md`、`docs/KMP_IMPLEMENTATION_SPEC.ja.md`、`settings.gradle.kts`、`composeApp/build.gradle.kts`、`gradle/libs.versions.toml`、`.codex/AGENTS.md`、`.github/skills/mobile-coding-conventions/SKILL.md` を必要に応じて確認する。仕様書・ガイダンスの記述は現行コードと照合し、実装済み・計画・推測を分ける。
3. 対象の宣言、呼び出し元、interface / expect-actual、状態を読む箇所と更新する箇所、テストを追う。PR は差分だけでなく影響先を確認する。確認できない部分は未確認とし、存在しないクラスや関係を補わない。
4. 現状を可視化する。Mermaid の classDiagram で主要型と実際の依存・実装関係、flowchart でモジュール / source set / レイヤー境界、sequenceDiagram または stateDiagram-v2 で代表的シナリオを示す。必要な図に絞り、矢印の意味（静的依存・データ・呼び出し・状態更新）を区別する。実コード由来と提案図は別々にラベル付けする。
5. 下記観点で設計を評価し、根拠となるファイルパス・シンボル・可能なら行番号と revision を記録する。確認済みの問題、リスク仮説、単なる好みを区別する。
6. 変更しない案も含めて改善策を比較する。影響、コスト、既存機能や両 platform の互換性、段階移行、検証方法を明示する。優先度の高い最大3件を次のアクションにする。
7. 改善後の図を示し、どの依存や責務の変化が問題を解決するか、仕様やテストへの影響を説明する。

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
| レイヤーとモジュール | UI・状態管理・ドメインロジック・データ・platform adapter の責務、依存方向、循環、抽象化の必要性。domain/use case/repository の追加が本当に有効か。 |
| クラス設計 | God Object や巨大クラス、複数の変更理由、凝集度、結合度、重複、状態の所有権。行数やメソッド数だけで判定しない。 |
| ViewModel vs Presenter | lifecycle、状態の保持・復元、UI への依存、テスト容易性、既存 KMP 構造を比較する。名称のみで MVVM / MVP と決めない。 |
| 状態・イベント | single source of truth、UI state と一時イベント、Flow / StateFlow の更新と購読、並行更新、エラー、再試行、状態復元。 |
| 画面間データ | Bundle や型安全な navigation arguments、SavedState、ID 参照と大きなデータの受け渡し、process death、必要な場合の deep link。画面遷移がない箇所に navigation 導入を強制しない。 |
| Android UI | Compose の宣言的 UI・state hoisting・再コンポーズ・effect と Android View の命令的更新・lifecycle・interop を比較し、CameraX preview など実要件から選ぶ。 |
| iOS UI | SwiftUI の状態駆動・identity と UIKit の controller / view lifecycle、Compose native interop を比較する。既存の bridge と OS/device 制約を考慮する。 |
| KMP 境界 | commonMain と androidMain / iosMain の分離、expect/actual・interface・DI の選択、ネイティブリソース所有権、platform 間の差異。共通化率は目的にしない。 |
| 非機能要件 | カメラ・描画の latency、メモリとコピー、GPU/CPU負荷、電力、安定性、可観測性、異常系の復旧、アクセシビリティ。数値は実測と推定を区別する。 |
| テスト | 副作用の分離、依存の差し替え、状態遷移・競合・解放のテスト、片 platform の成功をもう片方に一般化しない。 |

## Best-practice comparison

必要な場合は現行の公式 Android Developers の App architecture / Compose state / Navigation、Kotlin Multiplatform、Apple Developer の SwiftUI / UIKit / lifecycle、および CameraX・Filament 等の採用バージョンに適合する公式資料を確認する。参照URLと確認した推奨内容、プロジェクトの制約、採用しない理由を示す。アクセスできなければ未確認と記載する。公式推奨との違いだけを欠陥とせず、改善効果を検討する。

## Report format

- **結論**：対象 revision、範囲、現状の評価、優先する変更。
- **現状の設計**：主要クラス / 依存図、必要な操作のシーケンス / 状態図（Mermaid）。
- **責務マトリックス**：クラス / source set、責務、状態・リソース所有者、依存先、変更理由。
- **指摘一覧**：優先度（P0=機能停止等の重大な実害、P1=高リスク、P2=保守性改善）、確度、根拠、影響、対応案、検証方法。根拠のない断定や架空の行番号は避ける。
- **改善案比較**：現状維持を含む選択肢、メリット・デメリット、採否の理由、移行コスト、改善後の Mermaid 図。
- **次のアクション**：最大3件、実施順序、完了条件と Android / iOS の検証項目、未調査事項。

新規設計レビューでは現状の図と追加予定の設計を区別し、確認できる既存拡張ポイントと新規要件を対応付ける。実装がなければ未実装を欠陥としない。対象が小さい場合に関係のない全項目を羅列しない。

## Guardrails

- 原則 read-only。レポートは回答に出す。明示依頼なしにアプリのコード、テスト、ドキュメント、Issue、PR を変更しない。静的レビューは実機・動作検証の代わりにしない。
- 分離・抽象化・MVVM・Clean Architecture・共通化を目的化せず、単純な案も比較する。既存コードの意図を証拠なしに推測しない。
- 実装依頼を別途受けた場合は mobile-coding-conventions と関連仕様を確認し、変更範囲に適切なテスト計画を出す。
- この定義は `.github/skills/app-architecture-review/SKILL.md`、`.codex/skills/app-architecture-review/SKILL.md`、`.claude/skills/app-architecture-review/SKILL.md` で同一内容を保つ。

## Example requests

- `/app-architecture-review CameraViewModel の責務が大きくなっていないかクラス図で確認して`
- `/app-architecture-review 録画機能追加前の Android / iOS 設計をレビューして`
- `/app-architecture-review face tracking から Filament へのデータフローと所有権を整理して`
- `/app-architecture-review 画面遷移に Bundle を使う案と型安全な引数を比較して`
