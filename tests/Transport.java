package org.printbridge.client;
import java.io.*;
public final class Transport {
    public static void main(String[] args) throws Exception {
        File job=new File(args[0]);
        int[] protocols={-1,Link.RAW,Link.LPR,Link.IPP};
        Plan pdf=Plan.fixed(Format.PDF,false,true);
        for(int k=1;k<=3;k++){
            int mode=protocols[k];
            Link l=new Link("10.0.0.1",mode,Integer.parseInt(args[k]),"lp","/ipp/print");
            if(!l.ipp())l.check();
            Printer p=new Printer("id","Test",l,l.ipp()?Format.AUTO:Format.PDF,false,true);
            l.send(job,p.negotiate(1));
            System.out.println("PASS "+Link.NAMES[mode]);
        }
        try{
            new Link("10.0.0.1",Link.RAW,Integer.parseInt(args[4]),"lp","/ipp/print").send(job,pdf);
            throw new AssertionError("Unreported reset");
        }catch(Link.DeliveryUncertain ok){System.out.println("PASS RAW peer reset after transfer");}
        try{
            new Link("10.0.0.1",Link.LPR,Integer.parseInt(args[5]),"lp","/ipp/print").send(job,pdf);
            throw new AssertionError("Unreported queue rejection");
        }catch(IOException ok){
            if(!ok.getMessage().contains("rejected"))throw ok;
            System.out.println("PASS rejected LPR queue");
        }
        new Link("10.0.0.1",Link.RAW,Integer.parseInt(args[6]),"lp","/ipp/print").check();
        Link secure=new Link("10.0.0.1",Link.IPPS,Integer.parseInt(args[7]),"lp","/ipp/print");
        secure.send(job,Ipp.query(secure).select(Format.AUTO,false,true,1));
        System.out.println("PASS IPPS with trusted loopback certificate");
        Advert found=Advert.make(Advert.IPP,"10.0.0.1",631,"office","Printer","printers/front desk");
        if(!found.link.path.equals("/printers/front%20desk"))throw new AssertionError();
        if(Advert.make(Advert.RAW,"203.0.113.8",9100,"outside","","")!=null)throw new AssertionError();
        if(Format.suggest("HP LaserJet M1005")!=Format.XQX||Format.suggest("Unknown")!=null)
            throw new AssertionError();
        System.out.println("PASS discovery field validation and model hints");
        Ipp.Caps c=new Ipp.Caps();
        c.formats.add("image/jpeg");
        try {c.select(Format.AUTO,false,true,2);throw new AssertionError();}catch(IOException expected){}
        c.formats.add("image/pwg-raster");c.types.add("black_1");c.pwgDpi.add(600);
        Plan pwg=c.select(Format.AUTO,false,true,2);
        if(!pwg.black1||pwg.color||pwg.dpi!=600||pwg.format!=Format.PWG)throw new AssertionError();
        c.types.clear();c.types.add("unknown");
        try {c.select(Format.AUTO,false,true,2);throw new AssertionError();}catch(IOException expected){}
        c.formats.add("image/urf");c.urf.add("SRGB24");c.urfDpi.add(300);
        if(c.select(Format.AUTO,true,true,2).format!=Format.URF)throw new AssertionError();
        c.accepting=false;
        try {c.select(Format.AUTO,false,true,1);throw new AssertionError();}catch(IOException expected){}
        System.out.println("PASS format negotiation, page counts and printer refusal");
        System.out.println("PASS socket-only check");
        for(String host:new String[]{"8.8.8.8","hostname","192.168.1.261","192.168.01.1","172.32.0.1","224.0.0.1"}) {
            try {new Link(host,1,9100,"lp","/ipp/print");throw new AssertionError(host);}
            catch(IllegalArgumentException expected){}
        }
        System.out.println("PASS private address validation");
    }
}
