from __future__ import annotations

import base64
import json
import unittest

from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.asymmetric.utils import encode_dss_signature

from store_review import app_store
from store_review.common import ApiError, StoreReviewError

from .fakes import FakeTransport, ec_pem, ec_private_key, json_response, new_report

REQUEST = dict(bundle_id="io.example.app", version="1.0", build_number="13")


def make_handler(
    *,
    builds=None,
    versions=None,
    submissions=None,
    attached_build=None,
    submission_items=None,
):
    """App Store Connect の応答を返す偽ハンドラー。"""
    state = {
        "builds": builds
        if builds is not None
        else [{"id": "build-13", "attributes": {"version": "13", "processingState": "VALID", "expired": False, "usesNonExemptEncryption": False}}],
        "versions": versions
        if versions is not None
        else [
            {
                "id": "ver-1",
                "attributes": {
                    "versionString": "1.0",
                    "platform": "IOS",
                    "appVersionState": "PREPARE_FOR_SUBMISSION",
                    "releaseType": "AFTER_APPROVAL",
                },
            }
        ],
        "submissions": submissions or [],
        "items": submission_items or [],
    }

    def handler(call):
        path = call.path
        if call.method == "GET":
            if path == "/v1/apps":
                return json_response(200, {"data": [{"id": "app-1", "attributes": {"bundleId": call.query["filter[bundleId]"]}}]})
            if path == "/v1/builds":
                return json_response(200, {"data": state["builds"]})
            if path == "/v1/apps/app-1/appStoreVersions":
                return json_response(200, {"data": state["versions"]})
            if path == "/v1/apps/app-1/reviewSubmissions":
                return json_response(200, {"data": state["submissions"], "links": {}})
            if path.endswith("/relationships/build"):
                return json_response(200, {"data": {"type": "builds", "id": attached_build} if attached_build else None})
            if path.endswith("/items"):
                return json_response(200, {"data": state["items"], "links": {}})
        if call.method == "POST" and path == "/v1/reviewSubmissions":
            return json_response(201, {"data": {"type": "reviewSubmissions", "id": "sub-new"}})
        if call.method == "POST" and path == "/v1/reviewSubmissionItems":
            return json_response(201, {"data": {"type": "reviewSubmissionItems", "id": "item-1"}})
        if call.method == "PATCH":
            return json_response(204) if path.endswith("/relationships/build") else json_response(200, {"data": {}})
        return json_response(404, {"errors": [{"title": "Not Found", "detail": f"unexpected {call.method} {path}"}]})

    return handler


def run_flow(handler, *, submit: bool, **overrides):
    transport = FakeTransport(handler)
    client = app_store.AppStoreConnectClient(transport, "token", read_only=not submit)
    report, _ = new_report()
    request = app_store.SubmissionRequest(submit=submit, **{**REQUEST, **overrides})
    app_store.run(client, request, report)
    return transport, report


class DryRunTest(unittest.TestCase):
    def test_dry_run_only_reads(self):
        transport, report = run_flow(make_handler(), submit=False)
        self.assertEqual(transport.writes(), [])
        self.assertTrue(any("事前確認のみ" in step for step in report.steps))
        self.assertIn(("モード", "dry-run（提出していません）"), report.rows)

    def test_read_only_client_refuses_writes(self):
        client = app_store.AppStoreConnectClient(FakeTransport(make_handler()), "token", read_only=True)
        with self.assertRaises(StoreReviewError):
            client.post("/v1/reviewSubmissions", {})
        with self.assertRaises(StoreReviewError):
            client.patch("/v1/reviewSubmissions/x", {})

    def test_specified_build_is_looked_up_exactly(self):
        transport, _ = run_flow(make_handler(), submit=False)
        builds_call = next(call for call in transport.calls if call.path == "/v1/builds")
        self.assertEqual(builds_call.query["filter[version]"], "13")
        self.assertEqual(builds_call.query["filter[preReleaseVersion.version]"], "1.0")
        self.assertNotIn("sort", builds_call.query)

    def test_missing_build_is_an_error_not_latest_fallback(self):
        with self.assertRaises(StoreReviewError) as raised:
            run_flow(make_handler(builds=[]), submit=False)
        self.assertIn("最新版は自動選択しません", str(raised.exception))

    def test_build_still_processing(self):
        builds = [{"id": "b", "attributes": {"version": "13", "processingState": "PROCESSING", "expired": False}}]
        with self.assertRaises(StoreReviewError) as raised:
            run_flow(make_handler(builds=builds), submit=False)
        self.assertIn("PROCESSING", str(raised.exception))

    def test_expired_build(self):
        builds = [{"id": "b", "attributes": {"version": "13", "processingState": "VALID", "expired": True}}]
        with self.assertRaises(StoreReviewError):
            run_flow(make_handler(builds=builds), submit=False)

    def test_version_must_already_exist(self):
        with self.assertRaises(StoreReviewError) as raised:
            run_flow(make_handler(versions=[]), submit=False)
        self.assertIn("新規作成しません", str(raised.exception))

    def test_version_in_review_is_rejected(self):
        versions = [{"id": "v", "attributes": {"versionString": "1.0", "platform": "IOS", "appVersionState": "IN_REVIEW"}}]
        with self.assertRaises(StoreReviewError) as raised:
            run_flow(make_handler(versions=versions), submit=False)
        self.assertIn("IN_REVIEW", str(raised.exception))

    def test_legacy_app_store_state_attribute_is_understood(self):
        versions = [{"id": "ver-1", "attributes": {"versionString": "1.0", "platform": "IOS", "appStoreState": "PREPARE_FOR_SUBMISSION"}}]
        run_flow(make_handler(versions=versions), submit=False)

    def test_missing_export_compliance_is_a_warning(self):
        builds = [{"id": "b", "attributes": {"version": "13", "processingState": "VALID", "expired": False, "usesNonExemptEncryption": None}}]
        _, report = run_flow(make_handler(builds=builds), submit=False)
        self.assertEqual(len(report.warnings), 1)


