// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;
import java.io.*;
import java.nio.file.Files;
public final class RangeCheck {
    public static void main(String[] args)throws Exception{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        RangePdf pdf=new RangePdf(bytes,args.length-1,248,351);
        for(int i=1;i<args.length;i++){
            final File jpg=new File(args[i]);
            pdf.add(out->Files.copy(jpg.toPath(),out));
        }
        pdf.finish();
        Files.write(new File(args[0]).toPath(),bytes.toByteArray());
        try{new RangePdf(bytes,0,1,1);throw new AssertionError();}catch(IOException expected){}
        try{new RangePdf(bytes,501,1,1);throw new AssertionError();}catch(IOException expected){}
        try{new RangePdf(bytes,2,1,1).finish();throw new AssertionError();}catch(IOException expected){}
    }
}
