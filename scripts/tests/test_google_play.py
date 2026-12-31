from __future__ import annotations

import base64
import json
import unittest

from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric import padding

from store_review import google_play
from store_review.common import ApiError, HttpResponse, StoreReviewError

from .fakes import FakeTransport, json_response, new_report, rsa_private_key, service_account_json

PACKAGE = "io.example.app"
NOTES = "新機能を追加しました。\n不具合を修正しました。"


def make_handler(*, bundles=(13, 14), releases=None, commit_response=None, validate_response=None):
    def handler(call):
        edits = f"/androidpublisher/v3/applications/{PACKAGE}/edits"
        if call.path == edits and call.method == "POST":
            return json_response(200, {"id": "edit-1"})
        if call.path == f"{edits}/edit-1/bundles":
            return json_response(200, {"bundles": [{"versionCode": code} for code in bundles]})
        if call.path.startswith(f"{edits}/edit-1/tracks/"):
            if call.method == "GET":
                return json_response(200, {"releases": releases or []})
            return json_response(200, {})
        if call.path == f"{edits}/edit-1:validate":
            return validate_response or json_response(200, {"id": "edit-1"})
        if call.path == f"{edits}/edit-1:commit":
            return commit_response or json_response(200, {"id": "edit-1"})
        if call.path == f"{edits}/edit-1" and call.method == "DELETE":
            return json_response(204)
        return json_response(404, {"error": {"code": 404, "message": f"unexpected {call.method} {call.path}"}})

    return handler


def make_request(**overrides):
    values = dict(
        package_name=PACKAGE,
        version_code=14,
        track="internal",
        release_notes_ja=NOTES,
        submit=False,
        allow_production=False,
    )
    values.update(overrides)
    return google_play.ReleaseRequest(**values)


def run_flow(handler, request):
    transport = FakeTransport(handler)
    client = google_play.PlayClient(transport, "access-token", PACKAGE, allow_commit=request.submit)
    report, _ = new_report()
    outcome = google_play.run(client, request, report)
    return transport, report, outcome


def paths(transport):
    return [(call.method, call.path.rsplit("/applications/", 1)[1]) for call in transport.calls]


class DryRunTest(unittest.TestCase):
    def test_validates_without_commit_and_discards_the_edit(self):
        transport, _, outcome = run_flow(make_handler(), make_request())
        self.assertEqual(outcome, "validated")
        self.assertFalse(any(call.path.endswith(":commit") for call in transport.calls))
        self.assertEqual(
            paths(transport),
            [
                ("POST", f"{PACKAGE}/edits"),
                ("GET", f"{PACKAGE}/edits/edit-1/bundles"),
                ("GET", f"{PACKAGE}/edits/edit-1/tracks/internal"),
                ("PUT", f"{PACKAGE}/edits/edit-1/tracks/internal"),
                ("POST", f"{PACKAGE}/edits/edit-1:validate"),
                ("DELETE", f"{PACKAGE}/edits/edit-1"),
            ],
        )

    def test_track_update_body(self):
        transport, _, _ = run_flow(make_handler(), make_request())
        put = next(call for call in transport.calls if call.method == "PUT")
        self.assertEqual(
            put.json(),
            {
                "track": "internal",
                "releases": [
                    {
                        "versionCodes": ["14"],
                        "status": "completed",
                        "releaseNotes": [{"language": "ja-JP", "text": NOTES}],
                    }
                ],
            },
        )

    def test_commit_is_refused_by_the_client(self):
        client = google_play.PlayClient(FakeTransport(make_handler()), "t", PACKAGE, allow_commit=False)
        with self.assertRaises(StoreReviewError):
            client.commit("edit-1")

    def test_missing_version_code(self):
        transport = FakeTransport(make_handler(bundles=(10, 11, 12)))
        client = google_play.PlayClient(transport, "t", PACKAGE, allow_commit=False)
        report, _ = new_report()
        with self.assertRaises(StoreReviewError) as raised:
            google_play.run(client, make_request(), report)
        self.assertIn("versionCode 14", str(raised.exception))
        self.assertFalse(any(call.method == "PUT" for call in transport.calls))
        self.assertEqual(transport.calls[-1].method, "DELETE")

    def test_validation_failure_discards_the_edit(self):
        bad = json_response(400, {"error": {"code": 400, "message": "Version code 14 is too low"}})
        transport = FakeTransport(make_handler(validate_response=bad))
        client = google_play.PlayClient(transport, "t", PACKAGE, allow_commit=True)
        report, _ = new_report()
        with self.assertRaises(ApiError):
            google_play.run(client, make_request(submit=True), report)
        self.assertEqual(transport.calls[-1].method, "DELETE")
        self.assertFalse(any(call.path.endswith(":commit") for call in transport.calls))


