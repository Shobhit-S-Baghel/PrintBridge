"""Independent readers for RasterCheck fixtures. Needs libcups, Ghostscript and Pillow."""
from ctypes import CDLL, c_int, c_uint, c_void_p, create_string_buffer
from pathlib import Path
from PIL import Image
import struct, subprocess, re, sys

base=Path(sys.argv[1])
cups=CDLL('libcups.so.2')
cups.cupsRasterOpen.argtypes=[c_int,c_int]
cups.cupsRasterOpen.restype=c_void_p
cups.cupsRasterClose.argtypes=[c_void_p]
cups.cupsRasterReadHeader2.argtypes=[c_void_p,c_void_p]
cups.cupsRasterReadPixels.argtypes=[c_void_p,c_void_p,c_uint]
for fmt in ('PWG0','PWG1','PWG2','URF0','URF1'):
    with (base/fmt).open("rb") as fp:
        raster=cups.cupsRasterOpen(fp.fileno(),0)
        assert raster,fmt
        header=create_string_buffer(1796)
        for page in range(2):
            assert cups.cupsRasterReadHeader2(raster,header),fmt
            w,h,_,bits,bpp,bpl=struct.unpack_from('=6I',header,372)
            assert (w,h)==((2550,3300) if fmt.endswith('1') else (2480,3507)), (fmt,w,h)
            assert bpp==[8,24,1][int(fmt[-1])]
            assert bpl==(w*bpp+7)//8
            data=create_string_buffer(h*bpl)
            assert cups.cupsRasterReadPixels(raster,data,len(data))==len(data)
            ink=bytes([255 if bool(page) != (bits==1) else 0])
            assert data[:bpl]==ink*bpl and data[-bpl:]==ink*bpl
            mid=data[(h//2)*bpl:(1+h//2)*bpl]
            if bits==8:
                expected=bytes([x%237 for x in range(w) for _ in range(bpp//8)])
                assert mid==expected,fmt
            else:
                assert len(set(mid))>4
        assert not cups.cupsRasterReadHeader2(raster,header)
        cups.cupsRasterClose(raster)
    print('PASS libcups',fmt)
for suffix in ('0','1'):
    f=base/('PS'+suffix)
    subprocess.run(['gs','-q','-dSAFER','-sDEVICE=png16m','-r36','-o',str(f)+'-%d.png',str(f)],check=True)
    for page in (1,2):
        with Image.open(str(f)+'-'+str(page)+'.png') as im:
            assert im.getpixel((10,10))==((page-1)*255,)*3
            assert len(set(im.getpixel((x,im.height//2)) for x in range(im.width)))>10
    print('PASS Ghostscript',f.name)
data=(base/'PCL0').read_bytes()
assert data.startswith(b'\033E\033&l26A') and data.endswith(b'\033*rB\f\033E')
p=0
for page in (0,1):
    p=data.index(b'\033*b0M',p)+5
    for y in range(3357):
        assert data[p:p+7]==b'\033*b291W'
        if y==0: assert data[p+7:p+298]==bytes([255*(1-page)])*291
        p+=298
    assert data[p:p+5]==b'\033*rB\f'
print('PASS PCL page and row framing')
for fmt,cols in [('POS580',384),('POS800',576)]:
    data=(base/fmt).read_bytes()
    assert data[:2]==b'\033@'
    p=2
    for page in range(2):
        height=0
        while data[p:p+4]==b'\x1dv0\x00':
            w,h=struct.unpack_from('<HH',data,p+4)
            assert w==cols//8 and 0<h<=64
            p+=8
            if height==0: assert data[p:p+w]==bytes([255*(1-page)])*w
            height+=h
            p+=w*h
        assert height==cols*842//595 and data[p:p+3]==b'\n\n\n'
        p+=3
    assert p==len(data)
    print('PASS ESC/POS',cols)
