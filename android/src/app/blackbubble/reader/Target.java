package app.blackbubble.reader;

import android.content.Context;
import android.content.pm.PackageManager;

final class Target {
    static final String APP = "com.openai.chatgpt";
    // Public certificate fingerprint from the publisher's Android App Links declaration.
    private static final String CERT = "b24f4bfbb3cf293f938703b9d87027c1102cc36dc4fa206910e08927db40473c";
    static boolean installed(Context context) {
        byte[] digest = new byte[32];
        for (int i = 0; i < digest.length; i++) {
            digest[i] = (byte) Integer.parseInt(CERT.substring(i * 2, i * 2 + 2), 16);
        }
        return context.getPackageManager().hasSigningCertificate(APP, digest, PackageManager.CERT_INPUT_SHA256);
    }
}