class SubmitTest(unittest.TestCase):
    def test_commit_never_cancels_changes_in_review(self):
        transport, _, outcome = run_flow(make_handler(), make_request(submit=True))
        self.assertEqual(outcome, "submitted")
        commit = next(call for call in transport.calls if call.path.endswith(":commit"))
        self.assertEqual(commit.query, {"changesInReviewBehavior": "ERROR_IF_IN_REVIEW"})
        self.assertNotIn("changesNotSentForReview", commit.url)
        # 提出済みの編集は削除しない。
        self.assertFalse(any(call.method == "DELETE" for call in transport.calls))

    def test_changes_already_in_review_aborts_without_cancelling(self):
        in_review = json_response(
            400,
            {
                "error": {
                    "code": 400,
                    "message": "You already have changes in review.",
                    "status": "FAILED_PRECONDITION",
                    "details": [{"@type": "type.googleapis.com/google.rpc.ErrorInfo", "reason": "CHANGES_ALREADY_IN_REVIEW"}],
                }
            },
        )
        transport = FakeTransport(make_handler(commit_response=in_review))
        client = google_play.PlayClient(transport, "t", PACKAGE, allow_commit=True)
        report, _ = new_report()
        with self.assertRaises(StoreReviewError) as raised:
            google_play.run(client, make_request(submit=True), report)
        self.assertIn("取り消していません", str(raised.exception))
        commits = [call for call in transport.calls if call.path.endswith(":commit")]
        self.assertEqual(len(commits), 1)
        self.assertEqual(commits[0].query["changesInReviewBehavior"], "ERROR_IF_IN_REVIEW")
        self.assertEqual(transport.calls[-1].method, "DELETE")  # 自分の編集だけ破棄する

    def test_other_commit_errors_propagate(self):
        failure = json_response(403, {"error": {"code": 403, "message": "The caller does not have permission"}})
        transport = FakeTransport(make_handler(commit_response=failure))
        client = google_play.PlayClient(transport, "t", PACKAGE, allow_commit=True)
        report, _ = new_report()
        with self.assertRaises(ApiError) as raised:
            google_play.run(client, make_request(submit=True), report)
        self.assertEqual(raised.exception.status, 403)


