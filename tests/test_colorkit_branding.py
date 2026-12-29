"""ColorKit 身份与图标资源回归；历史文档不参与旧包名扫描。"""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / 'app/src/main'
A = '{http://schemas.android.com/apk/res/android}'

class ColorKitBranding(unittest.TestCase):
    def test_staged_import_precedes_mirror_refresh(self):
        text = (MAIN/'java/com/colorkit/module/SettingsActivity.java').read_text(encoding='utf-8')
        self.assertIn('ConfigMigration.applyIfEmpty', text)
        self.assertLess(text.index('ConfigMigration.applyIfEmpty'), text.index('mirrorInto(remote)'))

    def test_identity_and_icon(self):
        gradle = (ROOT / 'app/build.gradle.kts').read_text(encoding='utf-8')
        self.assertIn('applicationId = "com.colorkit.module"', gradle)
        self.assertIn('namespace = "com.colorkit.module"', gradle)
        strings = ET.parse(MAIN / 'res/values/strings.xml').getroot()
        self.assertEqual(next(n.text for n in strings if n.get('name') == 'app_name'), 'ColorKit')
        manifest = ET.parse(MAIN / 'AndroidManifest.xml').getroot()
        app = manifest.find('application')
        self.assertEqual(app.get(A+'icon'), '@mipmap/ic_launcher')
        self.assertEqual(app.get(A+'label'), '@string/app_name')
        for n in manifest.iter():
            for value in n.attrib.values():
                self.assertNotIn('dev.hermes.colorosradius', value)
        self.assertEqual((MAIN/'resources/META-INF/xposed/java_init.list').read_text().strip(),
                         'com.colorkit.module.RadiusModule')
        source = MAIN / 'java/com/colorkit/module'
        self.assertTrue((source/'SettingsActivity.java').is_file())
        for p in source.glob('*.java'):
            text = p.read_text(encoding='utf-8')
            self.assertIn('package com.colorkit.module;', text)
            self.assertNotIn('dev.hermes.colorosradius', text)
        icon = ET.parse(MAIN/'res/mipmap-anydpi-v26/ic_launcher.xml').getroot()
        self.assertEqual(icon.tag, 'adaptive-icon')
        self.assertIsNotNone(icon.find('monochrome'))
        vector = ET.parse(MAIN/'res/drawable/ic_launcher_foreground.xml').getroot()
        self.assertEqual(vector.get(A+'viewportWidth'), '108')
        self.assertEqual(vector.get(A+'viewportHeight'), '108')

    def test_palette_02(self):
        res = MAIN/'res'
        color = ET.parse(res/'values/launcher_colors.xml').getroot().find('color')
        self.assertEqual(color.text, '#E6EDF8')
        def paths(name):
            return ET.parse(res/(name+'.xml')).getroot().findall('group/path')
        fg = paths('drawable/ic_launcher_foreground')
        mono = paths('drawable/ic_launcher_monochrome')
        legacy = paths('mipmap-anydpi/ic_launcher')
        self.assertEqual(len(fg), 3)
        for parts in (fg, legacy):
            self.assertEqual(parts[0].get(A+'strokeColor'), '#1B2D48')
            self.assertEqual(parts[1].get(A+'fillColor'), '#2563EB')
            self.assertEqual(parts[2].get(A+'fillColor'), '#1B2D48')
        for parts in (mono, legacy):
            self.assertEqual([p.get(A+'pathData') for p in fg], [p.get(A+'pathData') for p in parts])

if __name__ == '__main__':
    unittest.main()
