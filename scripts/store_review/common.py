"""ストア審査提出スクリプト共通の部品（HTTP 層、エラー型、実行結果レポート）。"""

from __future__ import annotations

import base64
import json
import os
import sys
import urllib.error
import urllib.request
from dataclasses import dataclass
from typing import Mapping, Protocol, TextIO


class StoreReviewError(Exception):
    """想定内の失敗。メッセージは Actions のログにそのまま出して安全な内容にする。"""


class ApiError(StoreReviewError):
    """ストア API が 2xx 以外を返した。ヘッダーや認証情報は含めない。"""

    def __init__(self, status: int, message: str, reason: str | None = None) -> None:
        super().__init__(f"HTTP {status}: {message}")
        self.status = status
        self.message = message
        self.reason = reason


@dataclass(frozen=True)
class HttpResponse:
    status: int
    body: bytes

    def json(self) -> dict:
        if not self.body.strip():
            return {}
        try:
            parsed = json.loads(self.body)
        except json.JSONDecodeError:
            raise StoreReviewError(f"HTTP {self.status}: 応答が JSON ではありません") from None
        return parsed if isinstance(parsed, dict) else {"data": parsed}


class Transport(Protocol):
    """HTTP 通信の差し替え口。テストではモックを渡す。"""

    def request(
        self,
        method: str,
        url: str,
        headers: Mapping[str, str],
        body: bytes | None,
    ) -> HttpResponse: ...


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    """リダイレクトを追従しない（Authorization ヘッダーを別ホストへ送らないため）。"""

    def redirect_request(self, *args, **kwargs):  # type: ignore[override]
        return None


class UrllibTransport:
    def __init__(self, timeout: float = 30.0) -> None:
        self._timeout = timeout
        self._opener = urllib.request.build_opener(_NoRedirect)

    def request(
        self,
        method: str,
        url: str,
        headers: Mapping[str, str],
        body: bytes | None,
    ) -> HttpResponse:
        if not url.startswith("https://"):
            raise StoreReviewError("https 以外の URL にはリクエストしません")
        request = urllib.request.Request(url, data=body, method=method, headers=dict(headers))
        try:
            with self._opener.open(request, timeout=self._timeout) as response:
                return HttpResponse(response.status, response.read())
        except urllib.error.HTTPError as error:
            return HttpResponse(error.code, error.read())
        except urllib.error.URLError as error:
            raise StoreReviewError(f"ネットワークエラー: {error.reason}") from None
        except OSError as error:
            raise StoreReviewError(f"ネットワークエラー: {type(error).__name__}") from None


def base64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def json_bytes(value: object) -> bytes:
    return json.dumps(value, separators=(",", ":"), ensure_ascii=False).encode("utf-8")


def mask(value: str) -> None:
    """GitHub Actions のログ上で値をマスクする。実行時に生成したトークン用。"""
    if value and os.environ.get("GITHUB_ACTIONS") == "true":
        print(f"::add-mask::{value}", flush=True)


def _escape_command_data(value: str) -> str:
    return value.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def _escape_table_cell(value: str) -> str:
    return value.replace("|", "\\|").replace("\r", " ").replace("\n", " ")


class Report:
    """実行内容と結果をログと Actions のジョブサマリーに出す。

    ログの行は必ず記号付きの接頭辞から始める。ユーザー入力や API 応答に `::` で始まる
    文字列が含まれても、ワークフローコマンドとして解釈されないようにするため。
    """

    def __init__(
        self,
        title: str,
        *,
        stream: TextIO | None = None,
        summary_path: str | None = None,
    ) -> None:
        self.title = title
        self._stream = stream if stream is not None else sys.stdout
        self._summary_path = summary_path if summary_path is not None else os.environ.get("GITHUB_STEP_SUMMARY")
        self.rows: list[tuple[str, str]] = []
        self.steps: list[str] = []
        self.warnings: list[str] = []

    def row(self, label: str, value: object) -> None:
        self.rows.append((label, str(value)))

    def step(self, text: str) -> None:
        self.steps.append(text)
        print(f"- {text}", file=self._stream, flush=True)

    def warn(self, text: str) -> None:
        self.warnings.append(text)
        print(f"! {text}", file=self._stream, flush=True)

    def finish(self, ok: bool, headline: str) -> None:
        """結果を 1 回だけ出す。成功・失敗と対象番号が Actions の実行結果から読めるようにする。"""
        marker = "成功" if ok else "失敗"
        level = "notice" if ok else "error"
        print(
            f"::{level} title={_escape_command_data(self.title)}::{_escape_command_data(headline)}",
            file=self._stream,
            flush=True,
        )
        print(f"[{marker}] {headline}", file=self._stream, flush=True)
        for label, value in self.rows:
            print(f"    {label}: {value}", file=self._stream, flush=True)
        self._write_summary(ok, headline)

    def _write_summary(self, ok: bool, headline: str) -> None:
        if not self._summary_path:
            return
        lines = [f"## {self.title}", "", f"{'✅' if ok else '❌'} **{headline}**", ""]
        if self.rows:
            lines += ["| 項目 | 値 |", "| --- | --- |"]
            lines += [f"| {_escape_table_cell(label)} | {_escape_table_cell(value)} |" for label, value in self.rows]
            lines.append("")
        if self.steps:
            lines.append("### 実行内容")
            lines += [f"- {_escape_table_cell(step)}" for step in self.steps]
            lines.append("")
        if self.warnings:
            lines.append("### 警告")
            lines += [f"- {_escape_table_cell(warning)}" for warning in self.warnings]
            lines.append("")
        with open(self._summary_path, "a", encoding="utf-8") as summary:
            summary.write("\n".join(lines) + "\n")


def require_env(name: str, environ: Mapping[str, str] | None = None) -> str:
    value = (environ if environ is not None else os.environ).get(name, "")
    if not value.strip():
        raise StoreReviewError(f"環境変数 {name} が設定されていません（GitHub Environments の Secrets を確認してください）")
    return value
