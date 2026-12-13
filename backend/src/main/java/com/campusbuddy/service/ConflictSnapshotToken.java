package com.campusbuddy.service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class ConflictSnapshotToken {
    private final byte[] key = new byte[32];

    ConflictSnapshotToken() {
        new SecureRandom().nextBytes(key);
    }

    String sign(List<Map<String, Object>> snapshot) {
        try {
            var bytes = new ByteArrayOutputStream();
            try (var output = new DataOutputStream(bytes)) {
                output.writeInt(snapshot.size());
                for (var row : snapshot) {
                    output.writeInt(row.size());
                    for (var entry : new TreeMap<>(row).entrySet()) {
                        writeValue(output, entry.getKey());
                        writeValue(output, entry.getValue());
                    }
                }
            }
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(bytes.toByteArray()));
        } catch (IOException | GeneralSecurityException failure) {
            throw new IllegalStateException("无法生成冲突确认令牌", failure);
        }
    }

    boolean matches(String current, String supplied) {
        if (supplied == null || supplied.length() != current.length()) return false;
        return MessageDigest.isEqual(current.getBytes(StandardCharsets.US_ASCII),
                supplied.getBytes(StandardCharsets.US_ASCII));
    }

    private static void writeValue(DataOutputStream output, Object value) throws IOException {
        if (value == null) {
            output.writeInt(-1);
            return;
        }
        String normalized = value instanceof Timestamp timestamp
                ? timestamp.toLocalDateTime().toString() : value.toString();
        byte[] encoded = normalized.getBytes(StandardCharsets.UTF_8);
        output.writeInt(encoded.length);
        output.write(encoded);
    }
}
