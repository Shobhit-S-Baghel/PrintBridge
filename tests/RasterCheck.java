// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;
import java.io.*;
import java.util.*;

public class RasterCheck {
    public static void main(String[] args)throws Exception{
        for(Format f:new Format[]{Format.PWG,Format.URF,Format.PCL,Format.PS,Format.POS58,Format.POS80}){
            int variants=f==Format.PWG?3:f.mono()?1:2;
            for(int i=0;i<variants;i++){
                Plan p=new Plan(f,i==1,i==1,300,i==2,null);
                try(OutputStream out=new BufferedOutputStream(new FileOutputStream(new File(args[0],f.name()+i)))){
                    Raster r=new Raster(out,p,2);
                    for(int page=0;page<2;page++){
                        final int mark=page==0?0xff000000:0xffffffff;
                        r.page((y,n,a)->{
                            for(int j=0;j<n;j++){
                                Arrays.fill(a,j*r.width,(j+1)*r.width,mark);
                                if(j+y>r.height/4 && j+y<3*r.height/4)
                                    for(int x=0;x<r.width;x++)a[j*r.width+x]=0xff000000|((x%237)*0x010101);
                            }
                        });
                    }
                    r.finish();
                }
            }
        }
    }
}