class SubmitTest(unittest.TestCase):
    def test_submit_sequence(self):
        transport, report = run_flow(make_handler(), submit=True)
        writes = [(call.method, call.path) for call in transport.writes()]
        self.assertEqual(
            writes,
            [
                ("PATCH", "/v1/appStoreVersions/ver-1"),
                ("PATCH", "/v1/appStoreVersions/ver-1/relationships/build"),
                ("POST", "/v1/reviewSubmissions"),
                ("POST", "/v1/reviewSubmissionItems"),
                ("PATCH", "/v1/reviewSubmissions/sub-new"),
            ],
        )
        release_patch, build_patch, create, item, submit = transport.writes()
        # 公開方法は手動。それ以外の属性は送らない。
        self.assertEqual(release_patch.json()["data"]["attributes"], {"releaseType": "MANUAL"})
        self.assertEqual(build_patch.json()["data"], {"type": "builds", "id": "build-13"})
        self.assertEqual(create.json()["data"]["attributes"], {"platform": "IOS"})
        self.assertEqual(item.json()["data"]["relationships"]["appStoreVersion"]["data"]["id"], "ver-1")
        self.assertEqual(submit.json()["data"]["attributes"], {"submitted": True})
        self.assertIn(("モード", "submit"), report.rows)

    def test_does_not_touch_store_listing_screenshots_or_privacy(self):
        transport, _ = run_flow(make_handler(), submit=True)
        forbidden = ("Localization", "Screenshot", "appInfo", "Privacy", "appScreenshotSets", "appInformation")
        for call in transport.calls:
            self.assertFalse(any(word.lower() in call.path.lower() for word in forbidden), call.path)

    def test_already_manual_and_attached_are_not_patched_again(self):
        versions = [
            {
                "id": "ver-1",
                "attributes": {"versionString": "1.0", "platform": "IOS", "appVersionState": "PREPARE_FOR_SUBMISSION", "releaseType": "MANUAL"},
            }
        ]
        transport, _ = run_flow(make_handler(versions=versions, attached_build="build-13"), submit=True)
        self.assertEqual(
            [(call.method, call.path) for call in transport.writes()],
            [
                ("POST", "/v1/reviewSubmissions"),
                ("POST", "/v1/reviewSubmissionItems"),
                ("PATCH", "/v1/reviewSubmissions/sub-new"),
            ],
        )

    def test_resumes_unsubmitted_draft_submission(self):
        draft = [{"id": "sub-draft", "attributes": {"platform": "IOS", "state": "READY_FOR_REVIEW"}}]
        items = [{"id": "i", "relationships": {"appStoreVersion": {"data": {"type": "appStoreVersions", "id": "ver-1"}}}}]
        versions = [
            {
                "id": "ver-1",
                "attributes": {"versionString": "1.0", "platform": "IOS", "appVersionState": "READY_FOR_REVIEW", "releaseType": "MANUAL"},
            }
        ]
        transport, _ = run_flow(
            make_handler(versions=versions, submissions=draft, submission_items=items, attached_build="build-13"),
            submit=True,
        )
        self.assertEqual([(c.method, c.path) for c in transport.writes()], [("PATCH", "/v1/reviewSubmissions/sub-draft")])

    def test_active_submission_blocks_everything(self):
        for state in ("WAITING_FOR_REVIEW", "IN_REVIEW", "UNRESOLVED_ISSUES"):
            with self.subTest(state=state):
                active = [{"id": "s", "attributes": {"platform": "IOS", "state": state}}]
                transport = FakeTransport(make_handler(submissions=active))
                client = app_store.AppStoreConnectClient(transport, "token", read_only=False)
                report, _ = new_report()
                with self.assertRaises(StoreReviewError) as raised:
                    app_store.run(client, app_store.SubmissionRequest(submit=True, **REQUEST), report)
                self.assertIn("何も変更しませんでした", str(raised.exception))
                self.assertEqual(transport.writes(), [])

    def test_completed_past_submissions_do_not_block(self):
        past = [{"id": "s", "attributes": {"platform": "IOS", "state": "COMPLETE"}}]
        transport, _ = run_flow(make_handler(submissions=past), submit=True)
        self.assertEqual(len(transport.writes()), 5)


