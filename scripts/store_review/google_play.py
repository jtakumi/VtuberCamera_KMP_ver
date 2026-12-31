"""Google Play Developer API（edits）で、アップロード済み AAB をトラックのリリースに割り当てる。

方針:
- 対象は versionCode で明示する。AAB のアップロード自体はこのスクリプトでは行わない
  （署名済み AAB が Play Console に登録済みであることを検証する）。
- 本番トラックは、本番アクセス承認後に `allow_production` を有効にするまで拒否する。
- 審査中の変更を取り消さない。commit は `changesInReviewBehavior=ERROR_IF_IN_REVIEW` を必ず付ける
  （未指定の既定は審査中の変更をキャンセルして再提出する）。
- 進行中・停止中の段階的公開や、別の下書きリリースを上書きしない。
- 事前確認（dry-run）では commit しない。作成した編集は検証後に削除する。
"""

from __future__ import annotations

import json
import re
import time
from dataclasses import dataclass, field
from urllib.parse import quote, urlencode

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding, rsa

from .common import (
    ApiError,
    Report,
    StoreReviewError,
    Transport,
    base64url,
    json_bytes,
    mask,
)

TOKEN_URL = "https://oauth2.googleapis.com/token"
API_ROOT = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications"
SCOPE = "https://www.googleapis.com/auth/androidpublisher"

TEST_TRACKS = ("internal", "alpha", "beta")
PRODUCTION_TRACK = "production"
ALLOWED_TRACKS = (*TEST_TRACKS, PRODUCTION_TRACK)
RELEASE_NOTES_LANGUAGE = "ja-JP"
# 任意で追加できる言語。アプリが対応している言語の Google Play 上のコード。
TRANSLATED_RELEASE_NOTES_LANGUAGES = ("en-US", "ko-KR", "zh-CN", "zh-TW", "zh-HK")
RELEASE_NOTES_MAX_CHARS = 500  # Google Play のリリースノートは 1 言語あたり 500 文字まで。

ALREADY_IN_REVIEW_REASON = "CHANGES_ALREADY_IN_REVIEW"


@dataclass(frozen=True)
class ServiceAccount:
    client_email: str
    private_key_pem: str


def parse_service_account(raw_json: str) -> ServiceAccount:
    try:
        data = json.loads(raw_json)
        client_email = data["client_email"]
        private_key = data["private_key"]
    except (json.JSONDecodeError, KeyError, TypeError):
        raise StoreReviewError("PLAY_SERVICE_ACCOUNT_JSON をサービスアカウントの JSON キーとして読み込めませんでした") from None
    if not isinstance(client_email, str) or not isinstance(private_key, str):
        raise StoreReviewError("PLAY_SERVICE_ACCOUNT_JSON の client_email / private_key が文字列ではありません")
    return ServiceAccount(client_email, private_key)


def make_assertion(account: ServiceAccount, *, now: float | None = None, lifetime_seconds: int = 3000) -> str:
    """OAuth のアクセストークン取得用 JWT（RS256）を作る。"""
    issued_at = int(now if now is not None else time.time())
    header = {"alg": "RS256", "typ": "JWT"}
    payload = {
        "iss": account.client_email,
        "scope": SCOPE,
        "aud": TOKEN_URL,
        "iat": issued_at,
        "exp": issued_at + lifetime_seconds,
    }
    signing_input = f"{base64url(json_bytes(header))}.{base64url(json_bytes(payload))}".encode("ascii")
    try:
        private_key = serialization.load_pem_private_key(account.private_key_pem.encode("utf-8"), password=None)
    except (ValueError, TypeError):
        raise StoreReviewError("サービスアカウントの private_key を読み込めませんでした") from None
    if not isinstance(private_key, rsa.RSAPrivateKey):
        raise StoreReviewError("サービスアカウントの private_key が RSA 鍵ではありません")
    signature = private_key.sign(signing_input, padding.PKCS1v15(), hashes.SHA256())
    return f"{signing_input.decode('ascii')}.{base64url(signature)}"


def fetch_access_token(transport: Transport, account: ServiceAccount, *, now: float | None = None) -> str:
    assertion = make_assertion(account, now=now)
    mask(assertion)
    body = urlencode(
        {"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion": assertion}
    ).encode("ascii")
    response = transport.request(
        "POST", TOKEN_URL, {"Content-Type": "application/x-www-form-urlencoded", "Accept": "application/json"}, body
    )
    try:
        parsed = response.json()
    except StoreReviewError:
        parsed = {}
    token = parsed.get("access_token")
    if not 200 <= response.status < 300 or not isinstance(token, str) or not token:
        detail = parsed.get("error_description") or parsed.get("error") or "アクセストークンを取得できませんでした"
        raise ApiError(response.status, f"Google の認証に失敗しました: {detail}")
    mask(token)
    return token


