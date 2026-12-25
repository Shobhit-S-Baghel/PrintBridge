import struct, sys, subprocess as sp
from io import BytesIO
from PIL import Image
f=open(sys.argv[1],'rb').read()
assert f.startswith(b'\033%-12345X@PJL JOB')
p=f.index(b',XQX')+4;page=0
def take(n):
 global p
 a=f[p:p+n];assert len(a)==n;p+=n;return a
while True:
 t,n=struct.unpack('>II',take(8))
 if t==7: data.extend(take(n));continue
 if t==3: data=bytearray();page+=1
 for _ in range(n):
  key,l=struct.unpack('>II',take(8))
  val=take(l)
  if key==0x40000002: data.extend(val)
 if t==4:
  pbm=sp.check_output([sys.argv[2]],input=data)
  im=Image.open(BytesIO(pbm)); print('page',page,'resolution',im.size,'ink area',im.convert('L').getextrema())
  assert im.size==(4864,6848)
  im=im.convert("L")
  im.thumbnail((400,640))
  im.save(sys.argv[1]+'.'+str(page)+'.png')
 if t==2:break
assert f[p:]==b'\033%-12345X@PJL EOJ\n\033%-12345X'
