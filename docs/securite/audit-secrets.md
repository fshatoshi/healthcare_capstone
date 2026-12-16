# Audit : zero secret en dur (issue #20)

Date : 2026-12-16

## Objectif
Garantir qu'aucun secret (mot de passe, cle JWT, identifiants Mongo / Redis /
MinIO) n'est ecrit en dur dans le depot, et que tout passe par des variables
d'environnement.

## Methode
Recherche sur les fichiers suivis par git (`git grep`) de :
- valeurs litterales affectees a des champs sensibles dans la config
  (yml, properties, Dockerfile, docker-compose) ;
- chaines de connexion avec identifiants en dur (`mongodb://user:pass@`, `redis://...`) ;
- `@Value` avec une valeur par defaut secrete ;
- litteraux longs facon cle / jeton dans le code Java ;
- cles / jetons en dur cote mobile et cote service IA ;
- presence d'un fichier `.env` commite.

## Resultat : aucun secret en dur

| Zone | Constat |
|------|---------|
| Config backend (`application.yml`) | Tous les secrets via `${...}` (MONGO_USER/PASS, REDIS_PASS, MINIO_USER/PASS, JWT_SECRET). |
| Valeurs par defaut | Les champs sensibles (`jwt.secret`, `minio.secretKey`, MONGO_PASS, REDIS_PASS) n'ont AUCUN defaut. L'application refuse de demarrer sans le secret (fail-fast), ce qui evite un secret de repli faible. |
| `docker-compose.yml` | Identifiants des services via `${...}`, lus depuis `.env`. |
| Mobile | Aucune cle / jeton en dur. |
| Service IA (Python) | Aucun secret en dur. |
| `.env` | Ignore par git (`.gitignore`) et non suivi. Seul `.env.example` est commite, avec des placeholders (`a_remplir`). |

## Checklist (issue #20)
- [x] Audit du depot (recherche de cles et litteraux sensibles)
- [x] Tout passe par `.env` / variables d'environnement
- [x] `.env.example` a jour, `.env` bien ignore

## Bonnes pratiques deja en place
- Les secrets ne quittent jamais le depot (`.env` ignore).
- `.env.example` documente toutes les variables necessaires sans valeur reelle.
- Pas de secret de repli dans le code : si une variable manque, le backend ne
  demarre pas, plutot que d'utiliser une valeur faible par defaut.

## Recommandations futures (hors perimetre de cette issue)
- En production, injecter les secrets via un gestionnaire dedie (Docker secrets,
  Vault) plutot qu'un fichier `.env`.
- Rotation reguliere du `JWT_SECRET`.
- Verifier l'historique git si un `.env` a pu etre commite par le passe, et le
  purger le cas echeant.
