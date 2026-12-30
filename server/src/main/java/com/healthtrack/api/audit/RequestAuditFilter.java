package com.healthtrack.api.audit;

import com.healthtrack.api.security.ClientIpResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Journalise automatiquement chaque requête de l'API, y compris celles refusées
 * avant d'atteindre un contrôleur (401, 403, 429) : ce filtre est placé devant
 * toute la chaîne de sécurité. Un nouvel endpoint est donc couvert sans code.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RequiredArgsConstructor
public class RequestAuditFilter extends OncePerRequestFilter {

    /** Noms lisibles. Un endpoint absent est quand même journalisé ("GET /chemin"). */
    private static final Map<String, String> ACTIONS = Map.ofEntries(
            Map.entry("POST /api/v1/auth/login", "LOGIN"),
            Map.entry("POST /api/v1/auth/register", "REGISTER"),
            Map.entry("GET /api/v1/patient/records", "READ_OWN_RECORDS"),
            Map.entry("GET /api/v1/records", "READ_OWN_RECORDS"),
            Map.entry("GET /api/v1/records/type/{type}", "READ_OWN_RECORDS"),
            Map.entry("POST /api/v1/patient/records", "ADD_RECORD"),
            Map.entry("POST /api/v1/records", "ADD_RECORD"),
            Map.entry("GET /api/v1/patient/doctor", "READ_OWN_DOCTOR"),
            Map.entry("GET /api/v1/patient/access-log", "READ_ACCESS_LOG"),
            Map.entry("GET /api/v1/patient/access-log/verify", "VERIFY_ACCESS_LOG"),
            Map.entry("POST /api/v1/patient/ai/cardio-risk", "REQUEST_AI_ANALYSIS"),
            Map.entry("GET /api/v1/patient/ai/history", "READ_AI_HISTORY"),
            Map.entry("POST /api/v1/documents/upload", "UPLOAD_DOCUMENT"),
            Map.entry("GET /api/v1/documents", "READ_OWN_DOCUMENTS"),
            Map.entry("POST /api/v1/ehr/import", "IMPORT_EHR"),
            Map.entry("GET /api/v1/ehr/import/{importId}/result", "READ_EHR_RESULT"),
            Map.entry("POST /api/v1/ehr/import/{importId}/confirm", "CONFIRM_EHR"),
            Map.entry("GET /api/v1/chat/patient/messages", "READ_MESSAGES"),
            Map.entry("POST /api/v1/chat/patient/messages/text", "SEND_MESSAGE"),
            Map.entry("POST /api/v1/chat/patient/messages/audio", "SEND_VOICE_MESSAGE"),
            Map.entry("GET /api/v1/chat/doctor/{patientId}/messages", "READ_MESSAGES"),
            Map.entry("POST /api/v1/chat/doctor/{patientId}/messages/text", "SEND_MESSAGE"),
            Map.entry("POST /api/v1/chat/doctor/{patientId}/messages/audio", "SEND_VOICE_MESSAGE"),
            Map.entry("GET /api/v1/doctor/patients", "LIST_PATIENTS"),
            Map.entry("POST /api/v1/doctor/patient/{id}/assign", "ASSIGN_DOCTOR"),
            Map.entry("GET /api/v1/doctor/patient/{id}/records", "READ_RECORDS"),
            Map.entry("GET /api/v1/admin/security/anomalies", "READ_ANOMALIES"),
            Map.entry("GET /api/v1/admin/audit/events", "READ_AUDIT_LOG"),
            Map.entry("GET /api/v1/admin/audit/operational", "READ_OPERATIONAL_LOG"),
            Map.entry("GET /api/v1/admin/audit/summary", "READ_AUDIT_SUMMARY"),
            Map.entry("GET /api/v1/admin/audit/verify", "VERIFY_AUDIT_LOG"),
            Map.entry("GET /api/v1/admin/audit/ai/{analysisId}/verify", "VERIFY_AI_DECISION"));

    /** Au-delà, les requêtes anonymes d'une même IP ne gonflent plus le journal. */
    private static final int ANONYMOUS_PER_MINUTE = 30;
    private static final int MAX_TRACKED_IPS = 10_000;

    private final AuditService auditService;
    private final OperationalLogService operationalLog;
    private final ClientIpResolver ipResolver;

