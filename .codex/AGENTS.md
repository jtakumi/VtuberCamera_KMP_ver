---
description: "Use when explaining the VtuberCamera_KMP_ver repository as a whole, onboarding someone to the codebase, summarizing project structure, or answering where major functionality lives. Keep repository-level explanations aligned with current implementation status, platform split, and the difference between implemented code and future plans."
name: "Repository Overview Guidance"
---
# Repository Overview Guidance

- このファイルは Codex 向けの repository-level guidance として扱う。
- `.github/copilot-instructions.md` と同じ意図で保守し、リポジトリ説明の基準を揃える。
- Codex がこのリポジトリの全体像を説明する場合は、このファイルの指針を優先して要約する。

- リポジトリ全体を説明するときは、最初にプロダクト目的を短く示す。
- このリポジトリは Android / iOS 向けの VTuber camera アプリを Kotlin Multiplatform で開発している。
- VRM、face tracking、avatar control は、一部が実装済みで一部が未実装である。どこまで実装済みかは README の現行実装セクションと実コードで確認し、このファイルの記述を根拠にしない。

## Current Reality First

- 説明の基準は現行コードと README を優先し、調査メモや設計 docs は計画や候補として区別する。
- ドキュメント（このファイルを含む）とコードが食い違ったら、コードに従い、食い違いをユーザーに報告する。
- 実装済み事項と未実装事項を分けて書く。
- 仕様書や research 文書の内容を、そのまま現在の挙動として扱わない。

## Default Explanation Order

1. プロダクト目的
2. 現在の platform split
3. 主要ディレクトリと責務
4. 現在できること
5. まだ未実装の主機能
6. 必要ならビルドや確認方法

## Platform Split

- `composeApp` は KMP アプリ本体で、shared UI と Android 実装を含む。
- Android の実カメラ実装は `composeApp` 側にあり、CameraX を使う。
- iOS の実カメラ実装は `composeApp/src/iosMain` 側にあり、AVFoundation + UIKitView を使う。
- `iosApp` は Xcode のホストアプリとして `MainViewController` を起動し、Compose 画面を表示する。

## High-Value Directories To Mention

- `composeApp/src/commonMain`: 共有 UI、状態、リソース
- `composeApp/src/androidMain`: Android の CameraX 実装と権限処理
- `composeApp/src/iosMain`: iOS の AVFoundation camera 実装と shared 側の入口
- `iosApp`: Compose ホストとして動作する Xcode プロジェクト
- `docs`: 実装方針、調査、設計メモ
- `gradle/libs.versions.toml`: 主要依存関係の定義

## Tech Stack To Mention

- 共通技術としては Kotlin Multiplatform、Compose Multiplatform、Material 3、AndroidX Lifecycle Compose、Kotlin Coroutines、kotlinx.serialization を起点にする。
- Android 技術としては CameraX、Activity Compose、ExifInterface を挙げる。
- Android の現行 face tracking 文脈では、ML Kit Face Detection を採用済みの縦切りとして扱う。
- iOS 技術としては AVFoundation、UIKitView、UIKit、SwiftUI を挙げる。
- テスト文脈では `kotlin.test` と Turbine を説明候補にする。
- 採用済みの技術は `gradle/libs.versions.toml` と README の「採用ライブラリ」で確認し、docs の調査メモにある候補技術と混ぜない。

## Explanation Rules

- Android と iOS で実装位置が非対称であることを隠さない。
- 「shared でできていること」と「platform ごとに持っていること」を分けて説明する。
- repo overview では、細部の class 名よりも責務分割と現在地を優先する。
- README と矛盾しない要約を優先する。
- 実装状況に不確実さがある場合は、断定せず確認前提で述べる。

## If The User Asks For Current Features

- 現行機能の有無は、README の現行実装セクションと実コードで確認してから答える。このファイルには機能の有無を列挙しない（変更のたびに古くなるため）。
- README の自動生成ブロックは `scripts/update_readme.py` が現行実装から更新する。
- docs の仕様書・調査メモに書かれている機能は、コードで確認できるまで計画として扱う。

## If The User Asks For Architecture

- KMP の shared UI / state と platform-specific camera 実装の分担を先に説明する。
- iOS は完全 shared 化されていない現状を明示する。
- face tracking や avatar control の話題に入る場合は、必要に応じて avatar-domain instructions の観点も併用する。

## If The User Asks For Implementation

- 実装タスクに入る場合は、まず `mobile-coding-conventions` スキルを参照し、このリポジトリの Kotlin / Swift / KMP 実装規約に沿う。
- とくにメソッド直前コメント、命名整合性、ファイル構成、文字列リソース化、null safe、MVVM の責務分離、Compose / SwiftUI の実装方針、異常系考慮、error の握りつぶし防止をそのスキルの観点で確認する。
