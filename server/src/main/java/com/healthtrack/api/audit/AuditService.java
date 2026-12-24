package com.healthtrack.api.audit;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Journal d'activité et de sécurité : ajout seul, chaîné par HMAC-SHA256.
 *
 * Limites assumées :
 *  - une seule instance du backend (l'ajout est synchronisé en mémoire) ;
 *  - quelqu'un qui possède la clé ET la base peut tout recalculer ;
 *  - effacer la fin du journal ET sa tête signée pendant que le backend est arrêté
 *    n'est pas détectable ici.
 * Parade aux deux : recopier régulièrement headHash (renvoyé par verify) hors du serveur.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    static final String GENESIS = "GENESIS";
    private static final int MAX_REPORTED = 50;

    private final MongoTemplate mongo;
    private final AuditCrypto crypto;

    /** Copie en mémoire : hors de portée de quelqu'un qui n'a accès qu'à MongoDB. */
    private volatile AuditHead memoryHead;

    /**
     * Ajoute un événement. Une panne du journal ne doit pas empêcher un soin :
     * l'erreur est tracée dans la console, la requête de l'utilisateur continue.
     */
    public void record(AuditEvent event) {
        try {
            append(event);
        } catch (RuntimeException e) {
            log.error("Événement d'audit NON enregistré : action={} requestId={}",
                    event.getAction(), event.getRequestId(), e);
        }
    }

    private synchronized void append(AuditEvent event) {
        AuditEvent last = mongo.findOne(
                new Query().with(Sort.by(Sort.Direction.DESC, "seq")).limit(1), AuditEvent.class);
        // On s'accroche au maillon le plus avancé CONNU, pas au dernier présent : si des
        // événements ont été effacés, le trou reste visible au lieu d'être recollé.
        AuditHead head = newestHead();
        boolean headAhead = head != null && (last == null || head.seq() > last.getSeq());
        event.setSeq(headAhead ? head.seq() + 1 : last == null ? 0 : last.getSeq() + 1);
        event.setPreviousHash(headAhead ? head.hash() : last == null ? GENESIS : last.getCurrentHash());
        // MongoDB ne garde que les millisecondes : on hache la même précision.
        event.setTimestamp(Instant.now().truncatedTo(ChronoUnit.MILLIS));
        event.setCurrentHash(hash(event));
        mongo.insert(event);
        memoryHead = new AuditHead(AuditHead.ID, event.getSeq(), event.getCurrentHash(),
                sign(event.getSeq(), event.getCurrentHash()));
        mongo.save(memoryHead);
    }

    /** Tête la plus avancée entre la base (si sa signature est bonne) et la mémoire. */
    private AuditHead newestHead() {
        AuditHead memory = memoryHead;
        AuditHead stored = mongo.findById(AuditHead.ID, AuditHead.class);
        if (stored == null || !sign(stored.seq(), stored.hash()).equals(stored.signature())) {
            return memory;
        }
        return memory == null || stored.seq() > memory.seq() ? stored : memory;
    }

    /** Relit toute la chaîne : modification, suppression, insertion ou troncature. */
    public Verification verify() {
        // La tête est lue en premier : un ajout simultané ne crée pas de fausse alerte.
        AuditHead head = newestHead();
        List<Long> broken = new ArrayList<>();
        long total = 0;
        long expectedSeq = 0;
        String expectedPrevious = GENESIS;
        String hashAtHead = null;

        try (Stream<AuditEvent> events = mongo.stream(
                new Query().with(Sort.by(Sort.Direction.ASC, "seq")), AuditEvent.class)) {
            for (AuditEvent e : (Iterable<AuditEvent>) events::iterator) {
                boolean ok = e.getSeq() == expectedSeq
                        && expectedPrevious.equals(e.getPreviousHash())
                        && hash(e).equals(e.getCurrentHash());
                if (!ok && broken.size() < MAX_REPORTED) {
                    broken.add(e.getSeq());
                }
                if (head != null && e.getSeq() == head.seq()) {
                    hashAtHead = e.getCurrentHash();
                }
                expectedPrevious = e.getCurrentHash() == null ? "" : e.getCurrentHash();
                expectedSeq = e.getSeq() + 1;
                total++;
            }
        }

        boolean headOk = head == null ? total == 0 : head.hash().equals(hashAtHead);
        return new Verification(broken.isEmpty() && headOk, total, broken, !headOk,
                total == 0 ? null : expectedPrevious);
    }

    /** Vrai si l'événement, pris seul, n'a pas été modifié. */
    public boolean isIntact(AuditEvent e) {
        return hash(e).equals(e.getCurrentHash());
    }

    private String sign(long seq, String hash) {
        return crypto.fingerprint("head", seq, hash);
    }

    private String hash(AuditEvent e) {
        List<Object> f = new ArrayList<>(List.of(e.getSeq(), e.getTimestamp().toEpochMilli()));
        for (Object o : new Object[]{e.getCategory(), e.getOutcome(), e.getRequestId(), e.getActorId(),
                e.getActorRole(), e.getAction(), e.getTargetPatientId(), e.getMethod(), e.getPath(),
                e.getStatus(), e.getIp(), e.getDurationMs(), e.getPreviousHash()}) {
            f.add(o);
        }
        Map<String, String> details = e.getDetails() == null ? Map.of() : new TreeMap<>(e.getDetails());
        details.forEach((k, v) -> {
            f.add(k);
            f.add(v);
        });
        return crypto.fingerprint(f.toArray());
    }

    /**
     * @param truncated les derniers événements ont disparu (ou la tête a été altérée)
     * @param headHash  empreinte du dernier événement, à recopier hors du serveur
     */
    public record Verification(boolean valid, long totalEntries, List<Long> brokenAtSeq,
                               boolean truncated, String headHash) {}
}
