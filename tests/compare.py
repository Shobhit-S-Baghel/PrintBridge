"""Pass the test classpath, foo2xqx and optionally foo2zjs (JBIG-KIT 2.1)."""
import random, re, sys, subprocess as sp
for profile in range(3 if len(sys.argv)>3 else 1):
    w,h=(4768,6824) if profile else (4784,6848)
    command=[sys.argv[3],f'-z{profile}','-P','-L0'] if profile else [sys.argv[2]]
    r = random.Random(4303)
    stride=w//8
    white=bytes(stride)
    black=b'\xff'*stride
    blank=white*h
    rules=b''.join(black if y%31==1 else white[:22]+b'\xff'*int(y%274)+white[22+int(y%274):] for y in range(h))
    noise=r.randbytes(stride*h)
    stripes=b''.join((b'\xaa' if y%2==1 else b'\x55')*stride for y in range(h))
    pages=[blank,rules,noise,stripes]
    a=sp.check_output(command+['-p9','-r600x600'],input=b''.join(f'P4\n{w} {h}\n'.encode()+p for p in pages))
    b=sp.check_output(['java','-cp',sys.argv[1],'org.printbridge.client.Reference',str(len(pages)),str(profile)],input=b''.join(pages))
    normal=lambda stream:re.sub(rb'JobAttr4=\d{14}',b'DATETIME',stream,count=1)
    a,b=normal(a),normal(b)
    if a!=b:
     i=next((k for k,(c,d) in enumerate(zip(a,b)) if c!=d),min(len(a),len(b)))
     print('Mismatch at',i, len(a),len(b),a[i:i+24].hex(),b[i:i+24].hex())
     sys.exit(1)
    print('PASS: four A4 pages byte-identical except job time.',command,len(a),'normalized bytes')
