"""Desktop/Shelf adapter wiring must stay separate from sidebar/radius ownership."""
from pathlib import Path
import unittest
ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'app/src/main/java/com/colorkit/module'

class DesktopGestureContracts(unittest.TestCase):
    def test_declares_only_actual_owners(self):
        scopes = set((ROOT / 'app/src/main/resources/META-INF/xposed/scope.list').read_text().split())
        self.assertEqual(scopes, {'com.android.systemui', 'com.android.launcher',
                                  'com.coloros.assistantscreen', 'com.coloros.smartsidebar',
                                  'com.coloros.filemanager', 'com.sohu.inputmethod.sogou'})

    def test_routes_apps_before_systemui_only_path(self):
        source = (JAVA / 'RadiusModule.java').read_text(encoding='utf-8')
        begin = source.index('onPackageReady(')
        guard = source.index('if (!TARGET.equals', begin)
        self.assertIn('installDesktopGestures', source[begin:guard])
        self.assertIn('setSystemGestureExclusionRects', source)
        self.assertIn('dispatchAttachedToWindow', source)
        self.assertIn('dispatchDetachedFromWindow', source)
        self.assertNotIn('Settings.Secure.putInt', source)

    def test_scope_button_has_a_full_height_touch_target(self):
        source=(ROOT/'app/src/main/kotlin/com/colorkit/module/SystemPage.kt').read_text(encoding='utf8')
        action=source[source.index('KitButton(if(granted)'):source.index('a::requestDesktop')]
        self.assertIn('fillMaxWidth()',action)
        self.assertIn('padding(vertical=8.dp)',action)
        self.assertIn('heightIn(min=52.dp)',action)
        self.assertIn('online && !granted',action)

    def test_switch_is_independent_default_off_and_parent_gated(self):
        source=(ROOT/'app/src/main/kotlin/com/colorkit/module/SystemPage.kt').read_text(encoding='utf8')
        card=source[source.index('Category("侧滑悬停")'):source.index('a::requestDesktop')]
        self.assertIn('DesktopGestureHook.KEY_ENABLED, false',card)
        self.assertIn('online && hold){a.toggle(DesktopGestureHook.KEY_ENABLED)}',card)
        self.assertIn('桌面和速览',card)
        controller=(JAVA/'SettingsActivity.java').read_text(encoding='utf8')
        self.assertIn('DesktopGestureHook.KEY_ENABLED.equals(key) && !prefs.getBoolean(SidebarGestureHook.KEY_ENABLED,false)',controller)

if __name__ == '__main__':
    unittest.main()
