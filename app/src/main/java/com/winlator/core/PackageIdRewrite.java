package com.winlator.core;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import app.gamenative.BuildConfig;

/**
 * DualDeck: the game runtime (imagefs, box64, libredirect...) is built for GameNative's app ID,
 * app.gamenative, and has its folder (/data/data/app.gamenative/...) compiled in. DualDeck has its
 * own ID of the same length, so while archives are unpacked every "app.gamenative" is swapped
 * for DualDeck's ID byte for byte. Equal lengths keep every offset in the compiled files intact.
 */
public final class PackageIdRewrite {
    private PackageIdRewrite() {}

    static final byte[] FROM = "app.gamenative".getBytes(StandardCharsets.US_ASCII);
    static final byte[] TO = BuildConfig.APPLICATION_ID.getBytes(StandardCharsets.US_ASCII);

    /** True when this build has an ID other than app.gamenative that can be swapped in. */
    public static boolean needed() {
        return TO.length == FROM.length && !BuildConfig.APPLICATION_ID.equals("app.gamenative");
    }

    public static String rewrite(String text) {
        if (text == null || !needed()) return text;
        return text.replace("app.gamenative", BuildConfig.APPLICATION_ID);
    }

    public static OutputStream wrap(OutputStream out) {
        return needed() ? new Stream(out) : out;
    }

    /** Swaps the ID in everything written through it, including matches split across writes. */
    static final class Stream extends FilterOutputStream {
        private final byte[] pending = new byte[FROM.length];
        private int matched = 0;

        Stream(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int b) throws IOException {
            byte v = (byte) b;
            while (true) {
                if (v == FROM[matched]) {
                    pending[matched++] = v;
                    if (matched == FROM.length) {
                        out.write(TO);
                        matched = 0;
                    }
                    return;
                }
                if (matched == 0) {
                    out.write(v);
                    return;
                }
                // FROM has no repeating prefix past its first byte, so a broken match only
                // needs its first byte flushed and the rest checked again.
                out.write(pending[0]);
                int rest = matched - 1;
                matched = 0;
                for (int i = 0; i < rest; i++) write(pending[i + 1]);
            }
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            int end = off + len;
            int start = off;
            for (int i = off; i < end; i++) {
                if (matched == 0 && b[i] != FROM[0]) continue;
                if (i > start) out.write(b, start, i - start);
                write(b[i]);
                start = i + 1;
            }
            if (start < end) out.write(b, start, end - start);
        }

        @Override
        public void flush() throws IOException {
            out.flush();
        }

        @Override
        public void close() throws IOException {
            if (matched > 0) {
                out.write(pending, 0, matched);
                matched = 0;
            }
            super.close();
        }
    }
}
