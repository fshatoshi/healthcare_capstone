package com.healthtrack.api.audit;

import com.healthtrack.api.dto.CardioRiskRequest;
import com.healthtrack.api.entity.AIAnalysis;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.TreeMap;

/**
 * Traite l'IA comme un acteur du système : chaque décision est rattachée au modèle
 * exact qui l'a produite (empreinte du fichier) et à ses seuils.
 *
 * Le risque et la probabilité ne sont PAS écrits dans le journal (donnée médicale).
 * On y met leur empreinte : elle permet de prouver plus tard que l'analyse stockée
 * n'a pas été modifiée, sans rien révéler.
 */
@Component
@RequiredArgsConstructor
public class AiDecisionAuditor {

    public static final String ACTOR = "system-ai";
    public static final String DECISION = "AI_DECISION";
    public static final String FALLBACK = "AI_FALLBACK";

    private final AuditService auditService;
    private final AuditCrypto crypto;
    private final MongoTemplate mongo;

    public void record(AIAnalysis analysis, String patientId, Map<String, Object> prediction,
                       boolean fallback, long durationMs) {
        Map<String, String> details = new TreeMap<>();
        details.put("analysisId", analysis.getId());
        details.put("model", String.valueOf(prediction.getOrDefault("model_name", "unknown")));
        details.put("modelSha256", String.valueOf(prediction.getOrDefault("model_sha256", "unknown")));
        if (prediction.get("thresholds") instanceof Map<?, ?> t) {
            details.put("thresholds", "amber=" + t.get("amber") + " red=" + t.get("red"));
        }
        details.put("decisionFingerprint", fingerprint(analysis, patientId));

        auditService.record(AuditEvent.builder()
                .category(AuditEvent.Category.ACTIVITY)
                .outcome(fallback ? AuditEvent.Outcome.ERROR : AuditEvent.Outcome.SUCCESS)
                .requestId(MDC.get("requestId"))
                .actorId(ACTOR)
                .actorRole("SYSTEM")
                .action(fallback ? FALLBACK : DECISION)
                .targetPatientId(patientId)
                .durationMs(durationMs)
                .details(details)
                .build());
    }

    public DecisionCheck verify(String analysisId) {
        AuditEvent event = mongo.findOne(Query.query(Criteria.where("actorId").is(ACTOR)
                .and("details.analysisId").is(analysisId)), AuditEvent.class);
        if (event == null) {
            return new DecisionCheck(false, false, null, null);
        }
        AIAnalysis analysis = mongo.findById(analysisId, AIAnalysis.class);
        boolean intact = analysis != null && auditService.isIntact(event)
                && fingerprint(analysis, event.getTargetPatientId())
                        .equals(event.getDetails().get("decisionFingerprint"));
        return new DecisionCheck(true, intact, event.getDetails().get("model"),
                event.getDetails().get("modelSha256"));
    }

    private String fingerprint(AIAnalysis a, String patientId) {
        CardioRiskRequest i = a.getInput();
        return crypto.fingerprint("ai-decision", a.getId(), patientId, a.getRiskLevel(), a.getConfidence(),
                a.getSummary(), a.getRecommendations(),
                i.getAgeYears(), i.getGender(), i.getHeight(), i.getWeight(), i.getApHi(), i.getApLo(),
                i.getCholesterol(), i.getGluc(), i.getSmoke(), i.getAlco(), i.getActive());
    }

    /** @param recorded la décision figure au journal ; intact : elle n'a pas été modifiée depuis */
    public record DecisionCheck(boolean recorded, boolean intact, String model, String modelSha256) {}
}
