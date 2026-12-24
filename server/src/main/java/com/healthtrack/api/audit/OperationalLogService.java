package com.healthtrack.api.audit;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/** Santé technique du système : erreurs, lenteurs, disponibilité du service IA. */
@Service
@RequiredArgsConstructor
public class OperationalLogService {

    private static final Logger log = LoggerFactory.getLogger(OperationalLogService.class);

    private final MongoTemplate mongo;

    @Value("${audit.operational-retention-days:30}")
    private int retentionDays;

    @Value("${ai-service.url}")
    private String aiServiceUrl;

    private volatile Boolean aiUp;

    public void record(OperationalLog.Level level, String component, String event, String detail, Long durationMs) {
        try {
            mongo.insert(new OperationalLog(null, Instant.now(), level, component, event,
                    MDC.get("requestId"), detail, durationMs));
        } catch (RuntimeException e) {
            log.error("Log opérationnel non enregistré : {} {}", component, event, e);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        try {
            mongo.indexOps(AuditEvent.class).ensureIndex(new Index()
                    .on("seq", Sort.Direction.ASC).unique());
            mongo.indexOps(AuditEvent.class).ensureIndex(new Index()
                    .on("timestamp", Sort.Direction.ASC));
            mongo.indexOps(OperationalLog.class).ensureIndex(new Index()
                    .on("timestamp", Sort.Direction.ASC).expire(Duration.ofDays(retentionDays)));
        } catch (RuntimeException e) {
            log.error("Index du journal non créés : la purge automatique peut être inactive", e);
        }
        record(OperationalLog.Level.INFO, "backend", "STARTED", null, null);
    }

    /** N'écrit que les changements d'état, pas chaque contrôle. */
    @Scheduled(initialDelay = 15_000, fixedDelay = 60_000)
    public void watchAiService() {
        boolean up;
        try {
            SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
            f.setConnectTimeout(3_000);
            f.setReadTimeout(3_000);
            Map<?, ?> body = new RestTemplate(f).getForObject(aiServiceUrl + "/health", Map.class);
            up = body != null && Boolean.TRUE.equals(body.get("model_loaded"));
        } catch (RuntimeException e) {
            up = false;
        }
        if (aiUp == null || aiUp != up) {
            aiUp = up;
            record(up ? OperationalLog.Level.INFO : OperationalLog.Level.ERROR,
                    "ai-service", up ? "AI_AVAILABLE" : "AI_UNAVAILABLE", null, null);
        }
    }
}
