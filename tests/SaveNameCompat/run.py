from pathlib import Path
import os,subprocess,shutil
root=Path(__file__).resolve().parents[2]
out=root/'build'/'fixture';out.mkdir(parents=True,exist_ok=True)
def j(name):
    p=Path(os.environ.get('JAVA_HOME',''))/'bin'/(name+('.exe' if os.name=='nt' else ''))
    return str(p) if p.is_file() else shutil.which(name)
src=root/'app/src/main/java/dev/local/savenamecompat/PickerFix.java'
inputs=[Path(__file__).with_name('Regression.java')]+([src] if src.exists() else [])
subprocess.run([j('javac'),'-encoding','UTF-8','--release','17','-d',out,*inputs],check=True)
raise SystemExit(subprocess.call([j('java'),'-cp',out,'dev.local.savenamecompat.Regression','on' if src.exists() else 'off']))
