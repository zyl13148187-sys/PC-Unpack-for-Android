#!/usr/bin/env python3
"""Local APK build; no Gradle or network. Pass JAVA_HOME, ANDROID_HOME if needed."""
import os,sys,pathlib,subprocess,tempfile,zipfile,secrets,hashlib,shutil
from pathlib import Path
base=Path(__file__).resolve().parent
os.chdir(base)
java=Path(os.getenv('JAVA_HOME','/opt/jdk'));sdk=Path(os.getenv('ANDROID_HOME','/opt/android-sdk'));tools=sdk/'build-tools/34.0.0';jar=sdk/'platforms/android-34/android.jar'
os.environ['PATH']=str(java/'bin')+':'+os.environ['PATH'];os.environ['JAVA_HOME']=str(java)
def run(*a):subprocess.run([str(x) for x in a],check=True)
def tool(n):return shutil.which(n) or str(tools/n)
out=Path(sys.argv[1]).resolve() if len(sys.argv)>1 else base.parent/'pcbox-build';out.mkdir(exist_ok=True,parents=True)
b=Path(tempfile.mkdtemp(dir=out,prefix='work-'));(b/'classes').mkdir();(b/'dex').mkdir();(b/'gen').mkdir()
run(tool('aapt2'),'compile','--dir','res','-o',b/'res.zip')
run(tool('aapt2'),'link','-o',b/'base.apk','-I',jar,'--manifest','AndroidManifest.xml','--java',b/'gen','-A','assets',b/'res.zip')
run('javac','-parameters','-encoding','UTF-8','-source','8','-target','8','-Xlint:-options','-bootclasspath',str(jar)+':'+str(tools/'core-lambda-stubs.jar'),'-d',b/'classes',*sorted(Path('src').rglob('*.java')),*sorted((b/'gen').rglob('*.java')))
run('jar','cf',b/'classes.jar','-C',b/'classes','.')
run(tools/'d8','--release','--min-api','30','--lib',jar,'--output',b/'dex',b/'classes.jar')
with zipfile.ZipFile(b/'base.apk','a',compression=zipfile.ZIP_DEFLATED,compresslevel=6) as z:
 for f in sorted((b/'dex').glob('*.dex')):z.write(f,f.name)
 for f in sorted(Path('lib/arm64-v8a').glob('lib*.so')):z.write(f,f.as_posix())
run(tool('zipalign'),'-f','4',b/'base.apk',b/'aligned.apk')
priv=out/'private';priv.mkdir(mode=0o700,exist_ok=True);ks=priv/'pcbox.p12';pw=priv/'password';os.umask(0o077)
if not ks.exists():
 if not pw.exists():pw.write_text(secrets.token_hex(22))
 run('keytool','-genkeypair','-alias','pcbox','-keyalg','RSA','-keysize','3072','-validity','9600','-storetype','PKCS12','-keystore',ks,'-storepass:file',pw,'-dname','CN=PCBox Local Build')
final=out/'PCBox-0.1.8-arm64.apk'
run(tools/'apksigner','sign','--ks',ks,'--ks-pass','file:'+str(pw),'--ks-key-alias','pcbox','--out',final,b/'aligned.apk')
run(tools/'apksigner','verify','--verbose','--print-certs',final)
run(tool('zipalign'),'-c','4',final)
with zipfile.ZipFile(final) as apk:
 assert apk.testzip()==None and 'classes.dex' in apk.namelist()
 for f in Path('lib/arm64-v8a').glob('*.so'):assert apk.read(f.as_posix())==f.read_bytes()
print(final, final.stat().st_size,hashlib.sha256(final.read_bytes()).hexdigest())
