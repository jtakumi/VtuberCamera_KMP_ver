"""App Store Connect / Google Play のストア審査提出を自動化するためのヘルパー。

`scripts/submit_app_store_review.py` と `scripts/submit_play_release.py` から利用する。
ストア API との通信は `Transport` を介するため、テストでは実際の通信を行わずに差し替えられる。
"""
