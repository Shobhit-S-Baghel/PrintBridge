// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Writes just one band of pixels at a time. No Android dependencies. */
final class Raster {
    interface Rows { void paint(int y,int count,int[] argb)throws IOException; }
    private final DataOutputStream out;
    private final Plan plan;
    private final Format f;
    final int width,height;
    private final int total,channels;
    private int page;
    private final int[] pixels;
    private final byte[] row,packed;
    private static final byte[] HEX="0123456789ABCDEF".getBytes(StandardCharsets.US_ASCII);
    private static final int[] BAYER={
        0,48,12,60,3,51,15,63,32,16,44,28,35,19,47,31,
        8,56,4,52,11,59,7,55,40,24,36,20,43,27,39,23,
        2,50,14,62,1,49,13,61,34,18,46,30,33,17,45,29,
        10,58,6,54,9,57,5,53,42,26,38,22,41,25,37,21};
    private static final int BAND=64;
    Raster(OutputStream stream,Plan p,int sheets)throws IOException{
        out=new DataOutputStream(stream);plan=p;f=p.format;total=sheets;
        if(f.receipt()){
            width=f==Format.POS58?384:576;height=width*842/595;
        }else if(f==Format.PCL){
            width=(p.pixelsX()-150)&~7;height=p.pixelsY()-150;
        }else{width=p.pixelsX();height=p.pixelsY();}
        boolean forceRgb=p.caps!=null && (f==Format.PWG && !p.caps.types.isEmpty()&&!p.caps.types.contains("sgray_8")&&!p.black1
                ||f==Format.URF&&!p.caps.urf.isEmpty()&&!p.caps.urf.contains("W8"));
        channels=p.color||forceRgb?3:1;
        pixels=new int[width*BAND];
        row=new byte[p.black1||f==Format.PCL||f.receipt()?(width+7)/8:width*channels];
        packed=new byte[row.length*2+4];
        switch(f){
            case PWG: out.writeBytes("RaS2");break;
            case URF: out.writeBytes("UNIRAST\0");out.writeInt(total);break;
            case PS:
                out.writeBytes("%!PS-Adobe-3.0\n%%Creator: PrintBridge\n%%LanguageLevel: 2\n%%Pages: "+total+
                    "\n%%EndComments\n<< /PageSize ["+p.width()+" "+p.height()+"] >> setpagedevice\n");break;
            case PCL: out.writeBytes("\033E\033&l"+(p.letter?2:26)+"A\033&l0O\033&l0E\033&u300D");break;
            case POS58: case POS80: out.writeBytes("\033@");break;
            default: throw new IOException("Unexpected raster language");
        }
    }
    private void header() throws IOException {
        if(f==Format.URF){
            ByteBuffer b=ByteBuffer.allocate(32);
            b.put((byte)(channels*8)).put((byte)(channels==3?1:0)).put((byte)1);
            b.position(12);b.putInt(width).putInt(height).putInt(plan.dpi);
            out.write(b.array());return;
        }
        ByteBuffer b=ByteBuffer.allocate(1796);
        b.put("PwgRaster".getBytes(StandardCharsets.US_ASCII));
        b.putInt(276,plan.dpi).putInt(280,plan.dpi).putInt(340,1);
        b.putInt(352,plan.width()).putInt(356,plan.height());
        b.putInt(372,width).putInt(376,height);
        b.putInt(384,plan.black1?1:8).putInt(388,plan.black1?1:8*channels).putInt(392,row.length);
        b.putInt(400,plan.black1?3:channels==3?19:18).putInt(420,channels);
        b.putInt(452,total).putInt(456,1).putInt(460,1).putInt(480,0xffffff);
        b.position(1732);b.put(plan.media().getBytes(StandardCharsets.US_ASCII));
        out.write(b.array());
    }
    private static boolean same(byte[] a,int pos,int stride){
        for(int n=0;n<stride;n++)if(a[pos+n]!=a[pos+stride+n])return false;
        return true;
    }
    /** PWG and URF count whole pixels. PostScript counts octets. */
    static int pack(byte[] a,byte[] b,int step,boolean ps) {
        int end=a.length,i=0,o=0;
        while(i<end){
            int begin=i;
            if(i+step<end && same(a,i,step)){
                i+=step;
                while(i+step<end && i-begin<127*step && same(a,i,step))i+=step;
                i+=step;
                int n=(i-begin)/step;
                b[o++]=(byte)(ps?257-n:n-1);
                System.arraycopy(a,begin,b,o,step);o+=step;
            }else{
                i+=step;
                while(i<end && i-begin<128*step && (i+step==end || !same(a,i,step)))i+=step;
                int n=(i-begin)/step;
                b[o++]=(byte)(ps?n-1:n==1?0:257-n);
                System.arraycopy(a,begin,b,o,i-begin);o+=i-begin;
            }
        }
        return o;
    }
    private void samples(int start,int y){
        boolean mono=f.receipt()||f==Format.PCL||plan.black1;
        if(mono)Arrays.fill(row,(byte)0);
        int dst=0;
        for(int x=0;x<width;x++){
            int p=pixels[start+x],r=p>>>16&255,g=p>>>8&255,b=p&255;
            int gray=(77*r+150*g+29*b)>>8;
            if(mono){
                if(gray<2+4*BAYER[(y&7)*8+(x&7)])row[x>>3]|=(byte)(128>>(x&7));
            }else if(channels==1)row[dst++]=(byte)gray;
            else{
                row[dst++]=(byte)(plan.color?r:gray);
                row[dst++]=(byte)(plan.color?g:gray);
                row[dst++]=(byte)(plan.color?b:gray);
            }
        }
    }
    private void psStart()throws IOException{
        String decode=channels==1?"0 1":"0 1 0 1 0 1";
        out.writeBytes("%%Page: "+page+" "+page+"\ngsave\n"+plan.width()+" "+plan.height()+" scale\n"+
            (channels==1?"/DeviceGray":"/DeviceRGB")+" setcolorspace\n"+
            "{ /hex currentfile /ASCIIHexDecode filter def /src hex /RunLengthDecode filter def\n"+
            "<< /ImageType 1 /Width "+width+" /Height "+height+" /BitsPerComponent 8 /Decode ["+decode+"]\n"+
            "/ImageMatrix ["+width+" 0 0 -"+height+" 0 "+height+"] /DataSource src >> image\n"+
            "src flushfile hex flushfile } exec\n");
    }
    void page(Rows painter)throws IOException{
        page++;
        if(f==Format.PS)psStart();
        if(f==Format.PWG||f==Format.URF)header();
        if(f==Format.PCL)out.writeBytes("\033*p20X\033*p20Y\033*t300R\033*r"+width+"S\033*r"+height+"T\033*r1A\033*b0M");
        for(int top=0;top<height;top+=BAND){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Print cancelled.");
            int lines=Math.min(BAND,height-top);
            painter.paint(top,lines,pixels);
            if(f.receipt()){
                out.writeBytes("\035v0\0");out.writeByte(row.length);out.writeByte(0);out.writeByte(lines);out.writeByte(0);
            }
            for(int i=0;i<lines;i++){
                samples(i*width,top+i);
                if(f==Format.PCL){out.writeBytes("\033*b"+row.length+"W");out.write(row);}
                else if(f.receipt())out.write(row);
                else if(f==Format.PS){
                    int size=pack(row,packed,1,true);
                    for(int j=0;j<size;j++){
                        int v=packed[j]&255;out.write(HEX[v>>>4]);out.write(HEX[v&15]);if(j%60==59)out.write(10);
                    }
                    out.write(10);
                }else{
                    out.write(0); // One occurrence of this row.
                    out.write(packed,0,pack(row,packed,channels,false));
                }
            }
        }
        if(f==Format.PS)out.writeBytes("80>\ngrestore\nshowpage\n");
        if(f==Format.PCL)out.writeBytes("\033*rB\f");
        if(f.receipt())out.writeBytes("\n\n\n");
    }
    void finish()throws IOException{
        if(page!=total)throw new IOException("Incomplete job.");
        if(f==Format.PS)out.writeBytes("%%EOF\n");
        if(f==Format.PCL)out.writeBytes("\033E");
        out.flush();
    }
}