class ClientTest(unittest.TestCase):
    def test_api_error_message_has_status_and_details_only(self):
        body = {"errors": [{"title": "Conflict", "detail": "Missing export compliance"}]}
        client = app_store.AppStoreConnectClient(FakeTransport(lambda call: json_response(409, body)), "SECRET-TOKEN", read_only=False)
        with self.assertRaises(ApiError) as raised:
            client.get("/v1/apps")
        self.assertEqual(raised.exception.status, 409)
        self.assertIn("Missing export compliance", str(raised.exception))
        self.assertNotIn("SECRET-TOKEN", str(raised.exception))

    def test_non_json_error_body(self):
        from store_review.common import HttpResponse

        client = app_store.AppStoreConnectClient(FakeTransport(lambda call: HttpResponse(502, b"<html>bad gateway</html>")), "t", read_only=False)
        with self.assertRaises(ApiError) as raised:
            client.get("/v1/apps")
        self.assertEqual(raised.exception.status, 502)

    def test_refuses_foreign_hosts_in_pagination(self):
        pages = {"n": 0}

        def handler(call):
            pages["n"] += 1
            return json_response(200, {"data": [], "links": {"next": "https://evil.example.com/v1/next"}})

        client = app_store.AppStoreConnectClient(FakeTransport(handler), "t", read_only=False)
        with self.assertRaises(StoreReviewError):
            client.get_all("/v1/apps/app-1/reviewSubmissions")
        self.assertEqual(pages["n"], 1)

    def test_follows_next_links(self):
        def handler(call):
            if "cursor" in call.query:
                return json_response(200, {"data": [{"id": "2"}], "links": {}})
            return json_response(
                200, {"data": [{"id": "1"}], "links": {"next": "https://api.appstoreconnect.apple.com/v1/x?cursor=abc"}}
            )

        client = app_store.AppStoreConnectClient(FakeTransport(handler), "t", read_only=True)
        self.assertEqual([item["id"] for item in client.get_all("/v1/x")], ["1", "2"])


class TokenTest(unittest.TestCase):
    def _decode(self, token):
        header, payload, signature = token.split(".")

        def pad(part):
            return base64.urlsafe_b64decode(part + "=" * (-len(part) % 4))

        return json.loads(pad(header)), json.loads(pad(payload)), pad(signature), f"{header}.{payload}".encode()

    def test_es256_token_is_valid(self):
        credentials = app_store.AscCredentials("KEYID12345", "issuer-uuid", ec_pem())
        token = app_store.make_token(credentials, now=1_700_000_000)
        header, payload, signature, signing_input = self._decode(token)
        self.assertEqual(header, {"alg": "ES256", "kid": "KEYID12345", "typ": "JWT"})
        self.assertEqual(payload["iss"], "issuer-uuid")
        self.assertEqual(payload["aud"], "appstoreconnect-v1")
        self.assertLessEqual(payload["exp"] - payload["iat"], 20 * 60)
        self.assertEqual(len(signature), 64)
        r, s = int.from_bytes(signature[:32], "big"), int.from_bytes(signature[32:], "big")
        ec_private_key().public_key().verify(encode_dss_signature(r, s), signing_input, ec.ECDSA(hashes.SHA256()))

    def test_key_with_escaped_newlines_is_accepted(self):
        escaped = ec_pem().strip().replace("\n", "\\n")
        app_store.make_token(app_store.AscCredentials("K", "I", escaped))

    def test_invalid_key_message_does_not_leak_key(self):
        with self.assertRaises(StoreReviewError) as raised:
            app_store.make_token(app_store.AscCredentials("K", "I", "not-a-key-SECRET"))
        self.assertNotIn("SECRET", str(raised.exception))


if __name__ == "__main__":
    unittest.main()
