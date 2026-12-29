from pathlib import Path
import os,subprocess,re,zipfile,hashlib
root=Path(__file__).resolve().parents[1]
os.chdir(root)
sdk=Path(os.environ['ANDROID_HOME'])
jar=next((sdk/'platforms').glob('android-37*/android.jar'))
classes=root/'app/build/intermediates/javac/release/compileReleaseJavaWithJavac/classes'
assert classes.exists(), '请先构建 Release'
out=root/'build/suite-host';out.mkdir(parents=True,exist_ok=True)
cp=os.pathsep.join(map(str,(classes,jar,out)))
tests=[Path(p) for p in ['tests/com/colorkit/module/ConfigMigrationTest.java', 'tests/com/colorkit/module/CurvePolicyTest.java', 'tests/com/colorkit/module/RootSystemUiRestarterTest.java', 'tests/com/colorkit/module/ShapeSettingsTest.java', 'tests/com/colorkit/module/SidebarHoldStateTest.java', 'tests/com/colorkit/module/SidebarPanelBindingsTest.java', 'tests/Sogou-KwikPaste/ClipboardRulesTest.java', 'tests/Sogou-KwikPaste/ImageRulesTest.java', 'tests/Sogou-KwikPaste/SyncRecoveryTest.java', 'tests/FolderPagingCompat/MotionTest.java', 'tests/FolderPagingCompat/PolicyTest.java', 'tests/SaveNameCompat/Regression.java']]
subprocess.run(['javac','-encoding','UTF-8','--release','17','-d',out,'-cp',cp,*tests],check=True)
for t in tests:
    c=re.search(r'package ([.\w]+);',t.read_text(encoding='utf8'))[1]+'.'+t.stem
    subprocess.run(['java','-ea','-Djava.io.tmpdir='+str(out),'-cp',cp,c,*(['on'] if t.stem=='Regression' else [])],check=True)
    print('通过',c,flush=True)
apk=Path('app/build/outputs/apk/release/app-release.apk')
if not apk.exists(): apk=apk.with_name('app-release-unsigned.apk')
with zipfile.ZipFile(apk) as z:
    assert z.testzip() is None
    assert z.read('META-INF/xposed/java_init.list').strip()==b'com.colorkit.module.RadiusModule'
    scope=z.read('META-INF/xposed/scope.list').decode().splitlines()
    assert len(scope)==6 and set(scope)=={'com.android.systemui','com.android.launcher','com.coloros.assistantscreen','com.coloros.smartsidebar','com.coloros.filemanager','com.sohu.inputmethod.sogou'}
    dex=b''.join(z.read(p) for p in z.namelist() if re.fullmatch(r'classes\d*\.dex',p))
    assert b'com.oplus.claw' not in dex and b'nextsource' not in dex
    for s in ['com/colorkit/module/HomeActivity','com/colorkit/module/RadiusModule','dev/local/folderpaging/Entry','dev/local/savenamecompat/Entry','local/kwikpaste/sogou/ModuleEntry','local/kwikpaste/sogou/NativeTransport','io/github/libxposed/service/XposedProvider']:
        assert ('L'+s+';').encode() in dex,s
    so='arm64-v8a/libwetype_jni.so'
    assert z.read('lib/'+so)==Path('app/src/main/jniLibs',so).read_bytes()
    legal=Path('legal/kwikpaste')
    notices=[f for f in legal.rglob('*') if f.is_file()]
    assert notices
    for f in notices:assert z.read('assets/legal/'+f.relative_to(legal).as_posix())==f.read_bytes(),f
print('通过',len(tests),'组回归，',len(notices),'个许可文件，作用域',len(scope),'，SHA256',hashlib.sha256(apk.read_bytes()).hexdigest())
