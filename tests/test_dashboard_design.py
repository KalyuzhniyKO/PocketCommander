"""Design-token accessibility regression. This does not replace device layout tests."""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = (ROOT / "android/src/PocketUi.java").read_text(encoding="utf-8")
COLORS = {
    name: tuple(int(x) / 255 for x in rgb)
    for name, *rgb in re.findall(
        r"(\w+)=Color\.rgb\((\d+),(\d+),(\d+)\)", SOURCE
    )
}

def luminance(color):
    linear = [c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in color]
    return sum(a * b for a, b in zip(linear, (0.2126, 0.7152, 0.0722)))

def contrast(foreground, background):
    a, b = sorted((luminance(COLORS[foreground]), luminance(COLORS[background])))
    return (b + 0.05) / (a + 0.05)

class DesignContrastTests(unittest.TestCase):
    def test_regular_text_contrast_on_each_surface(self):
        for foreground in ("FG", "MUTED", "ACCENT"):
            for background in ("BG", "CARD", "SURFACE"):
                with self.subTest(foreground=foreground, background=background):
                    self.assertGreaterEqual(contrast(foreground, background), 4.5)

    def test_primary_button_contrast(self):
        self.assertGreaterEqual(contrast("INK", "ACCENT"), 4.5)

    def test_status_and_danger_contrast(self):
        for foreground, background in [("WARNING", "SURFACE"), ("DANGER", "CARD")]:
            with self.subTest(foreground=foreground, background=background):
                self.assertGreaterEqual(contrast(foreground, background), 4.5)

if __name__ == "__main__":
    unittest.main()
