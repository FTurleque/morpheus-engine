# §11 — Risques et dette technique

> **Sources actives** : code et build du HEAD `main`, ADR, preuves R3/D2,
> pipeline exact-head et registre détaillé [`../risks/register.md`](../risks/register.md).
>
> Échelle : probabilité et impact de 1 (faible) à 3 (élevé) ; exposition = P × I.

---

## 11.1 Risques techniques

| ID | Risque | P | I | E | Mitigation actuelle |
|----|--------|:-:|:-:|:-:|---------------------|
| RT-01 | Concurrence SQLite accrue si le mode remote devient fortement multi-écrivain | 2 | 3 | **6** | `journal_mode=PERSIST`, busy timeout, transactions bornées, une connexion physique scopée par opération, leases, réservation atomique des séquences de version, backups ; observabilité de contention (`sqlite.contention.*`, `sqlite.transaction.duration`) et tests de stress multi-écrivain ; substitution possible derrière les ports si besoin prouvé |
| RT-02 | Retour à un ancien binaire après migration de schéma non rétrocompatible | 2 | 3 | **6** | Migrations forward-only explicites, checksums, refus des schémas futurs, backup avant opérations sensibles, restore offline |
| RT-03 | `jdk.httpserver` peut devenir limitant sous charge serveur importante | 2 | 2 | **4** | Mode remote optionnel et borné ; harnais de charge reproductible (`MorpheusRemoteLoadProfileTest`) et critères objectifs de remplacement documentés — mesurer avant toute substitution et formaliser un ADR si nécessaire |
| RT-04 | Évolution du MCP SDK 2.2.1 ou de ses contrats clients | 2 | 2 | **4** | Version épinglée, tests de contrat, MCP STDIO borné, diagnostics redacted et configuration conservatrice |
| RT-05 | Plugin provider externe malformé, trop volumineux ou non fiable | 2 | 2 | **4** | Discovery metadata-only sans symlink avec revalidation d'identité avant/après lecture, activation explicite, SHA-256 obligatoire en remote, staging vérifié, budgets d'ingestion et environnement enfant minimisé |
| RT-06 | Diagnostic runtime limité : par défaut, aucun fichier de journal n'est écrit | 2 | 2 | **4** | Health/metrics, erreurs structurées, diagnostics des pairs expurgés ; journal opérationnel borné, écrit dans un fichier quand `MORPHEUS_OPERATIONAL_LOGS=file` ([ADR-0146](../adr/BE-0146-journal-operationnel-slf4j-et-fichier-borne.md)) ; toute évolution doit préserver stdout MCP |
| RT-07 | Baseline remote limitée à Bearer auth / RBAC, sans IAM entreprise | 1 | 2 | **2** | Périmètre explicitement documenté ; mutations inter-processus sérialisées, live reload, audit secret-free roulant borné ; mot de passe TLS résolu tardivement en `char[]` et jamais retenu dans les options de lancement ; SSO/LDAP seulement après besoin et ADR dédiés |
| RT-08 | macOS non qualifié dans la baseline de distribution | 2 | 1 | **2** | Windows + Linux sont les plateformes qualifiées ; lane advisory `macos-smoke` de `nightly.yml` sur cadence quotidienne bornée (observation, pas qualification) ; ajouter macOS uniquement si support produit décidé |
| RT-09 | Drift entre documents historiques et HEAD actuel | 2 | 2 | **4** | Sources de vérité hiérarchisées ; réconciliation documentaire et contrats d'architecture sur les invariants CI |
| RT-12 | Peer MCP externe MINOS/NEXUS compromis | 2 | 2 | **4** | JAR optionnel/pinnable, environnement hérité réduit à une allowlist, descendants observés et terminés, frames/queues bornées, stderr et exceptions peer redacted ; la frontière n'est pas une sandbox OS |
| RT-13 | Le gate CVE dépend du NVD : ses deux sources de rafraîchissement sont publiées par le même service | 1 | 2 | **2** | Deux chemins indépendants (API avec clé, flux JSON sans clé) ; refus d'une base trop ancienne ; alertes avant la limite. Risque résiduel **accepté** le 27/12/2026, sans troisième source |
| RT-14 | Distribution Windows non signée : l'éditeur est inconnu pour Windows, et rien de natif ne distingue l'installeur officiel d'un substitut | 3 | 2 | **6** | Risque **accepté** : somme SHA-256 et attestation de provenance publiées avec chaque binaire ; la chaîne de signature est exercée chaque nuit avec une identité d'essai |
| RT-15 | Expiration ou révocation du certificat de signature entre deux releases, une fois la signature en service | 2 | 2 | **4** | Échec nommé avant toute publication ; signatures horodatées ; échéance suivie par le mainteneur |

