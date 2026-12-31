#!/usr/bin/env python3
"""Check that every supported language is complete on Compose, Android and iOS.

Compose Resources silently falls back to English for a missing key, and Android lint does not
look at composeResources, so nothing else in the build notices an untranslated string.

Chinese is split by region, not by script: Compose Multiplatform picks a folder from the
language and region only. `values-zh` is Simplified Chinese, and the TW / HK / MO folders
hold the same Traditional Chinese text. A `values-b+zh+Hant` folder would make lookups fail.
"""

from __future__ import annotations

import json
import plistlib
import re
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path

COMPOSE_RESOURCES = "composeApp/src/commonMain/composeResources"
ANDROID_MANIFEST = "composeApp/src/androidMain/AndroidManifest.xml"
ANDROID_LOCALES_CONFIG = "composeApp/src/androidMain/res/xml/locales_config.xml"
INFO_PLIST = "iosApp/iosApp/Info.plist"
INFO_PLIST_CATALOG = "iosApp/iosApp/InfoPlist.xcstrings"
XCODE_PROJECT = "iosApp/iosApp.xcodeproj/project.pbxproj"

DEFAULT_DIRECTORY = "values"
TRADITIONAL_CHINESE_DIRECTORIES = ("values-zh-rTW", "values-zh-rHK", "values-zh-rMO")
LOCALE_DIRECTORIES = (
    DEFAULT_DIRECTORY,
    "values-ja",
    "values-ko",
    "values-zh",
    *TRADITIONAL_CHINESE_DIRECTORIES,
)
# Android needs the region on every Chinese entry: a language picked without one (zh-Hant)
# would reach Compose as plain "zh" and show Simplified Chinese.
ANDROID_LOCALES = ("en", "ja", "ko", "zh-CN", "zh-TW", "zh-HK", "zh-MO")
IOS_LANGUAGES = ("en", "ja", "ko", "zh-Hans", "zh-Hant")

ANDROID_NAMESPACE = "{http://schemas.android.com/apk/res/android}"
PLACEHOLDER = re.compile(r"%\d+\$[sd]")
# Xcode can generate Info.plist entries from these build settings (GENERATE_INFOPLIST_FILE).
USAGE_BUILD_SETTING = re.compile(r'INFOPLIST_KEY_(\w+UsageDescription) = "((?:[^"\\]|\\.)*)";')
# Kana, CJK ideographs and Hangul: none of them belong in the English default.
EAST_ASIAN_TEXT = re.compile("[\u3040-\u30ff\u3400-\u9fff\uac00-\ud7af]")


def read_strings(path: Path) -> dict[str, str]:
    root = ElementTree.parse(path).getroot()
    return {element.get("name", ""): element.text or "" for element in root.findall("string")}


def check_compose_strings(root: Path) -> list[str]:
    resources = root / COMPOSE_RESOURCES
    problems = []
    strings = {}
    for directory in sorted(path for path in resources.glob("values*") if path.is_dir()):
        if directory.name not in LOCALE_DIRECTORIES:
            problems.append(f"{directory.name}: unexpected language folder")
    for name in LOCALE_DIRECTORIES:
        path = resources / name / "strings.xml"
        if path.is_file():
            strings[name] = read_strings(path)
        else:
            problems.append(f"{name}: strings.xml is missing")

    english = strings.get(DEFAULT_DIRECTORY, {})
    for name, entries in strings.items():
        problems += [f"{name}: {key} is missing" for key in english if key not in entries]
        problems += [f"{name}: {key} is not in {DEFAULT_DIRECTORY}" for key in entries if key not in english]
        for key, value in entries.items():
            if not value.strip():
                problems.append(f"{name}: {key} is blank")
            elif key in english and sorted(PLACEHOLDER.findall(value)) != sorted(PLACEHOLDER.findall(english[key])):
                problems.append(f"{name}: {key} has a different placeholder than {DEFAULT_DIRECTORY}")
    problems += [
        f"{DEFAULT_DIRECTORY}: {key} is not English"
        for key, value in english.items()
        if EAST_ASIAN_TEXT.search(value)
    ]

    reference = TRADITIONAL_CHINESE_DIRECTORIES[0]
    problems += [
        f"{name}: text differs from {reference}"
        for name in TRADITIONAL_CHINESE_DIRECTORIES[1:]
        if name in strings and reference in strings and strings[name] != strings[reference]
    ]
    return problems


def check_android_locales(root: Path) -> list[str]:
    config = root / ANDROID_LOCALES_CONFIG
    if not config.is_file():
        return ["locales_config.xml is missing"]
    declared = [element.get(f"{ANDROID_NAMESPACE}name") for element in ElementTree.parse(config).getroot()]
    problems = [f"locales_config.xml: {name} is missing" for name in ANDROID_LOCALES if name not in declared]
    problems += [f"locales_config.xml: {name} is unexpected" for name in declared if name not in ANDROID_LOCALES]
    manifest = (root / ANDROID_MANIFEST).read_text(encoding="utf-8")
    if 'android:localeConfig="@xml/locales_config"' not in manifest:
        problems.append("AndroidManifest.xml: android:localeConfig does not point to locales_config")
    return problems


def usage_descriptions(root: Path, project: str) -> list[tuple[str, str, str]]:
    """(file, key, default text) for every permission text, from either place it can be declared."""
    info = plistlib.loads((root / INFO_PLIST).read_bytes())
    from_plist = [("Info.plist", key, value) for key, value in info.items() if key.endswith("UsageDescription")]
    from_settings = [("project.pbxproj", key, value) for key, value in USAGE_BUILD_SETTING.findall(project)]
    return from_plist + from_settings


def check_ios_languages(root: Path) -> list[str]:
    problems = []
    project = (root / XCODE_PROJECT).read_text(encoding="utf-8")
    match = re.search(r"knownRegions = \((.*?)\);", project, re.DOTALL)
    regions = [region.strip().strip('"') for region in match.group(1).split(",")] if match else []
    problems += [f"knownRegions: {code} is not registered" for code in IOS_LANGUAGES if code not in regions]

    catalog_path = root / INFO_PLIST_CATALOG
    if not catalog_path.is_file():
        return problems + ["InfoPlist.xcstrings is missing"]
    catalog = json.loads(catalog_path.read_text(encoding="utf-8"))["strings"]
    declared = usage_descriptions(root, project)
    # A set: Debug and Release declare the same settings.
    problems += sorted(
        {f"{source}: {key} is not English" for source, key, value in declared if EAST_ASIAN_TEXT.search(value)}
    )
    for key in sorted({key for _, key, _ in declared}):
        localizations = catalog.get(key, {}).get("localizations", {})
        for code in IOS_LANGUAGES:
            if not localizations.get(code, {}).get("stringUnit", {}).get("value", "").strip():
                problems.append(f"InfoPlist.xcstrings: {key} has no {code} text")
    return problems


def find_problems(root: Path) -> list[str]:
    return check_compose_strings(root) + check_android_locales(root) + check_ios_languages(root)


def main() -> int:
    problems = find_problems(Path(__file__).resolve().parent.parent)
    for problem in problems:
        print(problem, file=sys.stderr)
    if problems:
        print(f"{len(problems)} translation problem(s)", file=sys.stderr)
        return 1
    print("Translations are complete.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
