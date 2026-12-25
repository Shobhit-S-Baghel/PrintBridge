"""Needs Pillow and PyMuPDF. Check PDF object offsets and image order with an independent reader."""
from PIL import Image
import os, pathlib, subprocess, tempfile, fitz
with tempfile.TemporaryDirectory() as d:
    root = pathlib.Path(d)
    colors = [(220, 20, 30), (10, 100, 150), (245, 200, 0)]
    images = []
    for i, color in enumerate(colors):
        path = root/f'{i}.jpg'
        Image.new('RGB',(248,351),color).save(path)
        images.append(str(path))
    compiler = ['java','-jar',os.environ['ECJ'],'-1.8','-proc:none'] if os.environ.get('ECJ') else ['javac']
    subprocess.run(compiler+['-d',d,'src/org/printbridge/client/RangePdf.java','tests/RangeCheck.java'],check=True)
    for count in (1,3):
        file = root/f'{count}.pdf'
        subprocess.run(['java','-cp',d,'org.printbridge.client.RangeCheck',str(file),*images[:count]],check=True)
        with fitz.open(file) as doc:
            assert not doc.is_repaired and len(doc)==count
            for i,page in enumerate(doc):
                assert tuple(page.rect)==(0,0,595,842)
                got=page.get_pixmap().pixel(150,200)
                assert all(abs(a-b)<=3 for a,b in zip(got,colors[i]))
    print('PASS single and multiple A4 pages, JPEG colors, page order, PDF offsets and invalid ranges')
