package com.healthtrack.api.audit;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** Dernier maillon connu, signé : révèle la suppression des derniers événements. */
@Document(collection = "activity_log_head")
public record AuditHead(@Id String id, long seq, String hash, String signature) {
    static final String ID = "head";
}