    @Value("${audit.slow-request-ms:2000}")
    private long slowRequestMs;

    private final Map<String, long[]> anonymousWindows = new ConcurrentHashMap<>();

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return !uri.startsWith("/api/") || "OPTIONS".equals(request.getMethod())
                || uri.equals("/api/v1/auth/ping") || uri.startsWith("/api/v1/test/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // Toujours généré ici : un identifiant fourni par le client serait falsifiable.
        String requestId = UUID.randomUUID().toString();
        MDC.put("requestId", requestId);
        response.setHeader("X-Request-ID", requestId);
        long start = System.nanoTime();
        boolean crashed = true;
        try {
            chain.doFilter(request, response);
            crashed = false;
        } finally {
            try {
                journal(request, crashed ? 500 : response.getStatus(), requestId,
                        (System.nanoTime() - start) / 1_000_000);
            } finally {
                MDC.remove("requestId");
            }
        }
    }

    private void journal(HttpServletRequest request, int status, String requestId, long durationMs) {
        String pattern = (String) request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String route = request.getMethod() + " " + (pattern != null ? pattern : clean(request.getRequestURI()));
        String action = status == 429 ? "RATE_LIMITED" : ACTIONS.getOrDefault(route, route);
        String ip = ipResolver.resolve(request);
        Map<String, String> details = AuditContext.details(request);
        String exception = details.remove("exception");

        if (status >= 500) {
            operationalLog.record(OperationalLog.Level.ERROR, "backend", "HTTP_" + status,
                    route + (exception == null ? "" : " " + exception), durationMs);
        } else if (durationMs >= slowRequestMs) {
            operationalLog.record(OperationalLog.Level.WARN, "backend", "SLOW_REQUEST", route, durationMs);
        }

        String actorId = AuditContext.actorId(request);
        if (actorId == null) {
            int n = countAnonymous(ip);
            if (n > ANONYMOUS_PER_MINUTE + 1) {
                return;
            }
            if (n == ANONYMOUS_PER_MINUTE + 1) {
                action = "ANONYMOUS_FLOOD";
            }
        }

        boolean denied = status == 401 || status == 403 || status == 429;
        boolean security = denied || route.contains(" /api/v1/auth/") || route.contains(" /api/v1/admin/");
        auditService.record(AuditEvent.builder()
                .category(security ? AuditEvent.Category.SECURITY : AuditEvent.Category.ACTIVITY)
                .outcome(denied ? AuditEvent.Outcome.DENIED
                        : status >= 500 ? AuditEvent.Outcome.ERROR
                        : status >= 400 ? AuditEvent.Outcome.FAILED : AuditEvent.Outcome.SUCCESS)
                .requestId(requestId)
                .actorId(actorId == null ? "anonymous" : actorId)
                .actorRole(actorId == null ? "ANONYMOUS" : AuditContext.actorRole(request))
                .action(action)
                .targetPatientId(targetPatient(request))
                .method(request.getMethod())
                .path(clean(request.getRequestURI()))
                .status(status)
                .ip(ip)
                .durationMs(durationMs)
                .details(details)
                .build());
    }

    private String targetPatient(HttpServletRequest request) {
        if ("PATIENT".equals(AuditContext.actorRole(request))) {
            return AuditContext.actorId(request);
        }
        if (request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> vars
                && request.getRequestURI().matches("/api/v1/(doctor/patient|chat/doctor)/.*")) {
            Object id = vars.containsKey("patientId") ? vars.get("patientId") : vars.get("id");
            return id == null ? null : clean(id.toString());
        }
        return null;
    }

    private int countAnonymous(String ip) {
        long minute = System.currentTimeMillis() / 60_000;
        if (anonymousWindows.size() > MAX_TRACKED_IPS) {
            anonymousWindows.clear();
        }
        return (int) anonymousWindows.compute(ip, (k, w) ->
                w == null || w[0] != minute ? new long[]{minute, 1} : new long[]{minute, w[1] + 1})[1];
    }

    /** Le chemin vient du client : longueur bornée, pas de caractère de contrôle. */
    private static String clean(String s) {
        String c = s.replaceAll("[^\\x21-\\x7E]", "?");
        return c.length() > 200 ? c.substring(0, 200) : c;
    }
}
