package com.healthtrack.api.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;

/**
 * Événement d'activité ou de sécurité, chaîné par HMAC-SHA256 (voir AuditService).
 *
 * Ne contient JAMAIS de mot de passe, de jeton, de message ni de valeur médicale :
 * seulement des identifiants techniques, des compteurs et des empreintes.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "activity_log")
public class AuditEvent {

    @Id
    private String id;

    /** Position dans la chaîne (0 pour le premier événement). */
    private long seq;
    private Instant timestamp;

    private Category category;
    private Outcome outcome;

    /** Relie l'événement aux logs opérationnels de la même requête. */
    private String requestId;

    /** Identifiant utilisateur, "system-ai", ou "anonymous". */
    private String actorId;
    private String actorRole;

    /** Action lisible, ex. LOGIN, READ_RECORDS, AI_DECISION. */
    private String action;

    /** Patient dont les données sont concernées (null si aucun). */
    private String targetPatientId;

    private String method;
    private String path;
    private int status;
    private String ip;
    private long durationMs;

    @Builder.Default
    private Map<String, String> details = new TreeMap<>();

    private String previousHash;
    private String currentHash;

    public enum Category { ACTIVITY, SECURITY }

    public enum Outcome { SUCCESS, DENIED, FAILED, ERROR }
}
