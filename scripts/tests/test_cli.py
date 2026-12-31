"""CLI を通した結合テスト。ログ・ジョブサマリー・終了コード・秘密情報の非出力を確認する。"""

from __future__ import annotations

import contextlib
import io
import os
import tempfile
import unittest
from pathlib import Path

import submit_app_store_review
import submit_play_release
from store_review.common import Report

from .fakes import FakeTransport, ec_pem, json_response, service_account_json
from .test_app_store import make_handler as asc_handler
from .test_google_play import NOTES, PACKAGE
from .test_google_play import make_handler as play_handler

ASC_ENV = {"ASC_KEY_ID": "KEYID12345", "ASC_ISSUER_ID": "issuer-uuid", "ASC_PRIVATE_KEY": ec_pem()}
ASC_ARGS = ["--bundle-id", "io.example.app", "--version", "1.0", "--build-number", "13"]
PLAY_ARGS = ["--package-name", PACKAGE, "--version-code", "14", "--release-notes-ja", NOTES]


class CliCase(unittest.TestCase):
    def execute(self, main, argv, transport, environ):
        stream = io.StringIO()
        stderr = io.StringIO()
        with tempfile.TemporaryDirectory() as directory:
            summary = os.path.join(directory, "summary.md")
            report = Report("テスト", stream=stream, summary_path=summary)
            with contextlib.redirect_stderr(stderr):
                code = main(argv, transport=transport, environ=environ, report=report)
            with open(summary, encoding="utf-8") as handle:
                summary_text = handle.read()
        return code, stream.getvalue() + stderr.getvalue(), summary_text


class AppStoreCliTest(CliCase):
    def test_default_mode_is_dry_run(self):
        transport = FakeTransport(asc_handler())
        code, log, summary = self.execute(submit_app_store_review.main, ASC_ARGS, transport, ASC_ENV)
        self.assertEqual(code, 0)
        self.assertEqual(transport.writes(), [])
        self.assertIn("事前確認に成功しました（提出していません）", log)
        self.assertIn("1.0", summary)
        self.assertIn("13", summary)

    def test_submit_reports_target_numbers(self):
        transport = FakeTransport(asc_handler())
        code, log, summary = self.execute(submit_app_store_review.main, [*ASC_ARGS, "--mode", "submit"], transport, ASC_ENV)
        self.assertEqual(code, 0)
        self.assertIn("iOS 1.0（ビルド 13） を審査へ提出しました", log.replace("）を", "） を"))
        self.assertIn("✅", summary)
        self.assertEqual(len(transport.writes()), 5)

    def test_failure_exit_code_and_summary(self):
        transport = FakeTransport(asc_handler(builds=[]))
        code, log, summary = self.execute(submit_app_store_review.main, [*ASC_ARGS, "--mode", "submit"], transport, ASC_ENV)
        self.assertEqual(code, 1)
        self.assertIn("::error", log)
        self.assertIn("❌", summary)
        self.assertIn("ビルド 13", summary)
        self.assertEqual(transport.writes(), [])

    def test_missing_credentials(self):
        transport = FakeTransport(asc_handler())
        code, log, _ = self.execute(submit_app_store_review.main, ASC_ARGS, transport, {})
        self.assertEqual(code, 1)
        self.assertIn("ASC_KEY_ID", log)
        self.assertEqual(transport.calls, [])

    def test_rejects_non_numeric_build(self):
        code, log, _ = self.execute(
            submit_app_store_review.main,
            ["--bundle-id", "x", "--version", "1.0", "--build-number", "latest"],
            FakeTransport(asc_handler()),
            ASC_ENV,
        )
        self.assertEqual(code, 1)
        self.assertIn("数値", log)

    def test_secrets_never_appear_in_output(self):
        transport = FakeTransport(asc_handler())
        _, log, summary = self.execute(submit_app_store_review.main, [*ASC_ARGS, "--mode", "submit"], transport, ASC_ENV)
        token = transport.calls[0].headers["Authorization"].removeprefix("Bearer ")
        for secret in (token, "PRIVATE KEY", ASC_ENV["ASC_PRIVATE_KEY"].splitlines()[1], "issuer-uuid"):
            self.assertNotIn(secret, log)
            self.assertNotIn(secret, summary)

    def test_unexpected_error_is_still_reported(self):
        def boom(call):
            raise RuntimeError("boom")

        code, log, summary = self.execute(submit_app_store_review.main, ASC_ARGS, FakeTransport(boom), ASC_ENV)
        self.assertEqual(code, 1)
        self.assertIn("RuntimeError", log)
        self.assertIn("❌", summary)


