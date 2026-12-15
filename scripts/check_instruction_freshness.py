#!/usr/bin/env python3
"""AI 向け指示ファイルが現行リポジトリと食い違っていないかを機械的に確認する。

確認するのは「機械的に判定できる」ものだけである。
  1. 指示ファイルがバッククォートで参照しているパスが、実在するか。
  2. 同名スキルが .claude / .codex / .github に複製されているとき、内容が一致しているか。

機能の有無のような意味的な主張（「写真撮影は未実装」など）は判定できない。
それは `instruction-audit` スキルで人と AI が実コードと突き合わせて確認する。

既定は report-only（常に終了コード 0）。`--strict` を付けると、警告があれば 1 で終了する。
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent

# 参照パスの実在確認を行う、リポジトリ全体向けの指示ファイル。
INSTRUCTION_FILES = [
    "CLAUDE.md",
    ".codex/AGENTS.md",
    ".github/copilot-instructions.md",
]
INSTRUCTION_GLOBS = [".github/instructions/*.md"]

# 複製スキルの食い違いを調べる場所。
SKILL_ROOTS = [".claude/skills", ".codex/skills", ".github/skills"]

_BACKTICK = re.compile(r"`([^`\n]+)`")
_PATH_EXTENSIONS = (".kt", ".kts", ".md", ".toml", ".py", ".yml", ".yaml", ".swift", ".json", ".plist", ".xml")


def collect_instruction_files() -> list[Path]:
    """確認対象の指示ファイルのうち、実在するものを返す。"""
    found = [REPO_ROOT / name for name in INSTRUCTION_FILES if (REPO_ROOT / name).is_file()]
    for pattern in INSTRUCTION_GLOBS:
        found.extend(sorted(REPO_ROOT.glob(pattern)))
    return found


def looks_like_repo_path(token: str) -> bool:
    """バッククォート内の文字列が、リポジトリ内のファイル／ディレクトリ参照らしいかを判定する。"""
    if " " in token or token.startswith(("http", "-", "$", "~")) or "*" in token or "<" in token:
        return False
    return "/" in token or token.endswith(_PATH_EXTENSIONS)


def check_referenced_paths(files: list[Path]) -> list[str]:
    """指示ファイルが参照している、実在しないパスを警告として返す。"""
    warnings: list[str] = []
    for path in files:
        for line_no, line in enumerate(path.read_text(encoding="utf-8").splitlines(), start=1):
            for token in _BACKTICK.findall(line):
                if not looks_like_repo_path(token):
                    continue
                if not (REPO_ROOT / token.rstrip("/")).exists():
                    rel = path.relative_to(REPO_ROOT)
                    warnings.append(f"{rel}:{line_no}: 参照先が存在しない: `{token}`")
    return warnings


def check_duplicated_skills() -> list[str]:
    """同名スキルの SKILL.md が複数の場所にあり、内容が異なるものを警告として返す。"""
    by_name: dict[str, dict[str, str]] = {}
    for root in SKILL_ROOTS:
        base = REPO_ROOT / root
        if not base.is_dir():
            continue
        for skill_md in sorted(base.glob("*/SKILL.md")):
            by_name.setdefault(skill_md.parent.name, {})[root] = skill_md.read_text(encoding="utf-8")
    warnings: list[str] = []
    for name, copies in sorted(by_name.items()):
        if len(copies) > 1 and len(set(copies.values())) > 1:
            warnings.append(f"スキル `{name}` の複製が食い違っている: {', '.join(sorted(copies))}")
    return warnings


def main(argv: list[str] | None = None) -> int:
    """チェックを実行して結果を表示し、--strict のときだけ警告の有無を終了コードに反映する。"""
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--strict", action="store_true", help="警告があれば終了コード 1 にする")
    args = parser.parse_args(argv)

    files = collect_instruction_files()
    warnings = check_referenced_paths(files) + check_duplicated_skills()

    print(f"確認した指示ファイル: {len(files)} 件")
    if not warnings:
        print("警告なし（意味的な主張の鮮度は instruction-audit スキルで確認すること）")
        return 0
    print(f"警告 {len(warnings)} 件:")
    for warning in warnings:
        print(f"  - {warning}")
    return 1 if args.strict else 0


if __name__ == "__main__":
    sys.exit(main())
