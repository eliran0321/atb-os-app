package il.co.all4fun.atb;

import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.security.keystore.StrongBoxUnavailableException;
import android.util.Base64;
import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.math.BigInteger;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;

/**
 * The sign-in key of this device. The private key is created inside the secure hardware of
 * the phone and never leaves it; it signs only after the phone has matched a face or a
 * fingerprint that is enrolled right now. The page asks for a signature over a login challenge
 * from the server, and the server checks it against the public key it stored when the user
 * turned this on. No password and no token are kept on the device.
 *
 * The plugin knows nothing about the login itself: it creates a key, hands out the public
 * half, and signs bytes. Everything else lives in the web app (device-key-here.ts), where it
 * can be tested and fixed without shipping a new build. The same plugin as in the iPhone app,
 * with the same answers.
 */
@CapacitorPlugin(name = "BiometricKey")
public class BiometricKeyPlugin extends Plugin {

    private static final String NAME = "il.co.all4fun.atb.sign-in-key";
    private static final String STORE = "AndroidKeyStore";
    /** Only what the phone itself counts as strong: a key that needs a match accepts nothing less. */
    private static final int MATCH = BiometricManager.Authenticators.BIOMETRIC_STRONG;

    private static KeyStore store() throws Exception {
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        return store;
    }

    /** The public half as the uncompressed point: 04, X, Y. */
    private static String publicKey(PublicKey key) {
        if (!(key instanceof ECPublicKey)) return null;
        byte[] point = new byte[65];
        point[0] = 4;
        coordinate(((ECPublicKey) key).getW().getAffineX(), point, 1);
        coordinate(((ECPublicKey) key).getW().getAffineY(), point, 33);
        return Base64.encodeToString(point, Base64.NO_WRAP);
    }

    /** A coordinate as exactly 32 bytes: the number comes with a sign byte, or shorter. */
    private static void coordinate(BigInteger number, byte[] into, int at) {
        byte[] bytes = number.toByteArray();
        int length = Math.min(32, bytes.length);
        System.arraycopy(bytes, bytes.length - length, into, at + 32 - length, length);
    }

    /**
     * The public half of the key the phone holds, if any. Finding it never asks for the face.
     * A key that died when the faces or fingers of the phone changed is removed: it is no
     * key, and the page must not offer it.
     */
    private static String stored() {
        try {
            KeyStore store = store();
            Certificate certificate = store.getCertificate(NAME);
            if (certificate == null) return null;
            try {
                Signature.getInstance("SHA256withECDSA").initSign((PrivateKey) store.getKey(NAME, null));
            } catch (KeyPermanentlyInvalidatedException dead) {
                store.deleteEntry(NAME);
                return null;
            }
            return publicKey(certificate.getPublicKey());
        } catch (Exception e) {
            return null;
        }
    }

    /** Whether the device can do this at all, and the key it already holds, if any. */
    @PluginMethod
    public void status(PluginCall call) {
        JSObject result = new JSObject();
        result.put("available", BiometricManager.from(getContext()).canAuthenticate(MATCH) == BiometricManager.BIOMETRIC_SUCCESS);
        String key = stored();
        if (key != null) result.put("publicKey", key);
        call.resolve(result);
    }

    /**
     * A new key replaces the previous one. It needs a match for every signature, and enrolling
     * another face or finger later makes it unusable: the user then turns sign-in on again.
     */
    @PluginMethod
    public void create(PluginCall call) {
        try {
            store().deleteEntry(NAME);
            PublicKey key;
            try {
                key = generate(true);
            } catch (Exception noStrongBox) {
                // A phone without the separate secure chip keeps the key in its secure
                // hardware all the same.
                if (!strongBoxMissing(noStrongBox)) throw noStrongBox;
                key = generate(false);
            }
            String point = publicKey(key);
            if (point == null) {
                call.reject("key generation", "FAILED");
                return;
            }
            call.resolve(new JSObject().put("publicKey", point));
        } catch (Exception e) {
            call.reject("key generation", "FAILED");
        }
    }

    private static boolean strongBoxMissing(Exception e) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false;
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof StrongBoxUnavailableException) return true;
        }
        return false;
    }

    private static PublicKey generate(boolean strongBox) throws Exception {
        KeyGenParameterSpec.Builder spec = new KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            spec.setIsStrongBoxBacked(strongBox);
        } else if (strongBox) {
            // Before Android 9 there is no such chip to ask for.
            return generate(false);
        }
        KeyPairGenerator generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, STORE);
        generator.initialize(spec.build());
        return generator.generateKeyPair().getPublic();
    }

    /**
     * Signs the given bytes (ECDSA over SHA-256, DER). This is where the phone asks for the
     * face or the finger: the signature is tied to that one match.
     */
    @PluginMethod
    public void sign(PluginCall call) {
        byte[] data;
        try {
            String text = call.getString("data");
            data = text == null ? null : Base64.decode(text, Base64.DEFAULT);
        } catch (IllegalArgumentException e) {
            data = null;
        }
        if (data == null) {
            call.reject("data", "FAILED");
            return;
        }
        Signature signature;
        try {
            PrivateKey key = (PrivateKey) store().getKey(NAME, null);
            if (key == null) {
                call.reject("no key", "NO_KEY");
                return;
            }
            signature = Signature.getInstance("SHA256withECDSA");
            signature.initSign(key);
        } catch (KeyPermanentlyInvalidatedException dead) {
            // The faces or fingers of the phone changed since the key was made.
            call.reject("no key", "NO_KEY");
            return;
        } catch (Exception e) {
            call.reject("not signed", "FAILED");
            return;
        }
        byte[] message = data;
        String reason = call.getString("reason", "");
        getActivity().runOnUiThread(() -> {
            try {
                BiometricPrompt prompt = new BiometricPrompt(
                    getActivity(),
                    ContextCompat.getMainExecutor(getContext()),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                            try {
                                BiometricPrompt.CryptoObject matched = result.getCryptoObject();
                                Signature signed = matched == null ? null : matched.getSignature();
                                if (signed == null) {
                                    call.reject("not signed", "FAILED");
                                    return;
                                }
                                signed.update(message);
                                call.resolve(new JSObject().put("signature", Base64.encodeToString(signed.sign(), Base64.NO_WRAP)));
                            } catch (Exception e) {
                                call.reject("not signed", "FAILED");
                            }
                        }

                        @Override
                        public void onAuthenticationError(int code, @NonNull CharSequence said) {
                            boolean canceled =
                                code == BiometricPrompt.ERROR_USER_CANCELED ||
                                code == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                                code == BiometricPrompt.ERROR_CANCELED;
                            call.reject("not signed " + code, canceled ? "CANCELED" : "FAILED");
                        }
                    }
                );
                prompt.authenticate(
                    new BiometricPrompt.PromptInfo.Builder()
                        .setTitle(reason.isEmpty() ? getContext().getString(R.string.sign_in_prompt_title) : reason)
                        .setNegativeButtonText(getContext().getString(R.string.sign_in_prompt_cancel))
                        .setAllowedAuthenticators(MATCH)
                        .setConfirmationRequired(false)
                        .build(),
                    new BiometricPrompt.CryptoObject(signature)
                );
            } catch (RuntimeException e) {
                call.reject("not signed", "FAILED");
            }
        });
    }

    @PluginMethod
    public void remove(PluginCall call) {
        try {
            store().deleteEntry(NAME);
        } catch (Exception e) {
            // No key to remove is the same as a removed key.
        }
        call.resolve();
    }
}
