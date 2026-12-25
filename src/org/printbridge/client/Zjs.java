// SPDX-License-Identifier: GPL-2.0-or-later
// Monochrome variant of foo2zjs by Rick Richardson and contributors.
// See assets/NOTICE. Android port, December 2026.
package org.printbridge.client;

import java.io.*;
import java.util.Arrays;

/** A4 clipped by 96 dots on each edge. Both formats pad rows to 4864 bits. */
final class Zjs {
    static final int WIDTH=4768, HEIGHT=6824;
    private final DataOutputStream out;
    private final boolean pro;
    private final int copies;
    Zjs(OutputStream stream,int copies,boolean pro) throws IOException {
        if(copies<1||copies>99)throw new IllegalArgumentException("Invalid copies");
        this.pro=pro;this.copies=copies;
        out=new DataOutputStream(stream);
        Xqx.start(out);
        out.writeBytes("JZJZ");
        if(pro)record(0,0,1,0,2,1);
        else record(0,0,1,0,2,1,0,0);
    }
    private void record(int type,int bytes,int...pairs)throws IOException {
        int size=6*pairs.length;
        out.writeInt(16+size+bytes);
        out.writeInt(type);out.writeInt(pairs.length/2);
        out.writeShort(size);out.writeShort(0x5a5a);
        for(int n=0;n<pairs.length;n+=2){
            out.writeInt(12);out.writeShort(pairs[n]);out.writeShort(0x100);out.writeInt(pairs[n+1]);
        }
    }
    void page(Xqx.Page sheet)throws IOException{
        if(pro)record(2,0,17,WIDTH,18,HEIGHT,16,1,12,WIDTH,13,HEIGHT,7,1,8,600,9,600,22,1,5,7,4,copies,3,9,6,1);
        else record(2,0,23,0,17,WIDTH,18,HEIGHT,16,1,12,WIDTH,13,HEIGHT,7,1,8,600,9,600,5,7,4,copies,3,9,6,1);
        record(4,20);
        out.writeInt(0x100);out.writeInt(Xqx.PADDED);out.writeInt(HEIGHT);
        out.writeInt(Xqx.LINES);out.writeInt(0x35c);
        byte[] stripe=new byte[Xqx.STRIDE*Xqx.LINES],block=new byte[65536];
        int used=0;
        Jbig encoder=new Jbig(Xqx.STRIDE);
        for(int y=0;y<HEIGHT;y+=Xqx.LINES){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Stopped");
            int lines=Math.min(HEIGHT-y,Xqx.LINES);
            Arrays.fill(stripe,(byte)0);
            sheet.draw(y,lines,stripe);
            byte[] b=encoder.stripe(stripe,lines);
            for(int i=0;i<b.length;){
                if(used==block.length){
                    record(5,used);out.write(block);used=0;
                }
                int n=Math.min(b.length-i,block.length-used);
                System.arraycopy(b,i,block,used,n);i+=n;used+=n;
            }
        }
        int padding=16+((-used)&3);
        record(5,used+padding);out.write(block,0,used);out.write(new byte[padding]);
        record(6,0);record(3,0);
    }
    void finish()throws IOException{
        record(1,0);out.writeBytes("\033%-12345X@PJL EOJ\n\033%-12345X");out.flush();
    }
}
