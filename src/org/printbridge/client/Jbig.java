// SPDX-License-Identifier: GPL-2.0-or-later
// Ported and reduced to the M1005 encoding profile, December 2026.
// Based on Markus Kuhn's JBIG-KIT 2.1 (jbig.c and jbig_ar.c).
// Copyright (C) Markus Kuhn. This program comes without warranty. See COPYING.
package org.printbridge.client;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/** T.82 base layer, two-line template, typical prediction, no adaptive moves. */
final class Jbig {
    // ITU T.82 Table 24, as tabulated by JBIG-KIT.
    private static final int[] SIZE = {
  0x5a1d, 0x2586, 0x1114, 0x080b, 0x03d8, 0x01da, 0x00e5, 0x006f,
  0x0036, 0x001a, 0x000d, 0x0006, 0x0003, 0x0001, 0x5a7f, 0x3f25,
  0x2cf2, 0x207c, 0x17b9, 0x1182, 0x0cef, 0x09a1, 0x072f, 0x055c,
  0x0406, 0x0303, 0x0240, 0x01b1, 0x0144, 0x00f5, 0x00b7, 0x008a,
  0x0068, 0x004e, 0x003b, 0x002c, 0x5ae1, 0x484c, 0x3a0d, 0x2ef1,
  0x261f, 0x1f33, 0x19a8, 0x1518, 0x1177, 0x0e74, 0x0bfb, 0x09f8,
  0x0861, 0x0706, 0x05cd, 0x04de, 0x040f, 0x0363, 0x02d4, 0x025c,
  0x01f8, 0x01a4, 0x0160, 0x0125, 0x00f6, 0x00cb, 0x00ab, 0x008f,
  0x5b12, 0x4d04, 0x412c, 0x37d8, 0x2fe8, 0x293c, 0x2379, 0x1edf,
  0x1aa9, 0x174e, 0x1424, 0x119c, 0x0f6b, 0x0d51, 0x0bb6, 0x0a40,
  0x5832, 0x4d1c, 0x438e, 0x3bdd, 0x34ee, 0x2eae, 0x299a, 0x2516,
  0x5570, 0x4ca9, 0x44d9, 0x3e22, 0x3824, 0x32b4, 0x2e17, 0x56a8,
  0x4f46, 0x47e5, 0x41cf, 0x3c3d, 0x375e, 0x5231, 0x4c0f, 0x4639,
  0x415e, 0x5627, 0x50e7, 0x4b85, 0x5597, 0x504f, 0x5a10, 0x5522,
  0x59eb
    };
    private static final int[] MPS = {
    1,   2,   3,   4,   5,   6,   7,   8,
    9,  10,  11,  12,  13,  13,  15,  16,
   17,  18,  19,  20,  21,  22,  23,  24,
   25,  26,  27,  28,  29,  30,  31,  32,
   33,  34,  35,   9,  37,  38,  39,  40,
   41,  42,  43,  44,  45,  46,  47,  48,
   49,  50,  51,  52,  53,  54,  55,  56,
   57,  58,  59,  60,  61,  62,  63,  32,
   65,  66,  67,  68,  69,  70,  71,  72,
   73,  74,  75,  76,  77,  78,  79,  48,
   81,  82,  83,  84,  85,  86,  87,  71,
   89,  90,  91,  92,  93,  94,  86,  96,
   97,  98,  99, 100,  93, 102, 103, 104,
   99, 106, 107, 103, 109, 107, 111, 109,
  111
    };
    private static final int[] LPS = {
  129,  14,  16,  18,  20,  23,  25,  28,
   30,  33,  35,   9,  10,  12, 143,  36,
   38,  39,  40,  42,  43,  45,  46,  48,
   49,  51,  52,  54,  56,  57,  59,  60,
   62,  63,  32,  33, 165,  64,  65,  67,
   68,  69,  70,  72,  73,  74,  75,  77,
   78,  79,  48,  50,  50,  51,  52,  53,
   54,  55,  56,  57,  58,  59,  61,  61,
  193,  80,  81,  82,  83,  84,  86,  87,
   87,  72,  72,  74,  74,  75,  77,  77,
  208,  88,  89,  90,  91,  92,  93,  86,
  216,  95,  96,  97,  99,  99,  93, 223,
  101, 102, 103, 104,  99, 105, 106, 107,
  103, 233, 108, 109, 110, 111, 238, 112,
  240
    };
    private final int[] state = new int[1024];
    private final Stripe data = new Stripe();
    private int a, c, pending, freeBits, carry;
    private byte[] above;
    private boolean previousRepeat;

    Jbig(int stride) { above = new byte[stride]; }

    // The probability estimates and previous line persist across SDNORM stripes.
    byte[] stripe(byte[] bits, int lines) {
        final int stride = above.length;
        if (bits.length < stride * lines || lines < 1 || lines > 128)
            throw new IllegalArgumentException("Invalid band");
        data.reset();
        a = 65536; c = 0; pending = 0; freeBits = 11; carry = -1;
        for (int y = 0; y < lines; y++) {
            int offset = y * stride;
            boolean repeated = true;
            for (int b = 0; b < stride; b++) {
                if (bits[offset + b] != above[b]) { repeated = false; break; }
            }
            code(0x195, previousRepeat == repeated ? 1 : 0);
            previousRepeat = repeated;
            if (repeated) continue;
            int row = 0, prev = (above[0] & 255) << 8;
            for (int i = 0; i < stride; i++) {
                row |= bits[offset + i] & 255;
                if (i+1 < stride) prev |= above[i+1] & 255;
                for (int k = 0; k < 8; k++) {
                    row <<= 1; prev <<= 1;
                    int ctx = ((prev >>> 10) & 1008) | ((row >>> 9) & 15);
                    code(ctx, (row >>> 8) & 1);
                }
            }
            System.arraycopy(bits, offset, above, 0, stride);
        }
        finish();
        return data.terminated();
    }

    private static final class Stripe extends ByteArrayOutputStream {
        byte[] terminated() {
            while (count > 0 && buf[count-1] == 0) count--;
            write(0xff); write(2);
            return Arrays.copyOf(buf, count);
        }
    }
    private void stuff(int b) {
        data.write(b);
        if (b == 255) data.write(0);
    }
    private void emit(int extra, boolean follow) {
        if (carry >= 0) stuff(carry + extra);
        if (follow || extra == 0) {
            for (int i=0; i<pending; i++) stuff(extra==0 ? 255 : 0);
        }
        pending = 0;
    }
    private void code(int context, int pixel) {
        int st = state[context];
        int index = st & 127, estimate = SIZE[index];
        a -= estimate;
        boolean rare = (st >>> 7) != pixel;
        if (!rare && a >= 32768) return;
        if (rare == (a >= estimate)) { c += a; a = estimate; }
        state[context] = (st & 128) ^ (rare ? LPS[index] : MPS[index]);
        do {
            a <<= 1; c <<= 1;
            if (--freeBits == 0) {
                int out = c >>> 19;
                if (out == 255) pending++;
                else {
                    emit(out >>> 8, true);
                    carry = out & 255;
                }
                c &= 0x7ffff;
                freeBits = 8;
            }
        } while (a < 32768);
    }
    private void finish() {
        int end = (c + a - 1) & 0xffff0000;
        if (end < c) end += 0x8000;
        end <<= freeBits;
        boolean more = (end & 0x7fff800) != 0;
        emit((end & 0xf8000000) != 0 ? 1 : 0, more);
        if (more) {
            stuff((end >>> 19) & 255);
            if ((end & 0x7f800) != 0) stuff((end >>> 11) & 255);
        }
    }
}
