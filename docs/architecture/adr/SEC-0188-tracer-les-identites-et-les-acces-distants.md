---
id: SEC-0188
title: "Tracer les identités et les accès distants sans bloquer la révocation"
domain: security
rules: true
files: ["docs/user/TEAM_REMOTE_SERVER.md"]
---

# Tracer les identités et les accès distants sans bloquer la révocation

## Context

Après l'abus d'un jeton distant, l'opérateur a deux questions : quel principal a fait quoi, et puis-je révoquer son
jeton maintenant ? Deux traces y répondent, et elles ne se mélangent pas.

- **L'audit d'identités** dit ce qui arrive aux identifiants : création, rotation, révocation. Il vit dans le fichier
  d'identités (ADR-0094), en lignes `# audit|instant|mutation|principal|role`, à côté des lignes
  `principal|role|sha256[|expiresAt]`.
- **Le journal d'accès** dit à quoi les identifiants servent. Le serveur autorise chaque requête une fois
  (`MorpheusRemoteRoutePolicy.authorize`), ce qui donne le gabarit de route et le rôle exigé ; chaque réponse porte un
  identifiant dans `X-Request-Id`.

Chaque trace a son danger. L'audit est relu à chaque écriture pour être préservé : une lecture stricte ferait échouer
une révocation sur une seule ligne abîmée (écriture partielle, édition manuelle, copie tronquée), alors que le lecteur
d'identités ignore les lignes `#`. Le journal est borné : avec une seule rotation, un jeton READ qui enchaîne les
lectures (environ quatre-vingt mille requêtes pour la fenêtre par défaut) chasserait la trace des écritures.

### Critères de décision

1. Un identifiant compromis reste révocable quel que soit l'état des traces. Ce critère prime.
2. Une mutation distante est attribuable à un principal, et un appelant sans droit d'écrire ne peut pas effacer cette
   trace.
3. Une perte de trace est visible.

### Alternatives

Étudiées à l'époque pour l'audit (ADR-0100) :

- **Ignorer les lignes illisibles, ou jeter tout l'audit** — l'opérateur perd la preuve sans savoir ce qu'il a perdu.
- **Séparer l'audit dans un second fichier** — casse l'écriture atomique commune et crée un état où l'un est écrit et
  l'autre non.
- **Journaliser un avertissement** — l'entrée d'audit est déjà un avertissement durable, borné et sans secret.
- **Rendre `audit(Path)` tolérante** — la seule surface qui montre une corruption ne la montrerait plus.

Étudiées à l'époque pour le journal (ADR-0172) :

- **Tout servir et compter** — une mutation non attribuée passerait dès que le disque est plein, peut-être rempli
  exprès.
- **Tout refuser, lectures comprises** — un disque plein rendrait muette la route de statut qui dit pourquoi.
- **Consigner le chemin brut** — il porte des identifiants et un contenu choisi par l'appelant.
- **Consigner les 401** — un appelant non authentifié pourrait faire tourner le journal ; un compteur suffit.
- **Étendre l'audit du fichier d'identités** — le trafic y chasserait les mutations d'identifiants et réécrirait à
  chaque requête le fichier qui authentifie.
- **Une route pour lire le journal** — une surface et un rôle de plus : une décision séparée.
- **Borner le débit de lecture par principal** — un état par principal, et des clients honnêtes refusés.

### Raisons du placement des lignes

`accepted` précède le service, sinon la requête qui fait tomber le serveur ne laisserait rien. Une route
d'administration en `GET`, comme les métriques, est une lecture : la refuser faute de journal cacherait le compteur
`remote.access.journal.lost` au moment utile. Écrire un fichier entre la réponse et la fermeture laisse le serveur
HTTP du JDK fermer une connexion dont le corps n'a pas été lu, et la requête suivante du client échoue. Un refus de
rôle va avec les lectures : un principal qui ne peut pas écrire ne doit pas remplir la rétention des écritures.

### Raisons de la quarantaine

Une ligne illisible est de provenance inconnue : une écriture tronquée peut y avoir laissé n'importe quoi, et la seule
chose sûre à en dire est qu'elle a existé. La première mutation soigne le fichier : la ligne disparaît, sa disparition
est enregistrée, et la lecture stricte redevient possible.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

Les traces sont des preuves, pas une autorité : une perte se voit sans empêcher de révoquer.

1. **Deux fichiers** de journal, hors du fichier d'identités : un objet JSON par ligne, privés au compte, bornés
   (`RemoteAccessJournal.MAX_FILE_BYTES`, `KEPT_GENERATIONS`), par l'écrivain d'ADR-0146.
   `morpheus-remote-access-writes.jsonl` (`WRITES_FILE_NAME`) garde les mutations autorisées ;
   `morpheus-remote-access.jsonl` (`FILE_NAME`) le reste, refus de rôle compris. Chacun tourne à part.
2. **Contenu** : instant, identifiant de requête, principal, rôles détenu et exigé, méthode, gabarit de route,
   statut ; ni chemin, requête, en-tête, corps, jeton ou empreinte.
3. **Quoi** : un 403 est consigné ; pas un 401, un 404 ni un 405.
4. **Deux lignes par mutation** : `accepted` avant le service, puis `completed` ; une lecture en laisse une. Un `GET`
   d'administration est une lecture (`usesPrivilegedConcurrency`).
5. **Un seul endroit** : l'issue s'écrit dans le `finally` de `serve`, après fermeture de l'échange ; une réponse
   jamais envoyée est `unsent`.
6. **Échec** : une mutation sans `accepted` écrit est refusée, `503 ACCESS_JOURNAL_UNAVAILABLE` ; une lecture est
   servie ; `remote.access.journal.lost` monte. Un fichier qui ne s'ouvre pas empêche le démarrage.
