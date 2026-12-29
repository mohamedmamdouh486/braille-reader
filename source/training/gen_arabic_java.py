import re, os
lines = open('/workspace/ar.uti', encoding='utf-8').read().split('\n')
entries = {}
for line in lines:
    line = line.split('#')[0].strip()
    if not line:
        continue
    parts = line.split()
    if len(parts) != 3:
        continue
    kind, ch, dots = parts
    if kind not in ('letter', 'punctuation', 'digit', 'sign'):
        continue
    m = re.fullmatch(r'\\x([0-9a-fA-F]{4})', ch)
    if m:
        ch = chr(int(m.group(1), 16))
    if '-' in dots or len(ch) != 1:
        continue
    try:
        pat = sum(1 << (int(d) - 1) for d in dots)
    except ValueError:
        continue
    if pat > 63:
        continue
    entries.setdefault(pat, ch)


def esc(c):
    if ord(c) == 0x22:
        return '\\"'
    if ord(c) == 0x5c:
        return '\\\\'
    return '\\u%04x' % ord(c)


rows = sorted(entries.items())
body = '\n'.join('        MAP[%d] = "%s";' % (p, esc(c)) for p, c in rows)

java = '''package com.mohamed.braille;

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
%s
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
''' % body

os.makedirs('/workspace/app/src/main/java/com/mohamed/braille', exist_ok=True)
open('/workspace/app/src/main/java/com/mohamed/braille/ArabicBraille.java', 'w', encoding='utf-8').write(java)
print('entries', len(rows))
