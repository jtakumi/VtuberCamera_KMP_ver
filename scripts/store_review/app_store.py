"""App Store Connect API で「アップロード済みのビルドを指定して審査提出」する。

方針:
- バージョンとビルド番号は必ず呼び出し側が指定する。最新版の自動選択はしない。
- 既存の App Store バージョン（掲載情報・スクリーンショット・プライバシー申告）は読み取るだけで、
  変更するのは「紐づけるビルド」と「公開方法を手動にする設定」だけ。
- 事前確認（dry-run）は GET しか発行しない。書き込みメソッドはクライアント側で拒否する。
"""

from __future__ import annotations

import time
from dataclasses import dataclass
from urllib.parse import quote, urlencode, urlparse

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.asymmetric.utils import decode_dss_signature

from .common import (
    ApiError,
    Report,
    StoreReviewError,
    Transport,
    base64url,
    json_bytes,
    mask,
)

API_HOST = "api.appstoreconnect.apple.com"
BASE_URL = f"https://{API_HOST}"
PLATFORM = "IOS"

# 審査提出の対象にできるバージョンの状態。READY_FOR_REVIEW は、提出前の下書き提出が残っている状態
# （前回の実行が途中で止まった場合など）で、再実行で続きから提出できるようにする。
SUBMITTABLE_VERSION_STATES = frozenset(
    {
        "PREPARE_FOR_SUBMISSION",
        "DEVELOPER_REJECTED",
        "REJECTED",
        "METADATA_REJECTED",
        "INVALID_BINARY",
        "READY_FOR_REVIEW",
    }
)
# これらの状態の提出が既にある間は、何も変更しない。
ACTIVE_SUBMISSION_STATES = frozenset(
    {"WAITING_FOR_REVIEW", "IN_REVIEW", "UNRESOLVED_ISSUES", "CANCELING", "COMPLETING"}
)


@dataclass(frozen=True)
class AscCredentials:
    key_id: str
    issuer_id: str
    private_key_pem: str


def normalize_private_key(raw: str) -> str:
    """Secret に改行が `\\n` の文字列として保存されていても読めるようにする。"""
    key = raw.strip()
    if "\\n" in key and "\n" not in key:
        key = key.replace("\\n", "\n")
    return key


def make_token(credentials: AscCredentials, *, now: float | None = None, lifetime_seconds: int = 600) -> str:
    """App Store Connect API 用の JWT（ES256）を作る。有効期限は上限の 20 分より短くする。"""
    issued_at = int(now if now is not None else time.time())
    header = {"alg": "ES256", "kid": credentials.key_id, "typ": "JWT"}
    payload = {
        "iss": credentials.issuer_id,
        "iat": issued_at,
        "exp": issued_at + lifetime_seconds,
        "aud": "appstoreconnect-v1",
    }
    signing_input = f"{base64url(json_bytes(header))}.{base64url(json_bytes(payload))}".encode("ascii")
    try:
        private_key = serialization.load_pem_private_key(
            normalize_private_key(credentials.private_key_pem).encode("utf-8"), password=None
        )
    except (ValueError, TypeError):
        raise StoreReviewError("ASC_PRIVATE_KEY を PEM 形式の秘密鍵として読み込めませんでした") from None
    if not isinstance(private_key, ec.EllipticCurvePrivateKey):
        raise StoreReviewError("ASC_PRIVATE_KEY が EC 秘密鍵ではありません（App Store Connect の .p8 を指定してください）")
    der_signature = private_key.sign(signing_input, ec.ECDSA(hashes.SHA256()))
    r, s = decode_dss_signature(der_signature)
    raw_signature = r.to_bytes(32, "big") + s.to_bytes(32, "big")
    return f"{signing_input.decode('ascii')}.{base64url(raw_signature)}"


def _parse_error(status: int, body: dict) -> ApiError:
    errors = body.get("errors")
    details: list[str] = []
    if isinstance(errors, list):
        for error in errors[:3]:
            if isinstance(error, dict):
                text = " / ".join(str(error[key]) for key in ("title", "detail") if error.get(key))
                if text:
                    details.append(text)
    return ApiError(status, "; ".join(details) or "App Store Connect API がエラーを返しました")


