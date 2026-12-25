// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;

/** Immutable negotiated output for one job. */
final class Plan {
    final Format format;
    final int dpi;
    final boolean letter,color,black1;
    final Ipp.Caps caps;
    Plan(Format f,boolean us,boolean rgb,int resolution,boolean bilevel,Ipp.Caps c){
        format=f;letter=us && !f.laser() && !f.receipt();color=rgb && !f.mono()&&!bilevel;
        dpi=resolution;black1=bilevel;caps=c;
    }
    static Plan fixed(Format f,boolean us,boolean rgb){
        if(f.ippOnly())throw new IllegalArgumentException("Choose a printer language for this connection.");
        return new Plan(f,us,rgb,f.laser()?600:300,false,null);
    }
    String media(){return letter?"na_letter_8.5x11in":"iso_a4_210x297mm";}
    int width(){return letter?612:595;}
    int height(){return letter?792:842;}
    int pixelsX(){return letter?dpi*17/2:dpi*2100/254;}
    int pixelsY(){return letter?dpi*11:dpi*2970/254;}
    String description(){
        String label=format==Format.XQX?"HP XQX":format.label;
        return label+" · "+(format.receipt()?"Receipt":letter?"Letter":"A4")+" · "+(color?"Color":"Mono");
    }
}
