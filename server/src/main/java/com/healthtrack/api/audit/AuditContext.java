package com.healthtrack.api.audit;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.Map;
import java.util.TreeMap;

/**
 * Informations que le code métier ajoute à l'événement de la requête en cours
 * (acteur, détails). RequestAuditFilter les lit à la fin de la requête.
 */
public final class AuditContext {

    private static final String ACTOR_ID = "audit.actorId";
    private static final String ACTOR_ROLE = "audit.actorRole";
    private static final String DETAILS = "audit.details";

    private AuditContext() {}

    public static void actor(HttpServletRequest request, String id, String role) {
        request.setAttribute(ACTOR_ID, id);
        request.setAttribute(ACTOR_ROLE, role);
    }

    public static void actor(String id, String role) {
        RequestAttributes a = RequestContextHolder.getRequestAttributes();
        if (a != null) {
            a.setAttribute(ACTOR_ID, id, RequestAttributes.SCOPE_REQUEST);
            a.setAttribute(ACTOR_ROLE, role, RequestAttributes.SCOPE_REQUEST);
        }
    }

    /** Ajoute un détail NON sensible (jamais de contenu ni de valeur médicale). */
    public static void detail(String key, String value) {
        RequestAttributes a = RequestContextHolder.getRequestAttributes();
        if (a != null) {
            Map<String, String> details = cast(a.getAttribute(DETAILS, RequestAttributes.SCOPE_REQUEST));
            details.put(key, value);
            a.setAttribute(DETAILS, details, RequestAttributes.SCOPE_REQUEST);
        }
    }

    public static void detail(HttpServletRequest request, String key, String value) {
        Map<String, String> details = cast(request.getAttribute(DETAILS));
        details.put(key, value);
        request.setAttribute(DETAILS, details);
    }

    static String actorId(HttpServletRequest r) { return (String) r.getAttribute(ACTOR_ID); }

    static String actorRole(HttpServletRequest r) { return (String) r.getAttribute(ACTOR_ROLE); }

    static Map<String, String> details(HttpServletRequest r) { return cast(r.getAttribute(DETAILS)); }

    @SuppressWarnings("unchecked")
    private static Map<String, String> cast(Object o) {
        return o == null ? new TreeMap<>() : (Map<String, String>) o;
    }
}
