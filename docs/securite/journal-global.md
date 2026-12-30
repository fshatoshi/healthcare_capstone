# Journal global (issue #34)

Il répond à trois questions : qui a fait quoi, qui a tenté quoi, et le système va-t-il bien.

| Catégorie | Contenu | Collection | Protection |
|---|---|---|---|
| ACTIVITY | Actions des patients, médecins et admins, décisions de l'IA | `activity_log` | chaîne HMAC-SHA256 |
| SECURITY | Connexions, 401, 403, 429, actions d'administration | `activity_log` | chaîne HMAC-SHA256 |
| Opérationnel | Erreurs 5xx, requêtes lentes, pannes du service IA | `operational_log` | effacé après 30 jours |

Le journal d'accès du patient (`access_log`, issue #23) reste séparé et inchangé.

## Fonctionnement

1. `RequestAuditFilter` est placé devant la chaîne de sécurité : il voit aussi les requêtes refusées. Un nouvel endpoint est journalisé sans code supplémentaire.
2. Chaque requête reçoit un identifiant (`X-Request-ID`), commun aux trois catégories et à la console.
3. `AuditService` ajoute l'événement à la chaîne. `AuditHead` garde le dernier maillon, signé, pour révéler l'effacement des derniers événements.

## L'IA comme acteur

Chaque analyse crée un événement `AI_DECISION` de l'acteur `system-ai` : modèle, empreinte SHA-256 du fichier modèle, seuils et durée. Si le service IA ne répond pas, l'événement est `AI_FALLBACK`.

La probabilité n'est pas écrite, car c'est une donnée médicale. Le journal contient son empreinte (`decisionFingerprint`), calculée sur les entrées et le résultat. `GET /api/v1/admin/audit/ai/{analysisId}/verify` la recalcule et dit si l'analyse stockée a été modifiée.

## Ce qui n'est jamais écrit

Mot de passe, jeton, adresse e-mail, contenu de message, valeur médicale. Pour une connexion, `details.account` est une empreinte du compte visé.

## Endpoints (ADMIN)

`/api/v1/admin/audit/` : `events` (filtres `category`, `outcome`, `actorRole`, `actorId`, `action`, `requestId`), `operational`, `summary`, `verify`, `ai/{analysisId}/verify`.

## Limites connues

- Qui possède `AUDIT_HMAC_SECRET` et la base peut recalculer la chaîne. Recopier `headHash` hors du serveur permet de le détecter.
- L'effacement simultané de la fin du journal et de sa tête, backend arrêté, n'est pas détecté sans cette copie.
- Une seule instance du backend peut écrire dans la chaîne.
- Si l'écriture du journal échoue, la requête continue et l'erreur va dans la console : un soin ne doit pas être bloqué.
- Au-delà de 30 requêtes anonymes par minute et par IP, un seul événement `ANONYMOUS_FLOOD` est écrit.
- Sous Docker Desktop, le backend peut voir la passerelle Docker au lieu de l'adresse du client. À traiter avec le reverse proxy (issue #21) et `TRUSTED_PROXIES`.
