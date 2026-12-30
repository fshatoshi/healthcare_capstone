package com.healthtrack.api.controller;

import com.healthtrack.api.audit.AiDecisionAuditor;
import com.healthtrack.api.audit.AuditEvent;
import com.healthtrack.api.audit.AuditService;
import com.healthtrack.api.audit.OperationalLog;
import com.healthtrack.api.entity.User;
import com.healthtrack.api.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/** Consultation du journal global, réservée à l'ADMIN (et elle-même journalisée). */
@RestController
@RequestMapping("/api/v1/admin/audit")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminAuditController {

    private static final int MAX_PAGE_SIZE = 100;

    private final MongoTemplate mongo;
    private final AuditService auditService;
    private final AiDecisionAuditor aiDecisionAuditor;
    private final UserRepository userRepository;

    /** Les noms sont résolus à la lecture : le journal ne stocke que des identifiants. */
    @GetMapping("/events")
    public EventPage events(@RequestParam(required = false) AuditEvent.Category category,
                            @RequestParam(required = false) AuditEvent.Outcome outcome,
                            @RequestParam(required = false) String actorRole,
                            @RequestParam(required = false) String actorId,
                            @RequestParam(required = false) String action,
                            @RequestParam(required = false) String requestId,
                            @RequestParam(defaultValue = "0") int page,
                            @RequestParam(defaultValue = "50") int size) {
        Query query = new Query();
        filter(query, "category", category);
        filter(query, "outcome", outcome);
        filter(query, "actorRole", actorRole);
        filter(query, "actorId", actorId);
        filter(query, "action", action);
        filter(query, "requestId", requestId);
        long total = mongo.count(query, AuditEvent.class);
        List<AuditEvent> events = mongo.find(query.with(page(page, size, "seq")), AuditEvent.class);

        Set<String> ids = events.stream().map(AuditEvent::getActorId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, String> names = new HashMap<>();
        for (User u : userRepository.findAllById(ids)) {
            names.put(u.getId(), u.getFirstName() + " " + u.getLastName());
        }
        return new EventPage(events, names, total);
    }

    @GetMapping("/operational")
    public List<OperationalLog> operational(@RequestParam(required = false) OperationalLog.Level level,
                                            @RequestParam(required = false) String requestId,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "50") int size) {
        Query query = new Query();
        filter(query, "level", level);
        filter(query, "requestId", requestId);
        return mongo.find(query.with(page(page, size, "timestamp")), OperationalLog.class);
    }

    /** Compteurs des dernières 24 heures. */
    @GetMapping("/summary")
    public Map<String, Long> summary() {
        Map<String, Long> out = new LinkedHashMap<>();
        out.put("events", count(new Criteria[0]));
        out.put("loginFailures", count(Criteria.where("action").is("LOGIN"),
                Criteria.where("outcome").is(AuditEvent.Outcome.DENIED)));
        out.put("denied", count(Criteria.where("outcome").is(AuditEvent.Outcome.DENIED)));
        out.put("aiDecisions", count(Criteria.where("action").is(AiDecisionAuditor.DECISION)));
        out.put("aiFallbacks", count(Criteria.where("action").is(AiDecisionAuditor.FALLBACK)));
        out.put("operationalErrors", mongo.count(Query.query(Criteria.where("timestamp").gte(since())
                .and("level").is(OperationalLog.Level.ERROR)), OperationalLog.class));
        return out;
    }

    @GetMapping("/verify")
    public AuditService.Verification verify() {
        return auditService.verify();
    }

    /** L'analyse stockée est-elle bien celle que l'IA a produite ? */
    @GetMapping("/ai/{analysisId}/verify")
    public AiDecisionAuditor.DecisionCheck verifyAiDecision(@PathVariable String analysisId) {
        return aiDecisionAuditor.verify(analysisId);
    }

    private long count(Criteria... criteria) {
        Query q = Query.query(Criteria.where("timestamp").gte(since()));
        for (Criteria c : criteria) {
            q.addCriteria(c);
        }
        return mongo.count(q, AuditEvent.class);
    }

    private static Instant since() {
        return Instant.now().minus(Duration.ofHours(24));
    }

    private static PageRequest page(int page, int size, String sort) {
        return PageRequest.of(Math.max(0, page), Math.min(MAX_PAGE_SIZE, Math.max(1, size)),
                Sort.by(Sort.Direction.DESC, sort));
    }

    private static void filter(Query query, String field, Object value) {
        if (value != null) {
            query.addCriteria(Criteria.where(field).is(value));
        }
    }

    public record EventPage(List<AuditEvent> events, Map<String, String> actorNames, long total) {}
}
