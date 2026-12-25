// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;


/** Convert DNS-SD fields to a selectable local destination. No network access. */
final class Advert {
    static final String RAW="_pdl-datastream._tcp", LPR="_printer._tcp", IPP="_ipp._tcp", IPPS="_ipps._tcp";
    static final String[] TYPES={RAW,IPP,LPR,IPPS};
    final String title, details;
    final Link link;
    private Advert(String t,String d,Link l){title=t;details=d;link=l;}
    static String safe(String raw,int limit) {
        if(raw==null)return "";
        String clean=raw.replaceAll("[\\p{Cntrl}\\p{Cf}\\p{Zl}\\p{Zp}]","").trim();
        return clean.substring(0,Math.min(clean.length(),limit));
    }
    static Advert make(String type,String host,int port,String name,String model,String resource){
        String text=safe(name,60),device=safe(model,42);
        if(port<1 || port>65535 || port==20005)return null;
        try{new Link(host,Link.RAW,9100,"lp","/");}catch(IllegalArgumentException e){return null;}
        if(!device.isEmpty())text=device;
        if(text.isEmpty())text="Printer";
        int mode;
        if(type.equals(RAW))mode=Link.RAW;
        else if(type.equals(IPP))mode=Link.IPP;
        else if(type.equals(LPR))mode=Link.LPR;
        else if(type.equals(IPPS))mode=Link.IPPS;
        else return null;
        String rp=resource==null?"":resource.trim();
        String path="/ipp/print",queue="lp",extra="";
        if(mode==Link.IPP||mode==Link.IPPS){
            if(!rp.isEmpty())path=(rp.startsWith("/")?rp:"/"+rp).replace(" ","%20");
            extra=" · "+safe(path,64);
        } else if(mode==Link.LPR){
            if(!rp.isEmpty())queue=rp;
            extra=" · "+safe(queue,48);
        }
        String details=Link.NAMES[mode]+" · "+host+":"+port+extra;
        Link target=null;
        try{target=new Link(host,mode,port,queue,path);}
        catch(IllegalArgumentException unsupported){details+=" · check queue or path";}
        return new Advert(text,details,target);
    }
}
