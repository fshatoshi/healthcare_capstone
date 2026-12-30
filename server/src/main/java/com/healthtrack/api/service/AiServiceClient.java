package com.healthtrack.api.service;

import com.healthtrack.api.dto.CardioRiskRequest;
import com.healthtrack.api.audit.OperationalLog;
import com.healthtrack.api.audit.OperationalLogService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client HTTP vers le microservice IA (FastAPI). Appelle POST /analyze/predict
 * avec les mesures du patient et renvoie la prédiction de risque.
 */
@Service
@RequiredArgsConstructor
public class AiServiceClient {

    private static final Logger log = LoggerFactory.getLogger(AiServiceClient.class);
    public static final String FALLBACK_KEY = "_fallback";

    private final RestTemplate restTemplate = restTemplate();
    private final OperationalLogService operationalLog;

    @Value("${ai-service.url}")
    private String aiServiceUrl;

    @SuppressWarnings("unchecked")
    public Map<String, Object> predictCardioRisk(CardioRiskRequest r) {
        String url = aiServiceUrl + "/analyze/predict";

        Map<String, Object> body = new HashMap<>();
        body.put("age_years", r.getAgeYears());
        body.put("gender", r.getGender());
        body.put("height", r.getHeight());
        body.put("weight", r.getWeight());
        body.put("ap_hi", r.getApHi());
        body.put("ap_lo", r.getApLo());
        body.put("cholesterol", r.getCholesterol());
        body.put("gluc", r.getGluc());
        body.put("smoke", r.getSmoke());
        body.put("alco", r.getAlco());
        body.put("active", r.getActive());

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set("X-Request-ID", MDC.get("requestId"));
            Map<String, Object> prediction =
                    restTemplate.postForObject(url, new HttpEntity<>(body, headers), Map.class);
            if (prediction == null) {
                throw new IllegalStateException("réponse vide");
            }
            return prediction;
        } catch (Exception e) {
            // Repli si le service IA est indisponible : on ne bloque pas l'appli,
            // et on marque clairement le résultat comme dégradé.
            log.warn("AI service unavailable at {} : {}", url, e.getMessage());
            operationalLog.record(OperationalLog.Level.ERROR, "ai-service", "PREDICTION_FAILED",
                    e.getClass().getSimpleName(), null);
            Map<String, Object> fallback = new HashMap<>();
            fallback.put(FALLBACK_KEY, true);
            fallback.put("risk_level", "STABLE");
            fallback.put("probability", 0.0);
            fallback.put("model_name", "fallback");
            fallback.put("top_factors", List.of());
            fallback.put("disclaimer", "Service IA indisponible : analyse de repli.");
            return fallback;
        }
    }

    /** Sans délai maximal, un service IA bloqué bloquerait aussi le patient. */
    private static RestTemplate restTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3_000);
        factory.setReadTimeout(15_000);
        return new RestTemplate(factory);
    }
}
