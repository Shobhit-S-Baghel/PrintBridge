// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;

import java.io.*;
/** Test the exact APK classes on a disposable Android emulator, with no printer. */
public final class DeviceCheck {
    private static void render(File folder,Format fmt,File input)throws Exception{
        File file=new File(folder,fmt.name()+".job");
        Ipp.Caps caps=new Ipp.Caps();
        caps.formats.add(fmt.mime);caps.types.add("srgb_8");caps.urf.add("SRGB24");
        Plan p=fmt.ippOnly()?caps.select(fmt,false,true,1):Plan.fixed(fmt,false,true);
        try(Document doc=new Document(input)){doc.prepare(file,p,1,1,1,m->{});}
        if(file.length()<100)throw new AssertionError(fmt.name());
        System.out.println("PASS "+fmt.name()+" "+file.length());
    }
    public static void main(String[] args)throws Exception{
        File dir=new File(args[0]);
        render(dir,Format.XQX,null);
        render(dir,Format.ZJS,null);
        render(dir,Format.ZPRO,null);
        render(dir,Format.POS58,null);
        render(dir,Format.PDF,null);
        render(dir,Format.PCL,new File(dir,"PDF.job"));
        render(dir,Format.JPEG,null);
        render(dir,Format.URF,new File(dir,"JPEG.job"));
    }
}
