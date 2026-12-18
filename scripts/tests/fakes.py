"""テスト用の偽 Transport と鍵・ヘルパー。実際のストア API には一切接続しない。"""

from __future__ import annotations

import io
import json
from dataclasses import dataclass
from typing import Callable
from urllib.parse import parse_qs, urlparse

from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import ec, rsa

from store_review.common import HttpResponse, Report


@dataclass(frozen=True)
class Call:
    method: str
    url: str
    path: str
    query: dict[str, str]
    headers: dict[str, str]
    body: bytes | None

    def json(self) -> dict:
        return json.loads(self.body) if self.body else {}


def json_response(status: int, payload: object = None) -> HttpResponse:
    return HttpResponse(status, b"" if payload is None else json.dumps(payload).encode("utf-8"))


class FakeTransport:
    def __init__(self, handler: Callable[[Call], HttpResponse]) -> None:
        self._handler = handler
        self.calls: list[Call] = []

    def request(self, method, url, headers, body):  # noqa: ANN001
        parsed = urlparse(url)
        query = {key: values[-1] for key, values in parse_qs(parsed.query).items()}
        call = Call(method, url, parsed.path, query, dict(headers), body)
        self.calls.append(call)
        return self._handler(call)

    def writes(self) -> list[Call]:
        return [call for call in self.calls if call.method != "GET"]


def new_report() -> tuple[Report, io.StringIO]:
    stream = io.StringIO()
    return Report("test", stream=stream, summary_path=None), stream


_EC_KEY = ec.generate_private_key(ec.SECP256R1())
_RSA_KEY = rsa.generate_private_key(public_exponent=65537, key_size=2048)


def ec_private_key() -> ec.EllipticCurvePrivateKey:
    return _EC_KEY


def rsa_private_key() -> rsa.RSAPrivateKey:
    return _RSA_KEY


def _pem(key) -> str:  # noqa: ANN001
    return key.private_bytes(
        serialization.Encoding.PEM,
        serialization.PrivateFormat.PKCS8,
        serialization.NoEncryption(),
    ).decode("ascii")


def ec_pem() -> str:
    return _pem(_EC_KEY)


def rsa_pem() -> str:
    return _pem(_RSA_KEY)


def service_account_json() -> str:
    return json.dumps({"client_email": "bot@example.iam.gserviceaccount.com", "private_key": rsa_pem()})
