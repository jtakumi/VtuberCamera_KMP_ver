#!/usr/bin/env python3
"""App Store Connect へ、アップロード済みのビルドを指定して審査提出する。

既定は事前確認（dry-run）で、書き込みは一切行わない。`--mode submit` を明示したときだけ提出する。
認証情報は環境変数 ASC_KEY_ID / ASC_ISSUER_ID / ASC_PRIVATE_KEY から読む（引数では受け取らない）。
"""

from __future__ import annotations

import argparse
import os
import re
import sys
import traceback
from typing import Mapping, Sequence

from store_review import app_store
from store_review.common import Report, StoreReviewError, Transport, UrllibTransport, require_env

_NUMBER = re.compile(r"[0-9]+(\.[0-9]+){0,2}")


def parse_args(argv: Sequence[str] | None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bundle-id", required=True, help="アプリの Bundle ID")
    parser.add_argument("--version", required=True, help="審査に提出する公開バージョン（例: 1.0）")
    parser.add_argument("--build-number", required=True, help="アップロード済みのビルド番号（例: 13）")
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
    report = report or Report("iOS 審査提出")
    target = f"iOS {args.version}（ビルド {args.build_number}）"
    action = "審査提出" if submit else "事前確認"
    try:
        for label, value in (("--version", args.version), ("--build-number", args.build_number)):
            if not _NUMBER.fullmatch(value):
                raise StoreReviewError(f"{label} は数値（例: 1.0 / 13）で指定してください: {value!r}")
        credentials = app_store.AscCredentials(
            key_id=require_env("ASC_KEY_ID", env),
            issuer_id=require_env("ASC_ISSUER_ID", env),
            private_key_pem=require_env("ASC_PRIVATE_KEY", env),
        )
        client = app_store.build_client(transport or UrllibTransport(), credentials, read_only=not submit)
        app_store.run(
            client,
            app_store.SubmissionRequest(
                bundle_id=args.bundle_id,
                version=args.version,
                build_number=args.build_number,
                submit=submit,
            ),
            report,
        )
    except StoreReviewError as error:
        report.finish(False, f"{target} の{action}に失敗しました: {error}")
        return 1
    except Exception as error:  # noqa: BLE001 - 想定外でも結果を必ず残す
        traceback.print_exc(file=sys.stderr)
        report.finish(False, f"{target} の{action}で想定外のエラー（{type(error).__name__}）")
        return 1
    report.finish(True, f"{target} を審査へ提出しました" if submit else f"{target} の事前確認に成功しました（提出していません）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
