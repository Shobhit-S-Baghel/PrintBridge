// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;

import java.io.*;
import java.net.*;
import java.util.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/** IPP Get-Printer-Attributes and Print-Job. Never retry a submitted job. */
final class Ipp {
    static final class Caps {
        final Set<String> formats=new LinkedHashSet<>(),types=new HashSet<>(),urf=new HashSet<>(),
                modes=new HashSet<>(),media=new HashSet<>();
        final SortedSet<Integer> pwgDpi=new TreeSet<>(),urfDpi=new TreeSet<>();
        int version=0x0200;
        String model="";
        boolean accepting=true,printJob=true;
        private int resolution(SortedSet<Integer> allowed) throws IOException {
            if(allowed.isEmpty())return 300;
            for(int target:new int[]{300,360,600,200,150,180,203})if(allowed.contains(target))return target;
            for(int v:allowed)if(v>=100 && v<=600)return v;
            throw new IOException("The printer needs a raster resolution outside 100–600 dpi.");
        }
        Plan select(Format want,boolean us,boolean rgb,int sheets)throws IOException{
            if(!accepting)throw new IOException("This printer is not accepting jobs. Check its control panel.");
            if(!printJob)throw new IOException("This IPP queue does not offer Print-Job.");
            boolean color=rgb && (modes.isEmpty() || modes.contains("color")||modes.contains("auto"));
            IOException reason=null;
            Format[] order=want==Format.AUTO ? new Format[]{Format.PDF,Format.PWG,Format.URF,Format.PS,Format.PCL,Format.JPEG}:new Format[]{want};
            for(Format f:order){
                if(!formats.contains(f.mime)||f.laser()||f.receipt())continue;
                try{
                    if(f==Format.JPEG&&sheets!=1)throw new IOException("This JPEG path supports just one page and one copy.");
                    if(f==Format.PWG){
                        boolean hasGray=types.isEmpty()||types.contains("sgray_8"),hasColor=types.contains("srgb_8");
                        if(hasColor && (color || !hasGray && !types.contains("black_1")))
                            return new Plan(f,us,color,resolution(pwgDpi),false,this);
                        if(!hasGray && !types.contains("black_1"))throw new IOException("Unsupported PWG raster pixel format.");
                        return new Plan(f,us,false,resolution(pwgDpi),!hasGray,this);
                    }
                    if(f==Format.URF){
                        if(!urf.isEmpty()&&!urf.contains("W8")&&!urf.contains("SRGB24"))
                            throw new IOException("Unsupported Apple Raster pixel format.");
                        return new Plan(f,us,color&&urf.contains("SRGB24"),resolution(urfDpi),false,this);
                    }
                    return new Plan(f,us,color,300,false,this);
                }catch(IOException ex){reason=ex;}
            }
            if(reason!=null) throw reason;
            throw new IOException(formats.isEmpty()?"No printer languages reported. Verify the IPP path.":
                "No match for this format. The queue offers "+Advert.safe(formats.toString(),200)+".");
        }
        void value(String key,int tag,byte[] b){
            if(tag==0x32 && b.length==9 && key.equals("pwg-raster-document-resolution-supported")){
                ByteBuffer buf=ByteBuffer.wrap(b);
                int x=buf.getInt(),y=buf.getInt(),unit=buf.get();
                if(x==y && x>0 && (unit==3||unit==4))pwgDpi.add(unit==3?x:(int)Math.round(x*2.54));
                else pwgDpi.add(0);
                return;
            }
            if(tag==0x22&&key.equals("printer-is-accepting-jobs")&&b.length==1){accepting=b[0]!=0;return;}
            if(tag<0x41||tag>0x49 ||b.length>2048)return;
            String s=new String(b,StandardCharsets.UTF_8).trim(),v=s.toLowerCase(Locale.ROOT);
            switch(key){
                case "document-format-supported":formats.add(v);break;
                case "printer-make-and-model":model=Advert.safe(s,70);break;
                case "pwg-raster-document-type-supported":types.add(v);break;
                case "print-color-mode-supported":modes.add(v);break;
                case "media-supported":media.add(v);break;
                case "urf-supported":
                    for(String p:s.toUpperCase(Locale.ROOT).split(",")){
                        String a=p.trim();urf.add(a);
                        if(a.startsWith("RS"))for(String res:a.substring(2).split("-"))
                            try{urfDpi.add(Integer.parseInt(res));}catch(NumberFormatException ignored){}
                    }
            }
        }
    }
    static Caps query(Link link) throws IOException{
        try{return request(link,0x0200,null,null);}
        catch(OlderPrinter e){return request(link,0x0101,null,null);}
    }
    static void submit(Link l,File job,Plan plan)throws IOException{
        if(plan==null||plan.caps==null)throw new IOException("Missing IPP capabilities.");
        request(l,plan.caps.version,job,plan);
    }
    private static final class OlderPrinter extends IOException{
        private static final long serialVersionUID=1L;
        OlderPrinter(){super("Unsupported IPP version.");}
    }
    private static void attr(DataOutputStream d,int tag,String name,String value)throws IOException{
        d.writeByte(tag);d.writeShort(name.length());d.writeBytes(name);d.writeShort(value.length());d.writeBytes(value);
    }
    private static final String[] FIELDS={"printer-make-and-model","printer-is-accepting-jobs","document-format-supported",
        "pwg-raster-document-type-supported","pwg-raster-document-resolution-supported","urf-supported",
        "print-color-mode-supported","media-supported","operations-supported"};
    private static Caps request(Link l,int version,File job,Plan plan)throws IOException {
        String endpoint=l.host+":"+l.port+l.path;
        boolean tls=l.mode==Link.IPPS;
        int id=1+(int)(System.nanoTime()&0x3fffffffL);
        ByteArrayOutputStream head=new ByteArrayOutputStream();
        DataOutputStream d=new DataOutputStream(head);
        d.writeShort(version);d.writeShort(job==null?11:2);d.writeInt(id);d.writeByte(1);
        attr(d,0x47,"attributes-charset","utf-8");
        attr(d,0x48,"attributes-natural-language","en");
        attr(d,0x45,"printer-uri",(tls?"ipps://":"ipp://")+endpoint);
        if(job==null){
            for(int n=0;n<FIELDS.length;n++)attr(d,0x44,n==0?"requested-attributes":"",FIELDS[n]);
        }else{
            attr(d,0x42,"requesting-user-name","android");attr(d,0x42,"job-name","PrintBridge");
            attr(d,0x49,"document-format",plan.format.mime);
            boolean media=plan.caps.media.contains(plan.media());
            String color=plan.color?"color":"monochrome";
            boolean mode=plan.caps.modes.contains(color);
            if(media||mode)d.writeByte(2);
            if(media)attr(d,0x44,"media",plan.media());
            if(mode)attr(d,0x44,"print-color-mode",color);
        }
        d.writeByte(3);d.flush();
        HttpURLConnection c=(HttpURLConnection)URI.create((tls?"https://":"http://")+endpoint).toURL().openConnection(Proxy.NO_PROXY);
        c.setDoOutput(true);c.setRequestMethod("POST");c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(4500);c.setReadTimeout(job==null?6500:45000);c.setUseCaches(false);
        c.setRequestProperty("Content-Type","application/ipp");c.setRequestProperty("Accept","application/ipp");
        c.setFixedLengthStreamingMode((long)head.size()+(job==null?0:job.length()));
        ScheduledFuture<?> timer=Link.timer.schedule(c::disconnect,job==null?15:240,TimeUnit.SECONDS);
        try{
            try(OutputStream out=c.getOutputStream()){head.writeTo(out);if(job!=null)Link.copy(job,out);}
            int http=c.getResponseCode();
            if(http!=200)throw new IOException("IPP returned HTTP "+http+". Check the queue path and authentication requirements.");
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(c.getInputStream()))){
                return parse(in,id,version);
            }
        }finally{timer.cancel(false);c.disconnect();}
    }
    static Caps parse(DataInputStream d,int id,int version)throws IOException{
        int v=d.readUnsignedShort(),status=d.readUnsignedShort();
        if(d.readInt()!=id||(v>>8)<1||(v>>8)>2)throw new IOException("Invalid IPP response.");
        if(status==0x0503)throw new OlderPrinter();
        if(status>=256)throw new IOException("IPP status 0x"+Integer.toHexString(status)+". Check the queue and printer settings.");
        Caps caps=new Caps();caps.version=version;
        String key="";int group=0,budget=1024*1024;
        boolean operations=false,canPrint=false;
        for(int i=0;i<8192;i++){
            int tag=d.readUnsignedByte();
            if(tag==3){caps.printJob=!operations||canPrint;return caps;}
            if(tag<16){group=tag;key="";continue;}
            int n=d.readUnsignedShort();if(n>255)throw new IOException("Malformed IPP attribute.");
            if(n>0){byte[] name=new byte[n];d.readFully(name);key=new String(name,StandardCharsets.US_ASCII);}
            int len=d.readUnsignedShort();budget-=len+n+5;
            if(budget<0)throw new IOException("IPP reply too large.");
            byte[] value=new byte[len];d.readFully(value);
            if(group!=4)continue;
            if(key.equals("operations-supported")&&tag==0x23&&len==4){
                operations=true;canPrint|=ByteBuffer.wrap(value).getInt()==2;
            }else caps.value(key,tag,value);
        }
        throw new IOException("Too many IPP attributes.");
    }
}
