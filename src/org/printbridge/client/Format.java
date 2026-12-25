// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;

/** A printer language is independent of the connection used to deliver it. */
enum Format {
    AUTO("Automatic · ask the IPP printer", "", "Reads supported formats before sending a page."),
    XQX("HP LaserJet M1005 · XQX","application/octet-stream","A4 · 600 dpi · mono. For the M1005 and compatible XQX devices. Other XQX models may need firmware."),
    ZJS("HP 1018 / 1020 / 1022 · ZjStream","application/octet-stream","A4 · 600 dpi · mono. Experimental. Some models require firmware loaded separately at power-up."),
    ZPRO("HP Pro P1102 / P1566 · ZjStream","application/octet-stream","A4 · 600 dpi · mono. Experimental. No firmware downloads included."),
    PDF("PDF Direct", "application/pdf","For queues that accept a complete PDF. Selected pages are rendered on the phone."),
    PS("PostScript Level 2 or 3","application/postscript","For printers with PostScript support or compatible emulation."),
    PCL("PCL 5 / 5e / 5c","application/vnd.hp-pcl","300 dpi monochrome raster. Requires PCL 5 support. PCL XL alone is incompatible."),
    PWG("PWG Raster","image/pwg-raster","For compatible IPP printers. Uses a supported raster resolution and pixel format."),
    URF("Apple Raster · URF","image/urf","For IPP printers that accept URF. Uses W8 or SRGB24."),
    JPEG("JPEG Direct","image/jpeg","One page and one copy per job. Check your printer’s default photo paper settings."),
    POS58("ESC/POS · 384 dots","application/octet-stream","Compact receipt output using GS v 0. No cutter or cash drawer commands."),
    POS80("ESC/POS · 576 dots","application/octet-stream","Wide receipt output using GS v 0. No cutter or cash drawer commands.");
    final String label,mime,note;
    Format(String l,String m,String n){label=l;mime=m;note=n;}
    boolean receipt(){return this==POS58||this==POS80;}
    boolean laser(){return this==XQX||this==ZJS||this==ZPRO;}
    boolean mono(){return laser()||this==PCL||receipt();}
    boolean ippOnly(){return this==AUTO||this==PWG||this==URF;}
    static Format suggest(String name) {
        String model=" "+name.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]+"," ")+" ";
        if(model.contains(" HP ")||model.contains(" LASERJET ")||model.contains(" HEWLETT ")){
            if(model.matches(".* (M1005|M1120|P1005|P1006|P1007|P1008|P1505) .*"))return XQX;
            if(model.matches(".* (1018|1020|1022|M1319|P2035N?) .*"))return ZJS;
            if(model.matches(".* (M12[AW]|P1102W?|P1566|P1606DN) .*"))return ZPRO;
        }
        return null;
    }
    @Override public String toString(){return label;}
}
