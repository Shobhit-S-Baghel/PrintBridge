// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** A4 or Letter, portrait, one JPEG per page. Streaming avoids keeping all rendered
 * pages in memory, and only pixels from the selected pages are included. */
final class RangePdf {
    interface Jpeg { void write(OutputStream out) throws IOException; }
    private final Counter out;
    private final long[] offsets;
    private final int width, height, pageCount, pw, ph;
    private int written;
    private static class Counter extends FilterOutputStream {
        long size;
        Counter(OutputStream original){super(original);}
        @Override public void write(int i)throws IOException{out.write(i);size++;}
        @Override public void write(byte[] b,int off,int len)throws IOException{
            if(size+len>150L*1024*1024)throw new IOException("Choose fewer pages. This preview exceeds 150 MB.");
            out.write(b,off,len);size+=len;
        }
    }
    private void put(String s)throws IOException{out.write(s.getBytes(StandardCharsets.US_ASCII));}
    private void object(int id)throws IOException{
        offsets[id]=out.size;put(id+" 0 obj\n");
    }
    RangePdf(OutputStream target,int num,int width,int height)throws IOException{
        this(target,num,width,height,595,842);
    }
    RangePdf(OutputStream target,int num,int width,int height,int pw,int ph)throws IOException{
        this.pw=pw;this.ph=ph;
        if(num<1 || num>500)throw new IOException("Select between 1 and 500 pages for a partial PDF.");
        this.width=width;this.height=height;pageCount=num;out=new Counter(target);
        offsets=new long[3+4*num];
        put("%PDF-1.4\n%");out.write(new byte[]{-30,-29,-49,-45,10});
        object(1);put("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        object(2);put("<< /Type /Pages /Count "+num+" /Kids [");
        for(int i=0;i<num;i++)put((3+4*i)+" 0 R ");
        put("] >>\nendobj\n");
    }
    void add(Jpeg image)throws IOException{
        if(written>=pageCount)throw new IOException("Too many PDF pages.");
        int id=3+written*4;
        object(id);
        put("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 "+pw+" "+ph+"] /Resources << /XObject << /Sheet "+
                (id+1)+" 0 R >> >> /Contents "+(id+3)+" 0 R >>\nendobj\n");
        object(id+1);
        put("<< /Type /XObject /Subtype /Image /Width "+width+" /Height "+height+
            " /BitsPerComponent 8 /ColorSpace /DeviceRGB /Filter /DCTDecode /Length "+(id+2)+" 0 R >>\nstream\n");
        long before=out.size; image.write(out);
        long n=out.size-before;
        if(n<=0)throw new IOException("A page could not be prepared.");
        put("\nendstream\nendobj\n");
        object(id+2);put(n+"\nendobj\n");
        object(id+3);
        String draw="q\n"+pw+" 0 0 "+ph+" 0 0 cm\n/Sheet Do\nQ\n";
        put("<< /Length "+draw.length()+" >>\nstream\n"+draw+"endstream\nendobj\n");written++;
    }
    void finish()throws IOException{
        if(written!=pageCount)throw new IOException("Missing PDF pages.");
        long xref=out.size;
        put("xref\n0 "+offsets.length+"\n0000000000 65535 f \n");
        for(int i=1;i<offsets.length;i++)put(String.format(Locale.US,"%010d 00000 n \n",offsets[i]));
        put("trailer\n<< /Size "+offsets.length+" /Root 1 0 R >>\nstartxref\n"+xref+"\n%%EOF\n");
        out.flush();
    }
}
