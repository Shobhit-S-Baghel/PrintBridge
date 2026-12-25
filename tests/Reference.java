// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;
import java.io.*;
public final class Reference {
    public static void main(String[] args) throws Exception {
        DataInputStream in = new DataInputStream(new BufferedInputStream(System.in));
        int profile=Integer.parseInt(args[1]);
        BufferedOutputStream out=new BufferedOutputStream(System.out);
        Xqx x=profile==0?new Xqx(out,1):null;
        Zjs z=profile!=0?new Zjs(out,1,profile==2):null;
        Xqx.Page page=(y,lines,row)->{
            int w=profile==0?Xqx.WIDTH:Zjs.WIDTH;
            for(int j=0;j<lines;j++)in.readFully(row,j*Xqx.STRIDE,w/8);
        };
        for (int i=0; i<Integer.parseInt(args[0]); i++) {
            if(x!=null)x.page(page);else z.page(page);
        }
        if(x!=null)x.finish();else z.finish();
    }
}
