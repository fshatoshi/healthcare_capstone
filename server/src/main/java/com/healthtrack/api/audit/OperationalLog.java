package com.healthtrack.api.audit;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** Log technique : non chaîné, effacé automatiquement après la durée de rétention. */
@Document(collection = "operational_log")
public record OperationalLog(@Id String id, Instant timestamp, Level level, String component,
                             String event, String requestId, String detail, Long durationMs) {
    public enum Level { INFO, WARN, ERROR }
}
