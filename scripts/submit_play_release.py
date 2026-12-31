#!/usr/bin/env python3
"""Google Play のトラックへ、アップロード済み AAB（versionCode 指定）のリリースを提出する。

既定は事前確認（dry-run）で、commit（提出）はしない。`--mode submit` を明示したときだけ提出する。
本番トラックは環境変数 PLAY_PRODUCTION_SUBMISSION_ENABLED=true のときだけ許可する。
認証情報は環境変数 PLAY_SERVICE_ACCOUNT_JSON から読む（引数では受け取らない）。
"""

from __future__ import annotations

import argparse
import os
import sys
import traceback
from typing import Mapping, Sequence

from store_review import google_play
from store_review.common import Report, StoreReviewError, Transport, UrllibTransport, require_env


def release_notes_option(language: str) -> str:
    """en-US -> --release-notes-en。中国語は地域で区別する（zh-TW -> --release-notes-zh-tw）。"""
    name = language.lower() if language.startswith("zh-") else language.split("-")[0]
    return f"--release-notes-{name}"


def parse_args(argv: Sequence[str] | None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--package-name", required=True, help="アプリのパッケージ名（applicationId）")
    parser.add_argument("--version-code", required=True, help="アップロード済み AAB の versionCode")
    parser.add_argument("--track", default="internal", help="internal / alpha / beta / production（既定: internal）")
    parser.add_argument("--release-notes-ja", required=True, help="日本語リリースノート（改行は \\n）")
    for language in google_play.TRANSLATED_RELEASE_NOTES_LANGUAGES:
        parser.add_argument(
            release_notes_option(language),
            dest=language,
            default="",
            help=f"{language} のリリースノート（任意。空なら送らない）",
        )
    parser.add_argument("--mode", choices=("dry-run", "submit"), default="dry-run", help="既定は dry-run")
    return parser.parse_args(argv)


def main(
    argv: Sequence[str] | None = None,
    *,
    transport: Transport | None = None,
    environ: Mapping[str, str] | None = None,
    report: Report | None = None,
) -> int:
    args = parse_args(argv)
    env = environ if environ is not None else os.environ
    submit = args.mode == "submit"
    report = report or Report("Android リリース提出")
    target = f"Android {args.track} トラック（versionCode {args.version_code}）"
    action = "提出" if submit else "事前確認"
    try:
        request = google_play.ReleaseRequest(
            package_name=args.package_name,
            version_code=google_play.parse_version_code(args.version_code),
            track=args.track,
            release_notes_ja=google_play.normalize_release_notes(args.release_notes_ja),
            translated_release_notes={
                language: google_play.normalize_release_notes(getattr(args, language))
                for language in google_play.TRANSLATED_RELEASE_NOTES_LANGUAGES
            },
            submit=submit,
            allow_production=env.get("PLAY_PRODUCTION_SUBMISSION_ENABLED", "").strip().lower() == "true",
        )
        # 認証より前に入力を検証する（本番トラックの無効化など）。
        google_play.validate_request(request)
        account = google_play.parse_service_account(require_env("PLAY_SERVICE_ACCOUNT_JSON", env))
        client = google_play.build_client(transport or UrllibTransport(), account, args.package_name, allow_commit=submit)
        outcome = google_play.run(client, request, report)
    except StoreReviewError as error:
        report.finish(False, f"{target} の{action}に失敗しました: {error}")
        return 1
    except Exception as error:  # noqa: BLE001 - 想定外でも結果を必ず残す
        traceback.print_exc(file=sys.stderr)
        report.finish(False, f"{target} の{action}で想定外のエラー（{type(error).__name__}）")
        return 1
    if outcome == "already-released":
        report.finish(True, f"{target} は既に公開済みのため、何もしませんでした")
    elif outcome == "submitted":
        report.finish(True, f"{target} へ提出しました")
    else:
        report.finish(True, f"{target} の事前確認に成功しました（提出していません）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
