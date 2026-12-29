package com.mohamed.braille;

/**
 * Braille cell pattern -> Arabic text.
 *
 * Generated from liblouis ar-ar-g1-core.uti (Unified Arabic Braille,
 * Mada / Qatar Assistive Technology Center, LGPL-2.1+). Bit k of the pattern is
 * dot (k+1), the same encoding used by the Angelina dataset and by the
 * DotNeuralNet detector classes.
 */
public final class ArabicBraille {

    private static final String[] MAP = new String[64];

    static {
        MAP[1] = "\u0627";
        MAP[2] = "\u064e";
        MAP[3] = "\u0628";
        MAP[4] = "\u0621";
        MAP[5] = "\u0643";
        MAP[6] = "\u064b";
        MAP[7] = "\u0644";
        MAP[9] = "\u0663";
        MAP[10] = "\u064a";
        MAP[11] = "\u0641";
        MAP[12] = "\u0623";
        MAP[13] = "\u0645";
        MAP[14] = "\u0633";
        MAP[16] = "\u060c";
        MAP[17] = "\u0650";
        MAP[18] = "\u0652";
        MAP[19] = "\u0647";
        MAP[20] = "\u064d";
        MAP[21] = "\u0649";
        MAP[22] = "\u0021";
        MAP[23] = "\u0631";
        MAP[25] = "\u062f";
        MAP[26] = "\u062c";
        MAP[27] = "\u0667";
        MAP[28] = "\u0622";
        MAP[29] = "\u0646";
        MAP[30] = "\u062a";
        MAP[31] = "\u0642";
        MAP[32] = "\u0651";
        MAP[33] = "\u0629";
        MAP[34] = "\u064c";
        MAP[35] = "\u063a";
        MAP[37] = "\u064f";
        MAP[38] = "\u061f";
        MAP[40] = "\u0625";
        MAP[41] = "\u0634";
        MAP[43] = "\u0636";
        MAP[45] = "\u062e";
        MAP[46] = "\u0630";
        MAP[47] = "\u0635";
        MAP[49] = "\u062d";
        MAP[50] = "\u06d4";
        MAP[51] = "\u0624";
        MAP[52] = "\u0029";
        MAP[53] = "\u0632";
        MAP[54] = "\"";
        MAP[55] = "\u0639";
        MAP[57] = "\u062b";
        MAP[58] = "\u0648";
        MAP[61] = "\u0626";
        MAP[62] = "\u0637";
        MAP[63] = "\u0638";
        MAP[0] = " ";
    }

    private ArabicBraille() { }

    public static String toText(int pattern) {
        if (pattern < 0 || pattern >= 64) return "";
        String s = MAP[pattern];
        return s == null ? "" : s;
    }

    public static boolean isNumberSign(int pattern) {
        return pattern == 60; // dots 3456
    }
}
