package it.rokidyoutube.compat;

import java.io.UnsupportedEncodingException;
import java.math.BigInteger;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.Charset;

/**
 * Java methods that the libraries (NewPipeExtractor, Rhino) use but that Android only has in
 * newer versions. The glasses run Android 12 (API 32).
 *
 * They are not called by hand: at build time app/build.gradle.kts ("AndroidCompat") rewrites
 * the original calls inside the libraries so that they point here.
 */
public final class Compat {
    private Compat() {}

    /** URLDecoder.decode(String, Charset): on Android from API 33. */
    public static String urlDecode(String s, Charset charset) {
        try {
            return URLDecoder.decode(s, charset.name());
        } catch (UnsupportedEncodingException e) {
            throw new IllegalArgumentException(e);
        }
    }

    /** URLEncoder.encode(String, Charset): on Android from API 33. */
    public static String urlEncode(String s, Charset charset) {
        try {
            return URLEncoder.encode(s, charset.name());
        } catch (UnsupportedEncodingException e) {
            throw new IllegalArgumentException(e);
        }
    }

    /** BigInteger.intValueExact(): on Android from API 31; here to be safe. */
    public static int intValueExact(BigInteger b) {
        if (b.bitLength() <= 31) return b.intValue();
        throw new ArithmeticException("BigInteger out of int range");
    }
}
