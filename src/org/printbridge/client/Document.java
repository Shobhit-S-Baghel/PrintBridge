// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;

import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.media.ExifInterface;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.util.Locale;

/** Local rendering. Stream narrow strips for printer-native raster output. */
final class Document implements AutoCloseable {
    interface Observer { void status(String s); }
    private PdfRenderer pdf;
    private int hpWidth,hpHeight;
    private Bitmap photo, tile;
    private int[] pixels;
    private int orient=1;
    final int pages;
    final boolean sample;
    private static final int TILE=640;
    private static final int[] BAYER={
        0,48,12,60,3,51,15,63, 32,16,44,28,35,19,47,31,
        8,56,4,52,11,59,7,55, 40,24,36,20,43,27,39,23,
        2,50,14,62,1,49,13,61, 34,18,46,30,33,17,45,29,
        10,58,6,54,9,57,5,53, 42,26,38,22,41,25,37,21};
    Document(File file) throws IOException {
        sample=file==null;
        if(sample){pages=1;return;}
        boolean isPdf;
        try(InputStream stream=new FileInputStream(file)){
            byte[] header=new byte[1024];
            int n=stream.read(header);
            if(n<5) throw new IOException("This file is empty or incomplete.");
            isPdf=new String(header,0,n,"ISO-8859-1").startsWith("%PDF-");
        }
        if(isPdf) {
            ParcelFileDescriptor fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
            try { pdf=new PdfRenderer(fd); }
            catch(Exception ex){fd.close(); throw new IOException("Cannot open this PDF. Try an unlocked copy.");}
            pages=pdf.getPageCount();
            if(pages<1){close();throw new IOException("No pages found.");}
        } else {
            BitmapFactory.Options opt=new BitmapFactory.Options();
            opt.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(file.getPath(),opt);
            if(opt.outWidth<1 || opt.outHeight<1) throw new IOException("Choose a PDF, JPEG, PNG or WebP file.");
            opt.inSampleSize=1;
            while ((long)opt.outWidth*opt.outHeight/opt.inSampleSize/opt.inSampleSize>7500000 ||
                    Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize>8192) opt.inSampleSize*=2;
            try { orient=new ExifInterface(file.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION,1); }
            catch(Exception ignored) { }
            opt.inJustDecodeBounds=false;
            photo=BitmapFactory.decodeFile(file.getPath(),opt);
            if(photo==null)throw new IOException("Cannot decode this image.");
            pages=1;
        }
    }
    static void stage(InputStream source,File dst) throws IOException {
        if(source==null)throw new IOException("File unavailable.");
        try(InputStream in=source; OutputStream out=new FileOutputStream(dst)){
            byte[] buf=new byte[65536];int n,total=0;
            while((n=in.read(buf))!=-1) {
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                if((total+=n)>150*1024*1024)throw new IOException("Choose a file smaller than 150 MB.");
                out.write(buf,0,n);
            }
        }
    }
    Bitmap preview(int index) throws IOException {
        Bitmap b=Bitmap.createBitmap(440,622,Bitmap.Config.ARGB_8888);
        try(Sheet sheet=new Sheet(index)){ sheet.paint(b,0,440,622); }
        return b;
    }
    /** Generate a single, complete job before opening the data connection. */
    void prepare(File result,Plan plan,int first,int last,int copies,Observer observer)throws IOException{
        if(first<1||first>last||last>pages||copies<1||copies>25)throw new IOException("Check the pages and copies.");
        long total=(long)(last-first+1)*copies;
        if(total>500)throw new IOException("Select at most 500 sheets per job.");
        if(plan.format.laser()){render(result,plan.format,first,last,copies,observer);return;}
        if(plan.format==Format.JPEG&&total!=1)throw new IOException("JPEG supports only one sheet per job.");
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(result),65536)){
            if(plan.format==Format.PDF || plan.format==Format.JPEG){
                images(out,plan,first,last,(int)total,observer);
            }else{
                Raster raster=new Raster(out,plan,(int)total);
                tile=Bitmap.createBitmap(raster.width,64,Bitmap.Config.ARGB_8888);
                for(int i=0;i<total;i++){
                    observer.status("Preparing sheet "+(i+1)+" of "+total);
                    try(Sheet sheet=new Sheet(first-1+i%(last-first+1))){
                        raster.page((top,n,argb)->{
                            sheet.paint(tile,top,raster.width,raster.height);
                            tile.getPixels(argb,0,raster.width,0,0,raster.width,n);
                        });
                    }
                    if(result.length()>200L*1024*1024)throw new IOException("Large print job. Choose fewer pages.");
                }
                raster.finish();
            }
        }
    }
    // PDF pages are rebuilt to avoid forwarding attachments, unused pages or active content.
    private void images(OutputStream out,Plan plan,int first,int last,int total,Observer observer)throws IOException{
        boolean small=Runtime.getRuntime().maxMemory()<155L*1024*1024;
        int w=plan.pixelsX(),h=plan.pixelsY();
        if(small){w=w*2/3;h=h*2/3;}
        RangePdf output=plan.format==Format.PDF?new RangePdf(out,total,w,h,plan.width(),plan.height()):null;
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        try{
            for(int i=0;i<total;i++){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Print cancelled.");
                observer.status("Preparing sheet "+(i+1)+" of "+total);
                try(Sheet sheet=new Sheet(first-1+i%(last-first+1))){sheet.paint(b,0,w,h);}
                if(!plan.color){
                    int[] row=new int[w];
                    for(int y=0;y<h;y++){
                        b.getPixels(row,0,w,0,y,w,1);
                        for(int x=0;x<w;x++){
                            int v=row[x];int l=(77*(v>>16&255)+150*(v>>8&255)+29*(v&255))>>8;
                            row[x]=0xff000000|l*0x010101;
                        }
                        b.setPixels(row,0,w,0,y,w,1);
                    }
                }
                RangePdf.Jpeg jpeg=stream->{
                    if(!b.compress(Bitmap.CompressFormat.JPEG,95,stream))throw new IOException("Could not render JPEG. Check free storage.");
                };
                if(output!=null)output.add(jpeg);else jpeg.write(out);
            }
            if(output!=null)output.finish();
        }finally{b.recycle();}
    }
    private void render(File out,Format language,int first,int last,int copies,Observer observer) throws IOException {
        if(first<1 || first>last || last>pages || copies<1 || copies>25)
            throw new IOException("Check the pages and copies.");
        boolean xqx=language==Format.XQX;
        hpWidth=xqx?Xqx.WIDTH:Zjs.WIDTH;
        hpHeight=xqx?Xqx.HEIGHT:Zjs.HEIGHT;
        if(photo==null){
            tile=Bitmap.createBitmap(hpWidth,TILE,Bitmap.Config.ARGB_8888);
            pixels=new int[hpWidth*Xqx.LINES];
        }
        try(BufferedOutputStream buf=new BufferedOutputStream(new FileOutputStream(out))) {
            Xqx job=xqx?new Xqx(buf,copies):null;
            Zjs z=xqx?null:new Zjs(buf,copies,language==Format.ZPRO);
            for(int p=first;p<=last;p++) {
                observer.status("Preparing page "+p+" of "+last);
                try(Sheet sheet=new Sheet(p-1)) { if(xqx)job.page(sheet);else z.page(sheet); }
                if(out.length()>200L*1024*1024)throw new IOException("Large print job. Print a smaller page range.");
            }
            if(xqx)job.finish();else z.finish();
        }
    }
    private final class Sheet implements AutoCloseable, Xqx.Page {
        final PdfRenderer.Page page;
        final int w,h;
        Sheet(int index) {
            page=pdf!=null? pdf.openPage(index):null;
            w=sample?595:page!=null?page.getWidth():photo.getWidth();
            h=sample?842:page!=null?page.getHeight():photo.getHeight();
        }
        private PhotoRaster raster;
        Matrix transform(int top,int width,int height){
            Matrix m=new Matrix();
            m.setTranslate(-w/2f,-h/2f);
            boolean swap=orient>=5 && orient<=8;
            switch(orient) {
                case 2:m.postScale(-1,1);break;
                case 3:m.postRotate(180);break;
                case 4:m.postScale(1,-1);break;
                case 5:m.postRotate(90);m.postScale(-1,1);break;
                case 6:m.postRotate(90);break;
                case 7:m.postRotate(90);m.postScale(1,-1);break;
                case 8:m.postRotate(-90);break;
                default: break;
            }
            float dw=swap?h:w,dh=swap?w:h;
            if(dw>dh){ m.postRotate(90); float q=dw;dw=dh;dh=q; }
            float s=0.974f*Math.min(width/dw,height/dh);
            m.postScale(s,s);m.postTranslate(width/2f,height/2f-top);
            return m;
        }
        void paint(Bitmap target,int top,int width,int height) {
            target.eraseColor(Color.WHITE);
            Matrix m=transform(top,width,height);
            if(page!=null)page.render(target,null,m,PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
            else {
                Canvas c=new Canvas(target);
                if(sample){c.concat(m);testSheet(c);}
                else c.drawBitmap(photo,m,new Paint(Paint.FILTER_BITMAP_FLAG|Paint.ANTI_ALIAS_FLAG));
            }
        }
        public void draw(int y,int count,byte[] packed) {
            if(photo!=null) {
                if(raster==null)raster=new PhotoRaster(photo,transform(0,hpWidth,hpHeight));
                raster.draw(y,count,packed);
                return;
            }
            int offset=y%TILE;
            if(offset==0)paint(tile,y,hpWidth,hpHeight);
            tile.getPixels(pixels,0,hpWidth,0,offset,hpWidth,count);
            for(int j=0;j<count;j++){
                int dest=j*Xqx.STRIDE;
                for(int x=0;x<hpWidth;x++){
                    int pix=pixels[j*hpWidth+x];
                    int gray=(((pix>>16)&255)*77+((pix>>8)&255)*150+(pix&255)*29)>>8;
                    int threshold=2+4*BAYER[8*((y+j)&7)+(x&7)];
                    if(gray<threshold)packed[dest+(x>>3)]|=(byte)(128>>(x&7));
                }
            }
        }
        public void close(){if(page!=null)page.close();}
    }
    // The same affine transform as the preview, restricted to right-angle
    // rotations and reflections. Precompute sampling weights once so rotated
    // photos need neither a page-sized ARGB bitmap nor repeated canvas draws.
    private static final class Axis {
        final int[] a,b,frac;
        Axis(int length, int limit, int stride, float step, float base) {
            a=new int[length];b=new int[length];frac=new int[length];
            for(int i=0;i<length;i++){
                float v=base+(i+0.5f)*step;
                if(v<0 || v>=limit){a[i]=-1;continue;}
                v=Math.max(0,v-0.5f);
                int n=(int)v;
                a[i]=n*stride;
                b[i]=Math.min(n+1,limit-1)*stride;
                frac[i]=Math.round((v-n)*256);
            }
        }
    }
    private final class PhotoRaster {
        final byte[] gray;
        final Axis x,y;
        PhotoRaster(Bitmap src,Matrix placement) {
            Matrix inv=new Matrix();
            if(!placement.invert(inv))throw new IllegalArgumentException("Invalid image size.");
            float[] m=new float[9];inv.getValues(m);
            int w=src.getWidth(),h=src.getHeight();
            if(Math.abs(m[0])>Math.abs(m[3])){
                x=new Axis(hpWidth,w,1,m[0],m[2]);
                y=new Axis(hpHeight,h,w,m[4],m[5]);
            }else{
                x=new Axis(hpWidth,h,w,m[3],m[5]);
                y=new Axis(hpHeight,w,1,m[1],m[2]);
            }
            gray=new byte[w*h];
            int[] row=new int[w];
            for(int j=0;j<h;j++){
                src.getPixels(row,0,w,0,j,w,1);
                for(int i=0;i<w;i++){
                    int p=row[i];
                    int l=(((p>>16)&255)*77+((p>>8)&255)*150+(p&255)*29)>>8;
                    gray[j*w+i]=(byte)(255-((255-l)*(p>>>24)+127)/255);
                }
            }
        }
        void draw(int top,int count,byte[] packed) {
            for(int j=0;j<count;j++){
                int sy=top+j,a=y.a[sy];
                if(a<0)continue;
                int b=y.b[sy],fy=y.frac[sy],dest=j*Xqx.STRIDE;
                int thresholdRow=(sy&7)*8;
                for(int i=0;i<hpWidth;i++){
                    int l=x.a[i];if(l<0)continue;
                    int r=x.b[i],fx=x.frac[i];
                    int u=(gray[a+l]&255)*(256-fx)+(gray[a+r]&255)*fx;
                    int v=(gray[b+l]&255)*(256-fx)+(gray[b+r]&255)*fx;
                    int value=(u*(256-fy)+v*fy+32768)>>>16;
                    if(value<2+4*BAYER[thresholdRow+(i&7)])
                        packed[dest+(i>>3)]|=(byte)(128>>(i&7));
                }
            }
        }
    }
    private static void testSheet(Canvas c) {
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(12);c.drawText("PRINTBRIDGE    /    PRINT TEST",34,54,p);
        c.drawRect(34,70,561,72,p);
        p.setTextSize(37);c.drawText("Hello from PrintBridge.",34,138,p);
        p.setTextSize(15);p.setTypeface(Typeface.DEFAULT);
        c.drawText("Local network    /    Print alignment and detail check",34,173,p);
        p.setTextSize(11); c.drawText("TONAL RANGE",34,236,p);
        for(int i=0;i<10;i++){int n=i*27; p.setColor(Color.rgb(n,n,n));c.drawRect(34+53*i,250,83+53*i,287,p);}
        for(int n=0;n<6;n++){p.setColor(new int[]{0xff00868c,0xff326abe,0xff9945ad,0xffd14b49,0xffed9625,0xff42a465}[n]);c.drawRect(34+88*n,294,118+88*n,310,p);}
        p.setColor(Color.BLACK); c.drawText("LINE DETAIL",34,343,p);
        for(int i=0;i<80;i++){float x=34+6.6f*i; c.drawRect(x,360,x+0.28f+0.037f*i,389,p);}
        int y=460;
        for(int size:new int[]{8,10,12,16}) {
            p.setTextSize(size);
            c.drawText(String.format(Locale.US,"%d pt     Aa Bb Cc    0123456789    The quick brown fox",size),34,y,p);
            y+=35;
        }
        p.setTextSize(11);c.drawRect(34,767,561,768,p);
        c.drawText("If the lines and text are clear, your printer is ready.",34,793,p);
        c.drawText("1 / 1",537,793,p);
    }
    public void close() {
        if(pdf!=null)pdf.close();
        if(photo!=null)photo.recycle();
        if(tile!=null)tile.recycle();
        pixels=null;
    }
}
