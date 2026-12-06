package by.bsuir.kinopotok.runtime;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

final class InternalSigner {
    private final byte[] secret;

    InternalSigner(String secret) {
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("KINOPOTOK_INTERNAL_SECRET должен содержать не менее 32 символов");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    String sign(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("Не удалось подписать внутренний запрос", exception);
        }
    }

    boolean verify(String value, String signature) {
        if (signature == null) return false;
        return MessageDigest.isEqual(sign(value).getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8));
    }
}
