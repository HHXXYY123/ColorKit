"""验证四套 UI、原生库与注入入口；不安装到手机。"""
from pathlib import Path
import re,zipfile,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]
app=root/'app'
release=app/'build/outputs/apk/release/app-release.apk'
if not release.exists(): release=release.with_name('app-release-unsigned.apk')
assert release.is_file()
with zipfile.ZipFile(release) as apk:
    assert not apk.testzip()
    assert not [p for p in apk.namelist() if p.startswith('lib/') and not p.startswith('lib/arm64-v8a/')]
    for f in (app/'src/main/assets/legal/ui').iterdir():
        assert apk.read('assets/legal/ui/'+f.name)==f.read_bytes()
    dex=b''.join(apk.read(p) for p in apk.namelist() if re.fullmatch(r'classes\d*\.dex',p))
    for key in [b'COUI',b'MIUIX',b'MD3E',b'OS4',b'colorkit_appearance',b'com/colorkit/module/Dashboard;',
                b'com/colorkit/module/KitThemeKt;',b'com/colorkit/module/SystemPage;',b'local/kwikpaste/sogou/SyncPage;',b'com/colorkit/module/SettingsActivity;',b'local/kwikpaste/sogou/MainActivity;',
                b'local/kwikpaste/sogou/NativeTransport;', b'com/colorkit/module/RadiusModule;']:
        assert key in dex,key
    for removed in (b'com/colorkit/module/KitPalette;',b'com/colorkit/module/PalettePageKt;',b'color.v1.'):
        assert removed not in dex, removed
views=list((app/'src/main/kotlin').rglob('*.kt'))+[app/'src/main/java'/p for p in ('com/colorkit/module/SettingsActivity.java','com/colorkit/module/SuiteStyle.java','local/kwikpaste/sogou/MainActivity.java')]
for view in views:
    source=view.read_text(encoding='utf8')
    assert not re.search(r'(?i)0x[0-9a-f]{8}|#[0-9a-f]{6}|RoundedCornerShape|GradientDrawable|color.v1[.]|KitPalette|[.]copy[(]primary=',source),view
mapping=(app/'build/outputs/mapping/release/mapping.txt').read_text(encoding='utf8')
for item in ['io.github.suqi8.coui.kmp.basic','top.yukonga.miuix.kmp.glass','top.yukonga.miuix.kmp.basic','androidx.compose.material3']:
    assert item in mapping,item
for k in ('AppearanceTest','SuiteUiTest'):
    path=app/('build/test-results/testDebugUnitTest/TEST-com.colorkit.module.'+k+'.xml')
    results=ET.parse(path).getroot()
    assert all(int(results.get(n))==0 for n in ('skipped','errors','failures'))
    print(k,len(results.findall('testcase')),'通过')
print('四种组件、单 ABI、说明文件及入口检查通过。')