class AppStoreConnectClient:
    """JSON:API の薄いラッパー。`read_only` のときは GET 以外を送らない。"""

    def __init__(self, transport: Transport, token: str, *, read_only: bool) -> None:
        self._transport = transport
        self._token = token
        self.read_only = read_only

    def _call(self, method: str, path: str, *, params: dict[str, str] | None = None, body: object = None) -> dict:
        if self.read_only and method != "GET":
            raise StoreReviewError(f"事前確認モードでは書き込み（{method}）を行いません")
        url = path if path.startswith("https://") else f"{BASE_URL}{path}"
        if urlparse(url).hostname != API_HOST:
            raise StoreReviewError("App Store Connect API 以外のホストにはリクエストしません")
        if params:
            url = f"{url}?{urlencode(params)}"
        headers = {"Authorization": f"Bearer {self._token}", "Accept": "application/json"}
        payload = None
        if body is not None:
            headers["Content-Type"] = "application/json"
            payload = json_bytes(body)
        response = self._transport.request(method, url, headers, payload)
        succeeded = 200 <= response.status < 300
        try:
            parsed = response.json()
        except StoreReviewError:
            if succeeded:
                raise
            parsed = {}
        if not succeeded:
            raise _parse_error(response.status, parsed)
        return parsed

    def get(self, path: str, params: dict[str, str] | None = None) -> dict:
        return self._call("GET", path, params=params)

    def get_all(self, path: str, params: dict[str, str] | None = None) -> list[dict]:
        """`links.next` を辿って全件取得する。"""
        items: list[dict] = []
        page = self._call("GET", path, params=params)
        for _ in range(50):
            items.extend(page.get("data") or [])
            next_url = (page.get("links") or {}).get("next")
            if not next_url:
                return items
            page = self._call("GET", next_url)
        raise StoreReviewError("ページ数が多すぎるため取得を中止しました")

    def post(self, path: str, body: object) -> dict:
        return self._call("POST", path, body=body)

    def patch(self, path: str, body: object) -> dict:
        return self._call("PATCH", path, body=body)


@dataclass(frozen=True)
class SubmissionRequest:
    bundle_id: str
    version: str
    build_number: str
    submit: bool


def _attrs(resource: dict) -> dict:
    return resource.get("attributes") or {}


def _version_state(version: dict) -> str:
    # appStoreState は appVersionState に置き換えられた（非推奨）。どちらでも読めるようにする。
    attrs = _attrs(version)
    return str(attrs.get("appVersionState") or attrs.get("appStoreState") or "UNKNOWN")


def _find_app(client: AppStoreConnectClient, bundle_id: str) -> dict:
    apps = client.get("/v1/apps", {"filter[bundleId]": bundle_id, "limit": "10"}).get("data") or []
    matches = [app for app in apps if _attrs(app).get("bundleId") == bundle_id]
    if len(matches) != 1:
        raise StoreReviewError(f"Bundle ID {bundle_id} のアプリを App Store Connect で 1 件に特定できませんでした（{len(matches)} 件）")
    return matches[0]


def _find_build(client: AppStoreConnectClient, app_id: str, request: SubmissionRequest, report: Report) -> dict:
    builds = (
        client.get(
            "/v1/builds",
            {
                "filter[app]": app_id,
                "filter[preReleaseVersion.version]": request.version,
                "filter[version]": request.build_number,
                "limit": "10",
            },
        ).get("data")
        or []
    )
    matches = [build for build in builds if str(_attrs(build).get("version")) == request.build_number]
    label = f"バージョン {request.version} / ビルド {request.build_number}"
    if len(matches) != 1:
        raise StoreReviewError(
            f"{label} のビルドが App Store Connect に見つかりません（{len(matches)} 件）。"
            "アップロード済みか、バージョンとビルド番号が正しいかを確認してください。最新版は自動選択しません"
        )
    build = matches[0]
    state = _attrs(build).get("processingState")
    if state != "VALID":
        raise StoreReviewError(f"{label} のビルドは審査に提出できる状態ではありません（processingState={state}）")
    if _attrs(build).get("expired"):
        raise StoreReviewError(f"{label} のビルドは期限切れです")
    if "usesNonExemptEncryption" in _attrs(build) and _attrs(build)["usesNonExemptEncryption"] is None:
        report.warn("ビルドの輸出コンプライアンス（暗号化の使用有無）が未回答の可能性があります。提出時に拒否される場合があります")
    return build


def _find_version(client: AppStoreConnectClient, app_id: str, request: SubmissionRequest) -> dict:
    versions = (
        client.get(
            f"/v1/apps/{quote(app_id, safe='')}/appStoreVersions",
            {"filter[versionString]": request.version, "filter[platform]": PLATFORM, "limit": "10"},
        ).get("data")
        or []
    )
    matches = [
        version
        for version in versions
        if _attrs(version).get("versionString") == request.version and _attrs(version).get("platform") == PLATFORM
    ]
    if len(matches) != 1:
        raise StoreReviewError(
            f"App Store Connect にバージョン {request.version}（iOS）が見つかりません（{len(matches)} 件）。"
            "このスクリプトはバージョンを新規作成しません。掲載情報とあわせて App Store Connect で先に作成してください"
        )
    version = matches[0]
    state = _version_state(version)
    if state not in SUBMITTABLE_VERSION_STATES:
        raise StoreReviewError(f"バージョン {request.version} は審査に提出できる状態ではありません（状態: {state}）")
    return version


def _review_submissions(client: AppStoreConnectClient, app_id: str) -> list[dict]:
    submissions = client.get_all(f"/v1/apps/{quote(app_id, safe='')}/reviewSubmissions", {"limit": "200"})
    return [submission for submission in submissions if _attrs(submission).get("platform") == PLATFORM]