Le risque de gouvernance d'une branche non protégée est clos : le ruleset **Protect main** protège `main`, seule branche longue, impose les PR, les checks exact-head requis, la résolution des conversations et interdit suppression/non-fast-forward sans bypass.

---

## 11.2 Dette technique / documentaire

| ID | Dette | Domaine | Priorité | Traitement |
|----|-------|---------|----------|------------|
| DT-10 | Couverture historique globale encore modeste malgré un changed-code gate strict | Qualité | **Moyenne** | Relever les ratchets M21 (valeurs en §11.3) dans le plafond qualifié de chaque échelle, après preuve sur les deux plateformes |
| DT-19 | Interdits textuels de type sans intention écrite dans les tests d'architecture | Gouvernance des tests | Basse | Plafond qui ne fait que baisser, à zéro : un nouvel interdit sans message fait échouer le build |

Les dettes closes (`DT-01`, `DT-03`, `DT-11`, `DT-14` à `DT-18`), les positions assumées (`DT-04`, `DT-05`, `DT-12`,
`DT-13`) et ce qui les rouvrirait sont dans le [registre détaillé](../risks/register.md).

---

## 11.3 Points explicitement **non** considérés comme des incohérences

### Un gate différent par plateforme

Le job `exact-head` de `ci.yml` exécute le gate **M21** sur Ubuntu et le gate **M28** sur Windows. M21 est le gate durable
d'intégrité et de convergence des surfaces ; M28 y ajoute la construction et l'installation réelles des installeurs
Windows. Une pull request qui ne change que de la documentation n'exécute sur Windows que `mvnw clean verify`. Ces noms
sont ceux des gates, pas ceux du dernier jalon livré.

Les seuils actifs sont :

```text
Surefire written        >= 5071
Surefire generated      >= 2417
architecture            >= 1538
aggregate line          >= 92.9%
aggregate branch        >= 81.4%
per-module line         >= 91.4%
per-module branch       >= 78.3%
changed-line            >= 80%
changed-branch          >= 70%
```

Le workflow de sécurité rafraîchit sa base OWASP de confiance **quotidiennement** et refuse sur PR un cache âgé de plus de 72 h. Le workflow de release produit une attestation GitHub de provenance sur les tags `vX.Y.Z` atteignables depuis `main` et refuse d'écraser une release existante.

### `docs/architecture/overview.md`

Ce document date de la phase de conception C0. Son statut historique ne doit
pas être changé artificiellement en « M27 » ou « M28 ». Lorsqu'une documentation
active le cite, elle doit le qualifier comme source historique et laisser les
ADR, le code et les validations plus récentes primer.

---

## 11.4 Règle d'évolution

Les risques futurs (backend alternatif, IAM entreprise, nouveau framework HTTP,
macOS, changement de build) ne reçoivent pas à l'avance un numéro d'ADR. La
séquence attendue est :

```text
besoin démontré
  -> options comparées
  -> ADR créé
  -> implémentation
  -> tests / preuves
  -> acceptation
```

Cette règle évite de transformer des hypothèses en roadmap implicite.
