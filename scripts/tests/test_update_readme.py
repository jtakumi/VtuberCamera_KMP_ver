"""README generator: wording must follow what the code actually does."""

import unittest
from unittest import mock

import update_readme

COMMON = update_readme.COMMON_DIR


def render(overrides):
    original = update_readme.read_text

    def fake_read_text(path):
        return overrides[path] if path in overrides else original(path)

    with mock.patch.object(update_readme, "read_text", fake_read_text):
        return update_readme.render_generated_block()


class RenderGeneratedBlockTest(unittest.TestCase):
    def test_visible_camera_image_is_described_as_preview(self):
        block = render({f"{COMMON}/camera/background/CameraBackgroundMode.kt": ""})

        self.assertIn("CameraX によるリアルタイムプレビュー", block)
        self.assertIn("画面（カメラ映像とアバターの合成）", block)
        self.assertNotIn("映像は画面に出さず", block)

    def test_hidden_camera_image_is_not_described_as_preview(self):
        block = render({
            f"{COMMON}/camera/background/CameraBackgroundMode.kt":
                "val hidesCameraImage: Boolean get() = true",
        })

        self.assertNotIn("リアルタイムプレビュー", block)
        self.assertIn("画面（背景とアバターの合成）", block)

    def test_lens_toggle_moves_between_implemented_and_missing(self):
        path = f"{COMMON}/camera/CameraViewModel.kt"
        source = update_readme.read_text(path)

        without_toggle = render({path: source})
        with_toggle = render({path: source + "\nfun onToggleLensFacing() {}"})

        self.assertIn("- フロント / バックカメラを切り替える操作", without_toggle)
        self.assertNotIn("- フロント / バックカメラ切り替え\n", without_toggle)
        self.assertNotIn("カメラを切り替える操作", with_toggle)
        self.assertIn("- フロント / バックカメラ切り替え\n", with_toggle)

    def test_ios_pose_is_listed_as_missing_when_renderer_does_not_apply_it(self):
        block = render({"iosApp/iosApp/VTCFilamentRendererBridge.mm": ""})

        self.assertIn("head pose / expression morph を適用する実装", block)
        self.assertNotIn("head pose / 表情 morph の適用", block)


if __name__ == "__main__":
    unittest.main()
