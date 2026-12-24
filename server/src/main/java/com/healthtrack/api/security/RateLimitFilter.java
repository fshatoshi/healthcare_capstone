package com.healthtrack.api.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Limitation de debit (rate limiting) par IP sur les endpoints sensibles.
 *
 * Fenetre fixe, en memoire, explicable : pour chaque couple (IP + groupe) on compte
 * les requetes de la fenetre courante ; au-dela de la capacite, on renvoie 429.
 * Deux groupes : "auth" (anti brute-force sur le login) et "ai" (anti-abus du modele).
 *
 * Limites assumees : compteur en memoire d'une seule instance (un deploiement
 * multi-instances demanderait un store partage type Redis) ; fenetre fixe (une
 * rafale a cheval sur deux fenetres passe). Suffisant pour le perimetre du projet.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);
    private final ObjectMapper mapper = new ObjectMapper();

    @Value("${ratelimit.auth.capacity:10}")
    private int authCapacity;
    @Value("${ratelimit.auth.window-seconds:60}")
    private int authWindow;
    @Value("${ratelimit.ai.capacity:20}")
    private int aiCapacity;
    @Value("${ratelimit.ai.window-seconds:60}")
    private int aiWindow;

    private final ConcurrentHashMap<String, Window> counters = new ConcurrentHashMap<>();

    private record Group(String name, int capacity, int windowSeconds) {}

    /** Fenetre de comptage pour une cle (IP + groupe). */
    private static final class Window {
        volatile long windowStartMs;
        final AtomicInteger count = new AtomicInteger(0);
        Window(long now) { this.windowStartMs = now; }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Group group = groupFor(request.getRequestURI());
        if (group == null) {
            chain.doFilter(request, response);
            return;
        }
        String key = group.name() + "|" + clientIp(request);
        if (!allow(key, group)) {
            reject(response, group);
            return;
        }
        chain.doFilter(request, response);
    }

    /** Associe l'URI a un groupe de limitation, ou null si non concerne. */
    private Group groupFor(String uri) {
        if (uri.startsWith("/api/v1/auth/")) return new Group("auth", authCapacity, authWindow);
        if (uri.startsWith("/api/v1/patient/ai/")) return new Group("ai", aiCapacity, aiWindow);
        return null;
    }

    /** Incremente le compteur de la fenetre courante et dit si la requete est autorisee. */
    private boolean allow(String key, Group group) {
        long now = System.currentTimeMillis();
        long windowMs = group.windowSeconds() * 1000L;
        Window w = counters.compute(key, (k, cur) -> {
            if (cur == null || now - cur.windowStartMs >= windowMs) {
                return new Window(now); // nouvelle fenetre
            }
            return cur;
        });
        return w.count.incrementAndGet() <= group.capacity();
    }

    private void reject(HttpServletResponse response, Group group) throws IOException {
        log.warn("Rate limit depasse (groupe {})", group.name());
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader("Retry-After", String.valueOf(group.windowSeconds()));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(response.getWriter(), Map.of(
                "status", "error",
                "message", "Trop de requetes. Reessayez dans un instant."));
    }

    /** IP client : X-Forwarded-For en priorite (derriere un reverse proxy), sinon l'adresse distante. */
    private String clientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
