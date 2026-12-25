# SPDX-License-Identifier: GPL-2.0-or-later
"""Build the source archive from a limited list of program files."""
from pathlib import Path
import shutil, zipfile
root=Path(__file__).resolve().parent
assets=root/'build/assets'
assets.mkdir(parents=True,exist_ok=True)
files=[root/name for name in ['AndroidManifest.xml','README.md','build.sh','bundle.py','COPYING','.gitignore','assets/NOTICE','assets/COPYING','docs/start.png','docs/laserjet.png']]
for folder,ext in [('src',{'.java'}),('tests',{'.java','.py','.sh'}),('res',{'.xml'})]:
    files.extend(p for p in (root/folder).rglob('*') if p.is_file() and p.suffix in ext)
with zipfile.ZipFile(assets/'source.zip','w') as out:
    for p in sorted(files):
        if p.is_symlink() or root not in p.resolve().parents: raise ValueError("Unexpected file")
        item=zipfile.ZipInfo(p.relative_to(root).as_posix(),(2026,12,25,0,0,0))
        item.external_attr=(0o100755 if p.suffix=='.sh' else 0o100644)<<16
        out.writestr(item,p.read_bytes(),compress_type=zipfile.ZIP_DEFLATED)
for f in ['NOTICE','COPYING']: shutil.copyfile(root/'assets'/f,assets/f)
shutil.copyfile(assets/'source.zip',root/'build/PrintBridge-source.zip')
