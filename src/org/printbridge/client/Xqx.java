// SPDX-License-Identifier: GPL-2.0-or-later
// Android stream writer adapted from foo2xqx.c and xqx.h by Rick Richardson
// and contributors, December 2026. See NOTICE and COPYING for attribution.
package org.printbridge.client;

import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

final class Xqx {
    // foo2xqx-wrapper A4: 4960x7016, less 88px on each side and 84px top/bottom.
    static final int WIDTH = 4784, HEIGHT = 6848, PADDED = 4864;
    static final int STRIDE = PADDED/8, LINES = 128;
    private final DataOutputStream out;
    private int copies;
    private boolean first;
    private final byte[] block = new byte[65536];
    private int used;
    interface Page { void draw(int y, int n, byte[] packed) throws IOException; }
    Xqx(OutputStream stream, int n) throws IOException {
        if (n<1 || n>99) throw new IllegalArgumentException("Invalid copies");
        copies = n;
        out = new DataOutputStream(stream);
        start(out);
        out.writeBytes(",XQX");
        chunk(1,7);
        item(0x80000000,84); item(0x10000005,1); item(0x10000001,0);
        item(0x10000002,0); item(0x10000000,0); item(0x10000003,1); endItems();
    }
    static void start(DataOutputStream out)throws IOException {
        String stamp = new SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(new Date());
        out.writeBytes("\033%-12345X@PJL JOB\n@PJL SET JAMRECOVERY=OFF\n@PJL SET DENSITY=3\n"
            + "@PJL SET ECONOMODE=OFF\n@PJL SET RET=MEDIUM\n@PJL INFO STATUS\n"
            + "@PJL USTATUS DEVICE = ON\n@PJL USTATUS JOB = ON\n@PJL USTATUS PAGE = ON\n"
            + "@PJL USTATUS TIMED = 30\n@PJL SET JOBATTR=\"JobAttr4=" + stamp + "\"\0\033%-12345X");
    }
    private void chunk(int type,int value) throws IOException {
        out.writeInt(type); out.writeInt(value);
    }
    private void item(int type,int value) throws IOException {
        chunk(type,4); out.writeInt(value);
    }
    private void endItems() throws IOException { item(0x80000001,0xdeadbeef); }
    void page(Page image) throws IOException {
        chunk(3,15);
        item(0x80000000,180); item(0x20000005,copies); item(0x20000006,7);
        item(0x20000000,1); item(0x20000007,1); item(0x20000008,600);
        item(0x20000009,600); item(0x2000000d,PADDED); item(0x2000000e,HEIGHT);
        item(0x2000000a,1); item(0x2000000f,WIDTH); item(0x20000010,HEIGHT);
        item(0x20000011,0); item(0x20000001,9); endItems();
        Jbig enc = new Jbig(STRIDE);
        byte[] band = new byte[STRIDE * LINES];
        used=0; first=true;
        for (int y=0; y<HEIGHT; y+=LINES) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Stopped");
            int lines = Math.min(LINES, HEIGHT-y);
            Arrays.fill(band,(byte)0);
            image.draw(y,lines,band);
            byte[] bytes = enc.stripe(band,lines);
            int pos = 0;
            while (pos < bytes.length) {
                int n = Math.min(block.length-used,bytes.length-pos);
                System.arraycopy(bytes,pos,block,used,n);
                pos+=n; used+=n;
                if (used==block.length) emitBlock();
            }
        }
        if (used!=0) emitBlock();
        chunk(4,0);
    }
    private void emitBlock() throws IOException {
        chunk(5,4); item(0x80000000,first?64:48); item(0x40000000,0);
        if (first) {
            chunk(0x40000002,20);
            out.writeInt(0x100); out.writeInt(PADDED); out.writeInt(HEIGHT);
            out.writeInt(LINES); out.writeInt(0x35c);
        } else item(0x40000003,1);
        endItems();
        chunk(7,used); out.write(block,0,used); chunk(6,0);
        first=false; used=0;
    }
    void finish() throws IOException {
        chunk(2,0); out.writeBytes("\033%-12345X@PJL EOJ\n\033%-12345X"); out.flush();
    }
}
