package com.healthtrack.api.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * Empreintes HMAC-SHA256 du journal.
 *
 * Pourquoi HMAC et pas un simple SHA-256 :
 *  - chaîne : sans la clé, quelqu'un qui n'a accès qu'à MongoDB ne peut pas
 *    recalculer une chaîne valide après l'avoir modifiée ;
 *  - données d'entrée de l'IA : 11 petites valeurs se devinent par force brute
 *    à partir d'un SHA-256 nu, pas à partir d'un HMAC.
 */
@Component
public class AuditCrypto {

    private static final Logger log = LoggerFactory.getLogger(AuditCrypto.class);

    private final SecretKeySpec key;

    public AuditCrypto(@Value("${audit.hmac-secret:}") String auditSecret,
                       @Value("${jwt.secret}") String jwtSecret) {
        if (auditSecret == null || auditSecret.isBlank()) {
            // Clé dérivée (séparation de domaine) : jamais la clé JWT elle-même.
            log.warn("AUDIT_HMAC_SECRET non défini : clé d'audit dérivée de JWT_SECRET");
            SecretKeySpec base = new SecretKeySpec(jwtSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            this.key = new SecretKeySpec(mac(base, "cardioguard-audit-v1"), "HmacSHA256");
        } else {
            this.key = new SecretKeySpec(auditSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        }
    }

    /**
     * Empreinte d'une suite de champs. Chaque champ est préfixé par sa longueur :
     * ("ab","c") et ("a","bc") donnent donc des empreintes différentes.
     */
    public String fingerprint(Object... fields) {
        StringBuilder sb = new StringBuilder();
        for (Object f : fields) {
            if (f == null) {
                sb.append("-;");
            } else {
                String s = String.valueOf(f);
                sb.append(s.length()).append(':').append(s).append(';');
            }
        }
        return HexFormat.of().formatHex(mac(key, sb.toString()));
    }

    private static byte[] mac(SecretKeySpec k, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(k);
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("HmacSHA256 indisponible", e);
        }
    }
}
