"""Regression guards for confirmed Android 13 pre-decor InsetsController crash."""
from pathlib import Path
import unittest
import re
ROOT=Path(__file__).resolve().parents[1]/"android/src"

class StartupContractTest(unittest.TestCase):
    def test_system_bar_controller_waits_for_attach(self):
        code=(ROOT/"PocketUi.java").read_text()
        self.assertIn("if(decor.isAttachedToWindow())applyBarIcons(decor);",code)
        self.assertIn("onViewAttachedToWindow",code)
        self.assertIn("decor.getWindowInsetsController()",code)
        self.assertNotIn("owner.getWindow().getInsetsController()",code)

    def test_system_bars_only_after_content(self):
        page=(ROOT/"PocketUi.java").read_text().split("LinearLayout page(){",1)[1]
        calls=list(re.finditer(r"(?<![\w.])systemBars\(\)",page))
        self.assertEqual(len(calls),1)
        self.assertGreater(calls[0].start(),page.index("owner.setContentView(frame)"))
        smb=(ROOT/"SmbActivity.java").read_text().split("void onCreate(Bundle b){",1)[1]
        calls=list(re.finditer(r"\bui\.systemBars\(\)",smb))
        self.assertEqual(len(calls),1)
        self.assertGreater(calls[0].start(),smb.index("setContentView(root)"))

if __name__=="__main__":
    unittest.main()