def _parse_error(status: int, body: dict) -> ApiError:
    error = body.get("error")
    if not isinstance(error, dict):
        return ApiError(status, "Google Play Developer API がエラーを返しました")
    reason = None
    for detail in error.get("details") or []:
        if isinstance(detail, dict) and detail.get("reason"):
            reason = str(detail["reason"])
            break
    return ApiError(status, str(error.get("message") or error.get("status") or "エラー"), reason)


class PlayClient:
    """edits API の薄いラッパー。`allow_commit` が False のときは commit できない。"""

    def __init__(self, transport: Transport, access_token: str, package_name: str, *, allow_commit: bool) -> None:
        self._transport = transport
        self._token = access_token
        self._package = quote(package_name, safe="")
        self.allow_commit = allow_commit

    def _call(self, method: str, path: str, *, params: dict[str, str] | None = None, body: object = None) -> dict:
        url = f"{API_ROOT}/{self._package}{path}"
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

    def create_edit(self) -> str:
        edit_id = self._call("POST", "/edits", body={}).get("id")
        if not edit_id:
            raise StoreReviewError("編集（edit）の作成に失敗しました（応答に ID がありません）")
        return str(edit_id)

    def list_bundle_version_codes(self, edit_id: str) -> list[int]:
        bundles = self._call("GET", f"/edits/{quote(edit_id, safe='')}/bundles").get("bundles") or []
        return sorted(int(bundle["versionCode"]) for bundle in bundles if "versionCode" in bundle)

    def get_track_releases(self, edit_id: str, track: str) -> list[dict]:
        try:
            return self._call("GET", f"/edits/{quote(edit_id, safe='')}/tracks/{quote(track, safe='')}").get("releases") or []
        except ApiError as error:
            if error.status == 404:  # まだリリースが無いトラック
                return []
            raise

    def update_track(self, edit_id: str, track: str, releases: list[dict]) -> None:
        self._call(
            "PUT",
            f"/edits/{quote(edit_id, safe='')}/tracks/{quote(track, safe='')}",
            body={"track": track, "releases": releases},
        )

    def validate(self, edit_id: str) -> None:
        self._call("POST", f"/edits/{quote(edit_id, safe='')}:validate")

    def commit(self, edit_id: str) -> None:
        if not self.allow_commit:
            raise StoreReviewError("事前確認モードでは commit（提出）を行いません")
        self._call(
            "POST",
            f"/edits/{quote(edit_id, safe='')}:commit",
            # 既定は審査中の変更をキャンセルして再提出するため、必ずエラーにする。
            params={"changesInReviewBehavior": "ERROR_IF_IN_REVIEW"},
        )

    def delete_edit(self, edit_id: str) -> None:
        self._call("DELETE", f"/edits/{quote(edit_id, safe='')}")


@dataclass(frozen=True)
class ReleaseRequest:
    package_name: str
    version_code: int
    track: str
    release_notes_ja: str
    submit: bool
    allow_production: bool
    # 言語コード -> 本文。空文字の言語は送らない。
    translated_release_notes: dict[str, str] = field(default_factory=dict)

    def release_notes(self) -> dict[str, str]:
        """Play に送るリリースノート。日本語が先頭で、残りは固定の順。"""
        translated = {
            language: self.translated_release_notes[language]
            for language in TRANSLATED_RELEASE_NOTES_LANGUAGES
            if self.translated_release_notes.get(language)
        }
        return {RELEASE_NOTES_LANGUAGE: self.release_notes_ja, **translated}


def normalize_release_notes(raw: str) -> str:
    """workflow_dispatch の入力は 1 行なので、`\\n` を改行として扱う。"""
    return raw.replace("\\r\\n", "\n").replace("\\n", "\n").strip()


def parse_version_code(raw: str) -> int:
    if not re.fullmatch(r"[1-9][0-9]{0,9}", raw.strip()):
        raise StoreReviewError(f"versionCode は正の整数で指定してください: {raw!r}")
    value = int(raw.strip())
    if value > 2_100_000_000:
        raise StoreReviewError("versionCode が大きすぎます（上限 2100000000）")
    return value


def validate_request(request: ReleaseRequest) -> None:
    if request.track not in ALLOWED_TRACKS:
        raise StoreReviewError(f"トラックは {', '.join(ALLOWED_TRACKS)} のいずれかを指定してください: {request.track!r}")
    if request.track == PRODUCTION_TRACK and not request.allow_production:
        raise StoreReviewError(
            "本番トラックへの提出は無効です。Google Play の本番アクセス承認後に、"
            "Environment の変数 PLAY_PRODUCTION_SUBMISSION_ENABLED を true にしてください"
        )
    if not request.release_notes_ja:
        raise StoreReviewError("日本語のリリースノートを指定してください")
    unsupported = sorted(set(request.translated_release_notes) - set(TRANSLATED_RELEASE_NOTES_LANGUAGES))
    if unsupported:
        raise StoreReviewError(f"対応していないリリースノートの言語です: {', '.join(unsupported)}")
    for language, notes in request.release_notes().items():
        if len(notes) > RELEASE_NOTES_MAX_CHARS:
            raise StoreReviewError(
                f"{language} のリリースノートは {RELEASE_NOTES_MAX_CHARS} 文字以内にしてください（現在 {len(notes)} 文字）"
            )


