"""Design contracts. Runtime appearance and cursor behavior still need device QA."""
import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ANDROID = ROOT / "android"
SOURCE = (ANDROID / "src/PocketPalette.java").read_text(encoding="utf-8")
TOKENS = ("BG", "CARD", "SURFACE", "BORDER", "FG", "MUTED", "ACCENT", "INK", "WARNING", "DANGER")

def parse_color(value):
    rgb = int(value[-6:], 16)
    return tuple(((rgb >> shift) & 255) / 255 for shift in (16, 8, 0))

PALETTES = {
    mode: dict(zip(TOKENS, (parse_color(v) for v in re.findall(r"0x[0-9a-f]{8}", values))))
    for mode, values in re.findall(r"(DARK|LIGHT)=new PocketPalette\((.*?)\);", SOURCE, re.S)
}

def luminance(color):
    linear = [c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in color]
    return sum(a * b for a, b in zip(linear, (0.2126, 0.7152, 0.0722)))

def contrast(palette, foreground, background):
    a, b = sorted((luminance(palette[foreground]), luminance(palette[background])))
    return (b + 0.05) / (a + 0.05)

class DesignContrastTests(unittest.TestCase):
    def setUp(self):
        self.assertEqual(set(PALETTES), {"DARK", "LIGHT"})
        for palette in PALETTES.values():
            self.assertEqual(set(palette), set(TOKENS))

    def test_regular_text_contrast_on_each_surface(self):
        for mode, palette in PALETTES.items():
            for foreground in ("FG", "MUTED", "ACCENT"):
                for background in ("BG", "CARD", "SURFACE"):
                    with self.subTest(mode=mode, foreground=foreground, background=background):
                        self.assertGreaterEqual(contrast(palette, foreground, background), 4.5)

    def test_primary_button_contrast(self):
        for palette in PALETTES.values():
            self.assertGreaterEqual(contrast(palette, "INK", "ACCENT"), 4.5)

    def test_status_and_danger_contrast(self):
        for mode, palette in PALETTES.items():
            for foreground, background in [("WARNING", "SURFACE"), ("WARNING", "CARD"), ("DANGER", "CARD")]:
                with self.subTest(mode=mode, foreground=foreground, background=background):
                    self.assertGreaterEqual(contrast(palette, foreground, background), 4.5)

    def test_native_theme_and_dialog_use_matching_colors(self):
        styles = ET.parse(ANDROID / "res/values/styles.xml").getroot()
        by_name = {x.get("name"): x for x in styles.findall("style")}
        for mode, palette in PALETTES.items():
            for kind in ("Theme", "Dialog"):
                name = "Pocket" + mode.title() + kind
                items = {x.get("name"): x.text for x in by_name[name].findall("item")}
                for attr, token in [("colorAccent", "ACCENT"), ("textColorPrimary", "FG"), ("textColorSecondary", "MUTED"), ("textColorHint", "MUTED"), ("colorBackground", "CARD")]:
                    self.assertEqual(parse_color(items["android:" + attr]), palette[token])
                if kind == "Theme":
                    self.assertEqual(parse_color(items["android:windowBackground"]), palette["BG"])
                    self.assertEqual(items["android:windowLightStatusBar"], str(mode == "LIGHT").lower())
                    self.assertEqual(items["android:alertDialogTheme"], "@style/Pocket"+mode.title()+"Dialog")

    def test_theme_is_applied_before_view_inflation(self):
        for name in ("MainActivity", "DiscoveryActivity", "SmbActivity"):
            java = (ANDROID / "src" / (name + ".java")).read_text()
            self.assertRegex(java, r"PocketTheme\.apply\(this\);\s*super\.onCreate\(")
        manifest = ET.parse(ANDROID / "AndroidManifest.xml").getroot()
        android = "{http://schemas.android.com/apk/res/android}"
        smb = next(a for a in manifest.find("application").findall("activity") if a.get(android+"name")==".SmbActivity")
        self.assertIn("uiMode", smb.get(android+"configChanges", "").split("|"))

    def test_password_visibility_contract(self):
        smb = (ANDROID / "src/SmbActivity.java").read_text()
        self.assertIn("showPassword.setChecked(false)", smb)
        self.assertIn("showPassword.setSaveEnabled(false)", smb)
        self.assertIn("password.setSaveEnabled(false)", smb)
        self.assertIn("password.setFreezesText(false)", smb)
        self.assertIn("IME_FLAG_NO_PERSONALIZED_LEARNING", smb)
        self.assertIn("FLAG_SECURE", smb)
        toggle = smb.split("private void setPasswordVisible(boolean visible){",1)[1].split("private void hidePassword()",1)[0]
        self.assertIn("HideReturnsTransformationMethod.getInstance()", toggle)
        self.assertIn("PasswordTransformationMethod.getInstance()", toggle)
        self.assertIn("password.getSelectionStart()", toggle)
        self.assertIn("password.getSelectionEnd()", toggle)
        self.assertIn("password.setSelection(", toggle)
        self.assertNotIn("password.setText(", toggle)
        self.assertNotIn("getSharedPreferences", toggle)
        self.assertRegex(smb, r"onPause\(\)\{hidePassword\(\);super\.onPause\(\);")

if __name__ == "__main__":
    unittest.main()
