// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;

import java.io.IOException;

final class Printer {
    final String id,name;
    final Link link;
    final Format format;
    final boolean letter,color;
    Printer(String key,String label,Link network,Format driver,boolean us,boolean rgb){
        if(driver==null)throw new IllegalArgumentException("Choose the language listed in your printer manual.");
        if(driver.ippOnly()&&!network.ipp())throw new IllegalArgumentException("Choose IPP or IPPS for this format.");
        if(network.ipp() && (driver.receipt()||driver.laser()))
            throw new IllegalArgumentException("Use RAW or LPR for this printer language.");
        id=key;name=Advert.safe(label,55);link=network;format=driver;
        letter=us && !driver.laser()&&!driver.receipt();color=rgb&&!driver.mono();
        if(name.isEmpty())throw new IllegalArgumentException("Give this printer a name.");
    }
    Plan negotiate(int sheets) throws IOException {
        if(format==Format.JPEG && sheets>1)throw new IOException("JPEG requires one page and one copy.");
        if(link.ipp())return Ipp.query(link).select(format,letter,color,sheets);
        return Plan.fixed(format,letter,color);
    }
    String diagnostic() throws IOException {
        if(link.ipp()){
            Ipp.Caps caps=Ipp.query(link);
            Plan plan=caps.select(format,letter,color,1);
            return (caps.model.isEmpty()?name:caps.model)+" replied. Selected "+plan.description()+".";
        }
        link.check();
        return link.label()+" responded. Print a test page to confirm the language.";
    }
}