def plan_track_update(current_releases: list[dict], version_code: int, track: str) -> tuple[bool, list[str]]:
    """現在のトラックを確認し、(既に公開済みか, 置き換わる既存リリースの説明) を返す。

    トラックの更新は releases を丸ごと置き換えるため、置き換えると不都合なリリースが
    あれば StoreReviewError で止める。
    """
    code = str(version_code)
    replaced: list[str] = []
    for release in current_releases:
        status = release.get("status")
        codes = [str(c) for c in release.get("versionCodes") or []]
        label = f"versionCode {', '.join(codes) or '(なし)'}（{status}）"
        if code in codes and status == "completed":
            return True, []
        if status in ("inProgress", "halted"):
            raise StoreReviewError(f"トラック {track} に段階的公開中または停止中のリリースがあるため、上書きせず中止しました: {label}")
        if status == "draft" and codes != [code]:
            raise StoreReviewError(f"トラック {track} に別の下書きリリースがあるため、上書きせず中止しました: {label}")
        if status == "completed" and any(c.isdigit() and int(c) > version_code for c in codes):
            raise StoreReviewError(f"トラック {track} には既に新しい versionCode があります: {label}")
        replaced.append(label)
    return False, replaced


def run(client: PlayClient, request: ReleaseRequest, report: Report) -> str:
    """検証し、`request.submit` のときだけ commit する。失敗時は StoreReviewError を送出する。

    戻り値: "submitted"（提出した） / "validated"（事前確認のみ） / "already-released"（公開済みで何もしなかった）。
    """
    validate_request(request)
    report.row("パッケージ", request.package_name)
    report.row("トラック", request.track)
    report.row("versionCode", request.version_code)
    report.row("リリースノート", "、".join(f"{language} {len(text)} 文字" for language, text in request.release_notes().items()))

    edit_id = client.create_edit()
    committed = False
    try:
        available = client.list_bundle_version_codes(edit_id)
        if request.version_code not in available:
            recent = ", ".join(str(c) for c in available[-5:]) or "なし"
            raise StoreReviewError(
                f"versionCode {request.version_code} の AAB が Google Play に見つかりません"
                f"（登録済みの直近の versionCode: {recent}）。署名済み AAB を先にアップロードしてください"
            )
        report.step(f"AAB を確認: versionCode {request.version_code}")

        current = client.get_track_releases(edit_id, request.track)
        already_released, replaced = plan_track_update(current, request.version_code, request.track)
        if already_released:
            report.row("モード", "submit" if request.submit else "dry-run（提出していません）")
            report.step(f"versionCode {request.version_code} は既にトラック {request.track} で公開済みのため、何もしません")
            return "already-released"
        if replaced:
            report.step("トラックの現在のリリース（新しいリリースに置き換わります）: " + " / ".join(replaced))

        client.update_track(
            edit_id,
            request.track,
            [
                {
                    "versionCodes": [str(request.version_code)],
                    "status": "completed",
                    "releaseNotes": [
                        {"language": language, "text": text} for language, text in request.release_notes().items()
                    ],
                }
            ],
        )
        client.validate(edit_id)
        report.step(f"トラック {request.track} のリリース内容を検証しました")

        if not request.submit:
            report.row("モード", "dry-run（提出していません）")
            report.step("事前確認のみ。commit は行わず、作成した編集は破棄します")
            return "validated"

        report.row("モード", "submit")
        try:
            client.commit(edit_id)
        except ApiError as error:
            if error.reason == ALREADY_IN_REVIEW_REASON:
                raise StoreReviewError(
                    "審査中の変更があるため提出を中止しました。審査中の変更は取り消していません。"
                    "審査の完了後、または Play Console で取り下げてから再実行してください"
                ) from None
            raise
        committed = True
        report.step(f"トラック {request.track} へ提出しました（versionCode {request.version_code}）")
        return "submitted"
    finally:
        if not committed:
            try:
                client.delete_edit(edit_id)
            except StoreReviewError as error:
                report.warn(f"作成した編集の削除に失敗しました（自動で失効します）: {error}")


def build_client(transport: Transport, account: ServiceAccount, package_name: str, *, allow_commit: bool) -> PlayClient:
    token = fetch_access_token(transport, account)
    return PlayClient(transport, token, package_name, allow_commit=allow_commit)
