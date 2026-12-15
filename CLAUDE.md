# VtuberCamera_KMP_ver

Android / iOS 向けの VTuber camera アプリを Kotlin Multiplatform で開発している。

このファイルには「コードを読んでも分からないこと」と「守らないと事故になること」だけを書く。
コードや README から分かる事実（機能の有無、構成、依存）はここに書かない。書くと古くなり、エージェントはコードよりこの文書を信じてしまう。

## 事実の優先順位

- ドキュメントとコードが食い違ったら、コードに従う。食い違いを見つけたら、黙って片方に合わせず、ユーザーに報告する。
- 「今何ができるか」は README の現行実装セクションと実コードで確認する。`docs/KMP_IMPLEMENTATION_SPEC.ja.md` と `docs/*RESEARCH*` は設計意図・調査メモであり、実装済みの証拠にならない。
- `.codex/AGENTS.md` や `.github/copilot-instructions.md` の機能説明も、コードで裏取りできるまで事実として扱わない。

## 「完了」の報告は証拠つきで書く

- 実行していないコマンド・テストを、実行したように書かない。成功と書くときは、実行したコマンドと結果（通った件数、終了コード）を添える。
- 実行できなかったもの（例: この Linux 環境では iOS ビルドや実機確認はできない）は、「未検証」として明記する。
- 数値・ログ・仕様の引用は、出典（ファイルと行、コマンド出力）がある事実だけを書く。
- 外部画面や外部 API を相手にする実装（権限ダイアログ、ストア API など）は、想定ではなく実物の画面・応答で確認した証拠を示す。

## テストの扱い

- 実装の完了を、実装コードの見た目ではなくテストで示す。振る舞い（正常系・異常系・境界値）を検証するテストを先に書くか、同時に書く。
- テストを通すためにテストを書き換えない。既存テストの変更・削除・`@Ignore` は、仕様変更が理由であっても、変更内容と理由を報告に明記する。
- CI が実行する確認（`.github/workflows/android-ci.yml`）: `./gradlew :composeApp:lintDebug`、`:composeApp:testDebugUnitTest`、`:composeApp:assembleDebug`。iOS は `.github/workflows/ios-ci.yml`（macOS runner）で確認する。

## 小さく刻む

- 1 コミット = 1 つの目的。リファクタリングと機能追加は別コミットにする。
- 差分が大きくなりそうなら、実装前にコミットの分け方を示す。コミットは 1 ファイルずつ整理する運用で、手順は `per-file-commit` スキルに従う。
- 機能追加・変更の提案は別コミット（別 PR）にし、元の変更に混ぜない。

## 取り返しのつかない操作

次は、ユーザーが明示的に頼んだときだけ実行する。

- `scripts/submit_app_store_review.py` と `scripts/submit_play_release.py`（外部ストアへの審査提出・リリース）の `--mode submit`、およびそれらを呼ぶ `.github/workflows/ios-review-submit.yml` / `.github/workflows/android-review-submit.yml` の `mode: submit`。どちらも既定は dry-run で、`submit` を指定したときだけ実際に提出される。
- main への直接 push、強制 push、ブランチ・タグの削除。
- ストアの認証情報（`ASC_*` などの環境変数、`*.jks`、`release-signing.properties`）の表示・コミット。
- 実装中のコードが外部へ書き込む機能（アップロード、送信、削除）を持つ場合、テスト実行の前に、書き込み先がテスト用か、モックに差し替わっているかを確認する。

## 指示ファイルの保守

- コードの振る舞いを変える PR では、その振る舞いに言及している指示ファイル・スキルも更新が要るか確認する。
- 機能の有無の列挙は指示ファイルに書かない。書く必要があるときは README の自動生成ブロック（`scripts/update_readme.py`）に任せる。
- 複数ツールで使うスキルの実体は `.github/skills/<name>` に 1 つだけ置く。`.claude/skills` と `.codex/skills` には `../../.github/skills/<name>` への相対 symlink を置き、コピーしない。Claude 専用のスキルは `.claude/skills` に直接置いてよい。
- 配置規則の違反（複製された実体、壊れた symlink）は `python3 scripts/check_instruction_freshness.py` で確認する。
- 指示ファイルを見直すときは `instruction-audit` スキルを使う。AI の成果物をレビューするときは `evidence-review` スキルを使う。