class PlayCliTest(CliCase):
    ENV = {"PLAY_SERVICE_ACCOUNT_JSON": service_account_json()}

    def transport(self, **kwargs):
        play = play_handler(**kwargs)

        def handler(call):
            if call.url == "https://oauth2.googleapis.com/token":
                return json_response(200, {"access_token": "ya29.SECRET-ACCESS-TOKEN"})
            return play(call)

        return FakeTransport(handler)

    def test_default_is_dry_run_on_internal_track(self):
        transport = self.transport()
        code, log, summary = self.execute(submit_play_release.main, PLAY_ARGS, transport, self.ENV)
        self.assertEqual(code, 0)
        self.assertFalse(any(call.path.endswith(":commit") for call in transport.calls))
        self.assertIn("internal", summary)
        self.assertIn("事前確認に成功しました（提出していません）", log)

    def test_submit_to_test_track(self):
        transport = self.transport()
        code, log, summary = self.execute(
            submit_play_release.main, [*PLAY_ARGS, "--track", "alpha", "--mode", "submit"], transport, self.ENV
        )
        self.assertEqual(code, 0)
        self.assertIn("alpha トラック（versionCode 14） へ提出しました", log.replace("）へ", "） へ"))
        self.assertIn("✅", summary)

    def test_production_blocked_before_any_network_call(self):
        transport = self.transport()
        code, log, summary = self.execute(
            submit_play_release.main, [*PLAY_ARGS, "--track", "production", "--mode", "submit"], transport, self.ENV
        )
        self.assertEqual(code, 1)
        self.assertEqual(transport.calls, [])
        self.assertIn("本番", log)
        self.assertIn("versionCode 14", summary)

    def test_production_enabled_by_environment_variable(self):
        transport = self.transport()
        env = {**self.ENV, "PLAY_PRODUCTION_SUBMISSION_ENABLED": "true"}
        code, _, _ = self.execute(
            submit_play_release.main, [*PLAY_ARGS, "--track", "production", "--mode", "submit"], transport, env
        )
        self.assertEqual(code, 0)

    def test_secrets_never_appear_in_output(self):
        transport = self.transport()
        _, log, summary = self.execute(submit_play_release.main, [*PLAY_ARGS, "--mode", "submit"], transport, self.ENV)
        for secret in ("ya29.SECRET-ACCESS-TOKEN", "PRIVATE KEY", "bot@example.iam.gserviceaccount.com"):
            self.assertNotIn(secret, log)
            self.assertNotIn(secret, summary)

    def test_in_review_changes_are_reported_as_failure_without_cancelling(self):
        in_review = json_response(
            400,
            {"error": {"code": 400, "message": "in review", "details": [{"reason": "CHANGES_ALREADY_IN_REVIEW"}]}},
        )
        transport = self.transport(commit_response=in_review)
        code, log, _ = self.execute(submit_play_release.main, [*PLAY_ARGS, "--mode", "submit"], transport, self.ENV)
        self.assertEqual(code, 1)
        self.assertIn("取り消していません", log)

    def test_workflow_command_in_release_notes_is_not_interpreted(self):
        transport = self.transport()
        args = ["--package-name", PACKAGE, "--version-code", "14", "--release-notes-ja", "::add-mask::x\\n::error::y"]
        _, log, summary = self.execute(submit_play_release.main, args, transport, self.ENV)
        for line in log.splitlines():
            self.assertFalse(line.startswith("::add-mask::"), line)
        self.assertNotIn("::error::y", summary.replace("::error title", ""))

    def test_dry_run_sends_translated_notes_and_skips_blank_ones(self):
        transport = self.transport()
        args = [*PLAY_ARGS, "--release-notes-en", "One\\nTwo", "--release-notes-ko", "", "--release-notes-zh-cn", "  ",
                "--release-notes-zh-tw", "台灣", "--release-notes-zh-hk", "香港"]
        code, _, _ = self.execute(submit_play_release.main, args, transport, self.ENV)
        self.assertEqual(code, 0)
        self.assertFalse(any(call.path.endswith(":commit") for call in transport.calls))
        put = next(call for call in transport.calls if call.method == "PUT")
        notes = put.json()["releases"][0]["releaseNotes"]
        self.assertEqual([note["language"] for note in notes], ["ja-JP", "en-US", "zh-TW", "zh-HK"])
        self.assertEqual(notes[1]["text"], "One\nTwo")

    def test_too_long_translation_fails_before_any_network_call(self):
        transport = self.transport()
        args = [*PLAY_ARGS, "--release-notes-ko", "가" * 501]
        code, log, _ = self.execute(submit_play_release.main, args, transport, self.ENV)
        self.assertEqual(code, 1)
        self.assertEqual(transport.calls, [])
        self.assertIn("ko-KR", log)


class PlayWorkflowTest(unittest.TestCase):
    """ワークフローの入力欄が、スクリプトの言語ごとの引数へ漏れなく渡ること。"""

    def test_workflow_passes_every_language_to_the_script(self):
        root = Path(__file__).resolve().parents[2]
        workflow = (root / ".github/workflows/android-review-submit.yml").read_text(encoding="utf-8")
        for suffix in ("ja", "en", "ko", "zh_cn", "zh_tw", "zh_hk"):
            with self.subTest(language=suffix):
                variable = f"RELEASE_NOTES_{suffix.upper()}"
                self.assertIn(f"      release_notes_{suffix}:\n", workflow)
                self.assertIn(f"{variable}: ${{{{ inputs.release_notes_{suffix} }}}}", workflow)
                self.assertIn(f'--release-notes-{suffix.replace("_", "-")} "${variable}"', workflow)


if __name__ == "__main__":
    unittest.main()