7. **Risque écrit** (`SECURITY.md`, guide) : qui peut écrire peut faire tourner la rétention des écritures ; collecter
   les deux fichiers en continu.
8. **Priorité** : état des identifiants > révocation et rotation > conservation de l'audit. Une entrée illisible
   n'empêche aucune mutation d'identités valide.
9. **Quarantaine** : les entrées perdues sont comptées dans une entrée `AUDIT_QUARANTINED`, sujet `morpheus.audit`, sans
   leur contenu.
10. **Rapport strict** : `MorpheusRemoteIdentityFile.audit(Path)` échoue en nommant la ligne fautive.

Périmètre : serveur distant de `morpheus-api`. Hors périmètre : serveur local.

## Do's and Don'ts

### Do

- Conserver les entrées d'audit lisibles de part et d'autre d'une entrée illisible, dans la borne `MAX_AUDIT_RECORDS`.
- Écrire `accepted` après le contrôle du rôle.
- Dire dans `SECURITY.md` et le guide de l'opérateur ce qui fait tourner chaque rétention.

### Don't

- Ne pas faire échouer `revoke`, `rotate` ou `create` à cause de l'audit historique.
- Ne pas séparer identités et audit dans deux fichiers, ni verser le journal d'accès dans l'audit.
- Ne pas laisser `RemoteAccessJournal` lire l'échange HTTP ou un jeton.
- Ne pas écrire l'issue branche par branche, ni entre l'envoi de la réponse et `exchange.close()`.
- Ne pas faire figurer l'emplacement des fichiers dans une réponse distante ni dans le refus de démarrage.
- Ne reprendre aucun contenu d'une ligne rejetée dans une entrée, un message ou une erreur.

## Consequences

### Positive

- Un identifiant compromis reste révocable malgré un audit abîmé, et la perte est elle-même prouvée.
- Une mutation distante est attribuable, et son enregistrement se joint à la réponse par `X-Request-Id`.
- Ni un appelant non authentifié ni un principal READ ne peut faire tourner la rétention des écritures.

### Negative

- L'opérateur collecte deux fichiers ; seuls l'instant et l'identifiant de requête rapprochent une lecture d'une
  écriture.
- Un disque plein ou un fichier des écritures inécrivable refuse les écritures distantes : c'est voulu, et le guide le
  dit.
- Chaque requête ajoute une ligne sous verrou, deux pour une mutation.
- Le contenu d'une ligne d'audit illisible est perdu.

### Risks

- La rotation perd les enregistrements les plus anciens : un journal à conserver doit être collecté.
- Un principal WRITE ou ADMIN peut faire tourner la rétention des écritures, par des écritures toutes attribuées à
  lui.
- Le coût du verrou sous forte concurrence n'est pas mesuré sous Linux.

### Réversibilité

Le format du fichier d'identités n'en dépend pas : `AUDIT_QUARANTINED` n'est qu'une valeur de mutation. Revenir à un
seul journal ne demande aucune migration, mais rend de nouveau la trace des écritures effaçable par des lectures.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `SEC-0188-tracer-les-identites-et-les-acces-distants.rules.ts` :
  `operator-guide-names-the-journal-refusal`, `operator-guide-names-both-journal-files`.
- `m26/RemoteAccessJournalArchitectureTest` (`morpheus-architecture-tests`) : issue écrite une fois dans le `finally`,
  acceptation après le contrôle du rôle, gabarit de route jamais le chemin, journal sans échange ni jeton.
- `RemoteAccessJournalTest` (`morpheus-api`) : `aFloodOfReadsDoesNotRotateAWayAWriteRecord`,
  `theWriteRetentionRotatesWithinItsBound`, `aWriteFileThatCannotBeWrittenRefusesTheWriteAndLeavesTheReadsRecorded`.
- `RemoteAccessJournalHttpTest` (`morpheus-api`) : sur un vrai serveur, chaque requête va dans le bon fichier ;
  fichier des écritures inécrivable : `503`, lecture servie.
- `MorpheusRemoteIdentityAuditRecoveryTest` (`morpheus-api`) : revoke, rotate et create sur un historique corrompu,
  entrées valides gardées, borne, quarantaine unique, aucun écho du contenu rejeté.

### Manual Enforcement

- La revue vérifie le texte du risque de rotation dans `SECURITY.md` et le guide.

## References

- Changement OpenSpec : [consigner qui agit sur le serveur distant](../../../openspec/changes/archive/2026-10-16-record-who-acted-on-the-remote-server/proposal.md),
  [garder l'attribution hors de la rotation](../../../openspec/changes/archive/2026-12-15-keep-the-access-journal-attribution-from-being-rotated-away/proposal.md).
- Vues arc42 : [§8.2, authentification et autorisation](../arc42/08-concepts-transverses.md).
- Étude ou PR : [spécification détaillée du journal](../../developer/specifications/remote-access-journal.md),
  [guide du serveur d'équipe](../../user/TEAM_REMOTE_SERVER.md), `SECURITY.md`.
- Décisions liées : [ADR-0094](SEC-0094-optional-team-remote-server-mode.md) (serveur distant),
  [ADR-0105](SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md) (secrets),
  [ADR-0124](ARCH-0124-qualite-findings-et-faits-tri-etat.md) (dire ce qui n'a pas été observé),
  [ADR-0146](BE-0146-journal-operationnel-slf4j-et-fichier-borne.md) (journal opérationnel).
- Remplace : [ADR-0100](../../project/history/adr/SEC-0100-identity-audit-is-evidence-not-authority.md),
  [ADR-0172](../../project/history/adr/SEC-0172-the-remote-access-journal-keeps-writes-in-a-retention-reads-cannot-rotate.md) · Remplacé par : —