def _submission_has_version(client: AppStoreConnectClient, submission_id: str, version_id: str) -> bool:
    items = client.get_all(
        f"/v1/reviewSubmissions/{quote(submission_id, safe='')}/items",
        {"include": "appStoreVersion", "limit": "200"},
    )
    for item in items:
        related = ((item.get("relationships") or {}).get("appStoreVersion") or {}).get("data") or {}
        if related.get("id") == version_id:
            return True
    return False


def run(client: AppStoreConnectClient, request: SubmissionRequest, report: Report) -> None:
    """検証し、`request.submit` のときだけ審査へ提出する。失敗時は StoreReviewError を送出する。"""
    app = _find_app(client, request.bundle_id)
    app_id = app["id"]
    report.step(f"アプリを確認: {request.bundle_id}")

    build = _find_build(client, app_id, request, report)
    report.step(f"ビルドを確認: バージョン {request.version} / ビルド {request.build_number}（処理済み）")

    version = _find_version(client, app_id, request)
    version_id = version["id"]
    report.step(f"App Store バージョンを確認: {request.version}（状態: {_version_state(version)}）")
    report.row("提出するバージョン", request.version)
    report.row("提出するビルド番号", request.build_number)

    submissions = _review_submissions(client, app_id)
    active = [s for s in submissions if _attrs(s).get("state") in ACTIVE_SUBMISSION_STATES]
    if active:
        states = ", ".join(sorted({str(_attrs(s).get("state")) for s in active}))
        raise StoreReviewError(f"既に審査中または処理中の提出があるため、何も変更しませんでした（状態: {states}）")
    drafts = [s for s in submissions if _attrs(s).get("state") == "READY_FOR_REVIEW"]
    if len(drafts) > 1:
        raise StoreReviewError(f"提出前の下書き提出が {len(drafts)} 件あります。App Store Connect で整理してから再実行してください")
    draft = drafts[0] if drafts else None

    needs_manual_release = _attrs(version).get("releaseType") != "MANUAL"
    attached = (
        client.get(f"/v1/appStoreVersions/{quote(version_id, safe='')}/relationships/build").get("data") or {}
    ).get("id")
    needs_build_attach = attached != build["id"]

    planned = []
    if needs_manual_release:
        planned.append("公開方法を「手動で公開」に設定")
    if needs_build_attach:
        planned.append("ビルドをバージョンに紐づけ")
    planned.append("下書き提出を再利用" if draft else "審査提出を作成")
    planned.append("審査へ提出")

    if not request.submit:
        report.step("事前確認のみ（書き込みなし）。実行すると次を行います: " + " → ".join(planned))
        report.row("モード", "dry-run（提出していません）")
        return

    report.row("モード", "submit")
    if needs_manual_release:
        client.patch(
            f"/v1/appStoreVersions/{quote(version_id, safe='')}",
            {"data": {"type": "appStoreVersions", "id": version_id, "attributes": {"releaseType": "MANUAL"}}},
        )
        report.step("公開方法を「手動で公開」に設定")
    if needs_build_attach:
        client.patch(
            f"/v1/appStoreVersions/{quote(version_id, safe='')}/relationships/build",
            {"data": {"type": "builds", "id": build["id"]}},
        )
        report.step(f"ビルド {request.build_number} をバージョン {request.version} に紐づけ")

    if draft:
        submission_id = draft["id"]
        report.step("提出前の下書き提出を再利用")
    else:
        created = client.post(
            "/v1/reviewSubmissions",
            {
                "data": {
                    "type": "reviewSubmissions",
                    "attributes": {"platform": PLATFORM},
                    "relationships": {"app": {"data": {"type": "apps", "id": app_id}}},
                }
            },
        )
        submission_id = (created.get("data") or {}).get("id")
        if not submission_id:
            raise StoreReviewError("審査提出の作成に失敗しました（応答に ID がありません）")
        report.step("審査提出を作成")

    if not draft or not _submission_has_version(client, submission_id, version_id):
        client.post(
            "/v1/reviewSubmissionItems",
            {
                "data": {
                    "type": "reviewSubmissionItems",
                    "relationships": {
                        "reviewSubmission": {"data": {"type": "reviewSubmissions", "id": submission_id}},
                        "appStoreVersion": {"data": {"type": "appStoreVersions", "id": version_id}},
                    },
                }
            },
        )
        report.step("提出にバージョンを追加")

    client.patch(
        f"/v1/reviewSubmissions/{quote(submission_id, safe='')}",
        {"data": {"type": "reviewSubmissions", "id": submission_id, "attributes": {"submitted": True}}},
    )
    report.step("審査へ提出しました（審査通過後は手動で公開します）")


def build_client(transport: Transport, credentials: AscCredentials, *, read_only: bool) -> AppStoreConnectClient:
    token = make_token(credentials)
    mask(token)
    return AppStoreConnectClient(transport, token, read_only=read_only)