class TrackGuardTest(unittest.TestCase):
    def test_production_is_disabled_until_enabled(self):
        transport = FakeTransport(make_handler())
        client = google_play.PlayClient(transport, "t", PACKAGE, allow_commit=True)
        report, _ = new_report()
        for submit in (False, True):
            with self.subTest(submit=submit), self.assertRaises(StoreReviewError) as raised:
                google_play.run(client, make_request(track="production", submit=submit), report)
            self.assertIn("本番", str(raised.exception))
        self.assertEqual(transport.calls, [])

    def test_production_allowed_when_enabled(self):
        transport, _, outcome = run_flow(make_handler(), make_request(track="production", submit=True, allow_production=True))
        self.assertEqual(outcome, "submitted")
        self.assertTrue(any(call.path.endswith("/tracks/production") for call in transport.calls))

    def test_unknown_track(self):
        with self.assertRaises(StoreReviewError):
            google_play.validate_request(make_request(track="staging"))

    def test_rollout_in_progress_is_never_overwritten(self):
        for status in ("inProgress", "halted"):
            with self.subTest(status=status):
                releases = [{"status": status, "versionCodes": ["12"], "userFraction": 0.2}]
                transport = FakeTransport(make_handler(releases=releases))
                client = google_play.PlayClient(transport, "t", PACKAGE, allow_commit=True)
                report, _ = new_report()
                with self.assertRaises(StoreReviewError):
                    google_play.run(client, make_request(submit=True), report)
                self.assertFalse(any(call.method == "PUT" for call in transport.calls))

    def test_other_draft_is_not_overwritten_but_same_draft_is(self):
        other = [{"status": "draft", "versionCodes": ["13"]}]
        transport = FakeTransport(make_handler(releases=other))
        client = google_play.PlayClient(transport, "t", PACKAGE, allow_commit=False)
        with self.assertRaises(StoreReviewError):
            google_play.run(client, make_request(), new_report()[0])
        same = [{"status": "draft", "versionCodes": ["14"]}]
        _, _, outcome = run_flow(make_handler(releases=same), make_request())
        self.assertEqual(outcome, "validated")

    def test_older_completed_release_is_replaced(self):
        releases = [{"status": "completed", "versionCodes": ["13"]}]
        _, report, outcome = run_flow(make_handler(releases=releases), make_request(submit=True))
        self.assertEqual(outcome, "submitted")
        self.assertTrue(any("置き換わります" in step for step in report.steps))

    def test_newer_completed_release_blocks_downgrade(self):
        releases = [{"status": "completed", "versionCodes": ["20"]}]
        with self.assertRaises(StoreReviewError):
            run_flow(make_handler(releases=releases), make_request())

    def test_already_released_is_a_no_op(self):
        releases = [{"status": "completed", "versionCodes": ["14"]}]
        transport, _, outcome = run_flow(make_handler(releases=releases), make_request(submit=True))
        self.assertEqual(outcome, "already-released")
        self.assertFalse(any(call.method == "PUT" or call.path.endswith(":commit") for call in transport.calls))

    def test_empty_track_404_is_treated_as_no_releases(self):
        base = make_handler()

        def handler(call):
            if call.method == "GET" and "/tracks/" in call.path:
                return json_response(404, {"error": {"code": 404, "message": "Track not found"}})
            return base(call)

        _, _, outcome = run_flow(handler, make_request())
        self.assertEqual(outcome, "validated")


class InputTest(unittest.TestCase):
    def test_release_notes_rules(self):
        with self.assertRaises(StoreReviewError):
            google_play.validate_request(make_request(release_notes_ja=""))
        with self.assertRaises(StoreReviewError):
            google_play.validate_request(make_request(release_notes_ja="あ" * 501))
        google_play.validate_request(make_request(release_notes_ja="あ" * 500))

    def test_literal_backslash_n_becomes_newline(self):
        self.assertEqual(google_play.normalize_release_notes("1行目\\n2行目 "), "1行目\n2行目")

    def test_version_code_parsing(self):
        self.assertEqual(google_play.parse_version_code(" 14 "), 14)
        for bad in ("0", "-1", "1.5", "abc", "", "99999999999"):
            with self.subTest(bad=bad), self.assertRaises(StoreReviewError):
                google_play.parse_version_code(bad)


