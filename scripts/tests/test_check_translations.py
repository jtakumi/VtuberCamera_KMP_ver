"""Translation checker: every supported language must stay complete and resolvable."""

import json
import plistlib
import tempfile
import unittest
from pathlib import Path

import check_translations as checker


def strings_xml(entries):
    body = "".join(f'    <string name="{name}">{value}</string>\n' for name, value in entries.items())
    return f"<resources>\n{body}</resources>\n"


ENGLISH = {"greeting": "Hello", "zoom": "Zoom %1$s"}
TRANSLATIONS = {
    "values": ENGLISH,
    "values-ja": {"greeting": "こんにちは", "zoom": "ズーム %1$s"},
    "values-ko": {"greeting": "안녕하세요", "zoom": "줌 %1$s"},
    "values-zh": {"greeting": "你好", "zoom": "变焦 %1$s"},
    "values-zh-rTW": {"greeting": "您好", "zoom": "變焦 %1$s"},
    "values-zh-rHK": {"greeting": "您好", "zoom": "變焦 %1$s"},
    "values-zh-rMO": {"greeting": "您好", "zoom": "變焦 %1$s"},
}


class CheckTranslationsTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        for directory, entries in TRANSLATIONS.items():
            self.write(f"{checker.COMPOSE_RESOURCES}/{directory}/strings.xml", strings_xml(entries))
        self.write_android_locales(checker.ANDROID_LOCALES)
        self.write(checker.ANDROID_MANIFEST, '<application android:localeConfig="@xml/locales_config" />')
        self.write(checker.INFO_PLIST, plistlib.dumps({"NSCameraUsageDescription": "Camera"}).decode())
        self.write_catalog(checker.IOS_LANGUAGES)
        self.write_project(("en", "Base", "ja", "ko", '"zh-Hans"', '"zh-Hant"'))

    def write(self, relative_path, content):
        path = self.root / relative_path
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")

    def write_android_locales(self, locales):
        items = "".join(f'<locale android:name="{name}" />' for name in locales)
        self.write(
            checker.ANDROID_LOCALES_CONFIG,
            f'<locale-config xmlns:android="http://schemas.android.com/apk/res/android">{items}</locale-config>',
        )

    def write_catalog(self, languages):
        localizations = {code: {"stringUnit": {"state": "translated", "value": "x"}} for code in languages}
        catalog = {
            "sourceLanguage": "en",
            "strings": {"NSCameraUsageDescription": {"localizations": localizations}},
            "version": "1.0",
        }
        self.write(checker.INFO_PLIST_CATALOG, json.dumps(catalog))

    def write_project(self, regions):
        lines = "".join(f"\t\t\t\t{region},\n" for region in regions)
        self.write(checker.XCODE_PROJECT, f"\t\t\tknownRegions = (\n{lines}\t\t\t);\n")

    def write_locale(self, directory, entries):
        self.write(f"{checker.COMPOSE_RESOURCES}/{directory}/strings.xml", strings_xml(entries))

    def assert_problem(self, *fragments):
        problems = checker.find_problems(self.root)
        self.assertTrue(
            any(all(fragment in problem for fragment in fragments) for problem in problems),
            f"no problem mentions {fragments}: {problems}",
        )

    def test_complete_translations_have_no_problems(self):
        self.assertEqual([], checker.find_problems(self.root))

    def test_missing_language_is_reported(self):
        (self.root / checker.COMPOSE_RESOURCES / "values-ko" / "strings.xml").unlink()

        self.assert_problem("values-ko", "missing")

    def test_missing_key_is_reported(self):
        self.write_locale("values-ja", {"greeting": "こんにちは"})

        self.assert_problem("values-ja", "zoom", "missing")

    def test_unknown_key_is_reported(self):
        self.write_locale("values-ja", {**TRANSLATIONS["values-ja"], "typo": "x"})

        self.assert_problem("values-ja", "typo")

    def test_changed_placeholder_is_reported(self):
        self.write_locale("values-ko", {"greeting": "안녕하세요", "zoom": "줌"})

        self.assert_problem("values-ko", "zoom", "placeholder")

    def test_blank_value_is_reported(self):
        self.write_locale("values-zh", {"greeting": " ", "zoom": "变焦 %1$s"})

        self.assert_problem("values-zh", "greeting", "blank")

    def test_default_language_must_be_english(self):
        self.write_locale("values", {**ENGLISH, "greeting": "こんにちは"})

        self.assert_problem("values", "greeting", "English")

    def test_script_qualified_directory_is_rejected(self):
        # Compose Multiplatform ignores the script, so such a folder makes lookups ambiguous.
        self.write_locale("values-b+zh+Hant", TRANSLATIONS["values-zh-rTW"])

        self.assert_problem("values-b+zh+Hant", "unexpected")

    def test_traditional_chinese_regions_must_match(self):
        self.write_locale("values-zh-rHK", {"greeting": "你好", "zoom": "變焦 %1$s"})

        self.assert_problem("values-zh-rHK", "differs")

    def test_android_locale_list_must_match(self):
        self.write_android_locales([name for name in checker.ANDROID_LOCALES if name != "zh-TW"])

        self.assert_problem("locales_config.xml", "zh-TW")

    def test_manifest_must_reference_locale_list(self):
        self.write(checker.ANDROID_MANIFEST, "<application />")

        self.assert_problem("AndroidManifest.xml", "localeConfig")

    def test_untranslated_permission_text_is_reported(self):
        self.write_catalog([code for code in checker.IOS_LANGUAGES if code != "zh-Hant"])

        self.assert_problem("NSCameraUsageDescription", "zh-Hant")

    def write_build_setting(self, key, value):
        with (self.root / checker.XCODE_PROJECT).open("a", encoding="utf-8") as project:
            project.write(f'\t\t\t\tINFOPLIST_KEY_{key} = "{value}";\n')

    def test_untranslated_permission_text_from_build_setting_is_reported(self):
        self.write_build_setting("NSMicrophoneUsageDescription", "Microphone")

        self.assert_problem("NSMicrophoneUsageDescription", "ja")

    def test_default_build_setting_permission_text_must_be_english(self):
        self.write_build_setting("NSCameraUsageDescription", "カメラ")

        self.assert_problem("project.pbxproj", "NSCameraUsageDescription", "English")

    def test_default_info_plist_permission_text_must_be_english(self):
        self.write(checker.INFO_PLIST, plistlib.dumps({"NSCameraUsageDescription": "相机"}).decode())

        self.assert_problem("Info.plist", "NSCameraUsageDescription", "English")

    def test_unregistered_ios_language_is_reported(self):
        self.write_project(("en", "Base"))

        self.assert_problem("knownRegions", "ko")


if __name__ == "__main__":
    unittest.main()
