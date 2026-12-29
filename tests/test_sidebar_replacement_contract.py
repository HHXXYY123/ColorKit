"""Replacement integration contracts: no legacy gesture owner may remain live."""
import unittest
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'app/src/main/java/com/colorkit/module'

class ReplacementContracts(unittest.TestCase):
    def test_legacy_engine_is_removed(self):
        self.assertFalse((JAVA / 'SideBarHook.java').exists(), 'old gesture engine must be retired, not patched')
        self.assertFalse((JAVA / 'SidebarNativePolicy.java').exists())

    def test_systemui_runs_oem_before_observing_eligibility(self):
        source = (JAVA / 'RadiusModule.java').read_text(encoding='utf-8')
        self.assertIn('SidebarGestureHook', source)
        self.assertNotIn('installSmartSidebar', source)
        self.assertNotIn('SYNC_GESTURE', source)
        self.assertIn('beforeMotion', source)
        self.assertIn('afterMotion', source)
        self.assertIn('detectSideBarHover', source)

    def test_settings_offer_only_enable_and_hold_time(self):
        source = (ROOT / 'app/src/main/kotlin/com/colorkit/module/SystemPage.kt').read_text(encoding='utf-8')
        card = source[source.index('val hold=prefs.getBoolean(SidebarGestureHook.KEY_ENABLED,false)'):source.index('Category("实时预览')]
        self.assertIn('SidebarGestureHook.KEY_ENABLED', card)
        self.assertIn('SidebarGestureHook.KEY_DWELL', card)
        for old in ('KEY_MODE', 'KEY_CANCEL_CLOSE', 'KEY_HAPTIC', 'KEY_EDGE', 'KEY_SIDES', 'KEY_LAUNCHER', 'gestureSwitchRow'):
            self.assertNotIn(old, card)
        self.assertIn('SidebarGestureHook.KEY_DWELL,online && hold', card)

if __name__ == '__main__':
    unittest.main()