class TranslatedReleaseNotesTest(unittest.TestCase):
    def sent_notes(self, **overrides):
        transport, _, _ = run_flow(make_handler(), make_request(**overrides))
        put = next(call for call in transport.calls if call.method == "PUT")
        return put.json()["releases"][0]["releaseNotes"]

    def test_each_language_is_sent_after_japanese_in_a_fixed_order(self):
        translated = {"zh-HK": "香港", "zh-TW": "台灣", "zh-CN": "简体", "ko-KR": "한국어", "en-US": "English"}

        self.assertEqual(
            self.sent_notes(translated_release_notes=translated),
            [
                {"language": "ja-JP", "text": NOTES},
                {"language": "en-US", "text": "English"},
                {"language": "ko-KR", "text": "한국어"},
                {"language": "zh-CN", "text": "简体"},
                {"language": "zh-TW", "text": "台灣"},
                {"language": "zh-HK", "text": "香港"},
            ],
        )

    def test_languages_without_text_are_not_sent(self):
        notes = self.sent_notes(translated_release_notes={"en-US": "English", "ko-KR": ""})

        self.assertEqual([note["language"] for note in notes], ["ja-JP", "en-US"])

    def test_length_limit_applies_to_each_language(self):
        google_play.validate_request(make_request(translated_release_notes={"en-US": "a" * 500}))
        with self.assertRaises(StoreReviewError) as raised:
            google_play.validate_request(make_request(translated_release_notes={"en-US": "a" * 501}))
        self.assertIn("en-US", str(raised.exception))

    def test_translations_do_not_replace_the_japanese_notes(self):
        with self.assertRaises(StoreReviewError):
            google_play.validate_request(make_request(release_notes_ja="", translated_release_notes={"en-US": "a"}))

    def test_unsupported_language_is_rejected(self):
        with self.assertRaises(StoreReviewError) as raised:
            google_play.validate_request(make_request(translated_release_notes={"fr-FR": "Bonjour"}))
        self.assertIn("fr-FR", str(raised.exception))

    def test_report_lists_each_language_without_the_text(self):
        _, report, _ = run_flow(make_handler(), make_request(translated_release_notes={"en-US": "secret words"}))

        row = dict(report.rows)["リリースノート"]
        self.assertIn("ja-JP", row)
        self.assertIn("en-US 12 文字", row)
        self.assertNotIn("secret", row)


class AuthTest(unittest.TestCase):
    def test_assertion_is_valid_rs256(self):
        account = google_play.parse_service_account(service_account_json())
        token = google_play.make_assertion(account, now=1_700_000_000)
        header, payload, signature = token.split(".")

        def decode(part):
            return base64.urlsafe_b64decode(part + "=" * (-len(part) % 4))

        self.assertEqual(json.loads(decode(header)), {"alg": "RS256", "typ": "JWT"})
        claims = json.loads(decode(payload))
        self.assertEqual(claims["iss"], "bot@example.iam.gserviceaccount.com")
        self.assertEqual(claims["scope"], "https://www.googleapis.com/auth/androidpublisher")
        self.assertEqual(claims["aud"], "https://oauth2.googleapis.com/token")
        rsa_private_key().public_key().verify(
            decode(signature), f"{header}.{payload}".encode(), padding.PKCS1v15(), hashes.SHA256()
        )

    def test_fetch_access_token(self):
        transport = FakeTransport(lambda call: json_response(200, {"access_token": "ya29.token", "expires_in": 3599}))
        account = google_play.parse_service_account(service_account_json())
        self.assertEqual(google_play.fetch_access_token(transport, account), "ya29.token")
        call = transport.calls[0]
        self.assertEqual(call.url, "https://oauth2.googleapis.com/token")
        self.assertIn(b"grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer", call.body)

    def test_auth_failure_does_not_leak_credentials(self):
        transport = FakeTransport(lambda call: json_response(400, {"error": "invalid_grant", "error_description": "Invalid JWT Signature."}))
        account = google_play.parse_service_account(service_account_json())
        with self.assertRaises(ApiError) as raised:
            google_play.fetch_access_token(transport, account)
        self.assertIn("Invalid JWT Signature", str(raised.exception))
        self.assertNotIn("PRIVATE KEY", str(raised.exception))

    def test_bad_service_account_json(self):
        for raw in ("not json", "{}", '{"client_email": 1, "private_key": 2}'):
            with self.subTest(raw=raw), self.assertRaises(StoreReviewError):
                google_play.parse_service_account(raw)

    def test_non_json_error_response(self):
        client = google_play.PlayClient(FakeTransport(lambda call: HttpResponse(502, b"<html>")), "t", PACKAGE, allow_commit=False)
        with self.assertRaises(ApiError) as raised:
            client.create_edit()
        self.assertEqual(raised.exception.status, 502)


if __name__ == "__main__":
    unittest.main()
