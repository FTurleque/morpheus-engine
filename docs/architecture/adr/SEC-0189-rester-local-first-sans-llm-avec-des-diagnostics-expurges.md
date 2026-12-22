---
id: SEC-0189
title: "Rester local-first et sans LLM obligatoire, avec des diagnostics locaux et expurgés"
domain: security
rules: true
files: ["**/pom.xml"]
---

# Rester local-first et sans LLM obligatoire, avec des diagnostics locaux et expurgés

## Context

Les spécifications d'un projet peuvent contenir une architecture future, des exigences métier, des vulnérabilités
connues ou des noms de clients. MORPHEUS les lit, les indexe et les sert à des agents IA. Deux facilités les feraient
sortir de la machine : confier l'extraction ou la recherche à un LLM, et observer le produit par une télémétrie
externe. La première rendrait aussi le moteur non déterministe, coûteux et inutilisable hors ligne.

L'exploitation demande pourtant des diagnostics : événements à code stable, compteurs, durées, liveness et readiness.
Ils doivent exister localement et ne révéler ni secret ni chemin.

```text
local observability != mandatory external telemetry
structured event != unredacted secret/path dump
health != readiness
UNKNOWN/UNAVAILABLE != false success
external link/symlink != followed by default
ignored path policy != implicit incidental behavior
write hardening unsupported != hardened
MORPHEUS operability != JARVIS orchestration
```

### Critères de décision

1. Aucune donnée ne quitte la machine sans un choix explicite de l'opérateur. Ce critère prime.
2. Le résultat est reproductible, y compris hors ligne et en CI.
3. L'exploitant dispose de diagnostics utiles sans service tiers.

### Alternatives

Étudiées à l'époque (ADR-0004) :

- **LLM obligatoire pour toute ingestion** — incompatible avec la confidentialité, la reproductibilité et l'autonomie.
- **Service SaaS central comme backend** — rejeté comme prérequis ; il peut devenir un mode de déploiement optionnel.

Analyse du 2026-12-22 : **télémétrie externe obligatoire** — des diagnostics centralisés, mais une sortie de données
par défaut, que le premier critère exclut.

### Capacités qui fonctionnent sans IA générative

```text
discovery
ingestion
normalization
storage
versioning
traceability
current/proposed separation
structured querying
compact context output
```

L'IA peut s'ajouter en extension ou en provider spécialisé : proposition de liens de traçabilité, résumé de
changements, détection heuristique de contradictions, brouillons, recherche sémantique.

### Ce qui est expurgé

- La valeur d'un attribut dont la clé contient `token`, `password`, `secret`, `apiKey`, `authorization` ou
  `credential` (casse, `-` et `_` ignorés).
- Un chemin absolu porté par une clé qui finit par `path`, `file`, `directory` ou `root`, ou qui contient `workspace`,
  `database` ou `home`.
- Un secret reconnu dans un texte libre, dont un en-tête `Authorization`.
- Le home utilisateur, remplacé par un marqueur stable.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

MORPHEUS fonctionne en entier sur la machine, sans LLM, sans service cloud et sans dépendre d'un fournisseur IA :
c'est ce qui garde les spécifications privées et les résultats reproductibles.

1. **Capacités essentielles** : de la découverte à la sortie de contexte compact, elles fonctionnent sans IA
   générative.
2. **Par défaut** : les fichiers restent sur la machine, rien ne part vers une API externe, l'index se reconstruit
   localement, le hors-ligne est possible après installation.
3. **Réseau** : provider ou intégration opt-in, avec consentement explicite et signalement des données envoyées. Une
   fonction qui exige un service distant a son ADR.
4. **LLM** : extension optionnelle, au résultat marqué dérivé ou heuristique ; jamais seule source d'un fait
   déterministe ; aucun type LLM dans un contrat du domaine.
5. **Événements** : code stable lisible par une machine, niveau, attributs canoniques, par le port
   `OperationalEventSink` (`morpheus-application`) ; aucun backend réseau imposé.
6. **Expurgation** : secrets, chemins absolus et home utilisateur sont expurgés avant l'écriture du sink JSON-lines.
7. **Mesures** : compteurs et durées (synchronisation, providers, composition, intégrations) restent locaux au
   processus, thread-safe et consultables sans export.
8. **Sondes** : `health` dit que le processus vit ; `readiness`, que ses dépendances locales permettent de servir un
   état cohérent.
9. **Scan** : il ignore par défaut les répertoires de métadonnées, de build et de dépendances, et ne suit pas les
   liens symboliques.
10. **Écritures sensibles** : propriétaire seul quand POSIX ou les ACL le permettent, chemin symbolique refusé ;
    `UNSUPPORTED` reste explicite, jamais présenté comme `HARDENED`.

Périmètre : tous les modules. Hors périmètre : journal en fichier (ADR-0146), garantie de lecture (ADR-0157).

## Do's and Don'ts

### Do

- Offrir des exclusions configurables.
- Activer explicitement les sinks utiles dans les racines de composition, avec des attributs bornés.
- Faire sonder les dépendances locales par `readiness`.
- Documenter une dépendance qui demande un téléchargement initial.

### Don't

- Ne pas rendre une clé API, un service cloud ou un LLM nécessaire au fonctionnement par défaut.
- Ne pas placer le contenu complet d'une spécification dans une télémétrie ni dans un attribut opérationnel.
- Ne pas déduire `readiness` de la seule liveness du processus.
- Ne pas écrire un attribut sensible avant expurgation.

## Consequences

### Positive

- MORPHEUS s'emploie sur un dépôt privé, hors ligne et en CI, sans coût d'IA ni fournisseur imposé.
- Faits et inférences restent séparés.
- Un vivant non prêt se voit, et les diagnostics se lisent par une personne comme par une machine.

### Negative

- L'extraction depuis du texte libre est moins fiable : les providers structurés sont à privilégier.
- Une fonction sémantique peut exiger un modèle ou un index local.
- Les adaptateurs doivent activer eux-mêmes leurs sinks.

### Risks

- Aucun contrôle global ne prouve l'absence d'appel réseau par défaut : seule la revue verrait une dépendance réseau
  ajoutée à un chemin par défaut.
- Le durcissement dépend du système de fichiers : un mécanisme absent est rapporté `UNSUPPORTED`.

### Réversibilité

Une extension IA ou un export de mesures s'ajoute sans revenir sur la décision, tant qu'il est optionnel. Rendre un
service distant obligatoire changerait la promesse faite aux dépôts confidentiels et demande un ADR de remplacement.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `SEC-0189-rester-local-first-sans-llm-avec-des-diagnostics-expurges.rules.ts` :
  `no-llm-client-dependency`.
- `m27/ReasoningPlatformArchitectureTest#reasoningCoreContainsNoTransportPersistenceOrProcessExecution`
  (`morpheus-architecture-tests`) : `java.net.http` interdit dans le noyau de raisonnement.
- `m19/LocalOperabilityContractTest` (`morpheus-architecture-tests`) : liveness et readiness distincts, readiness qui
  sonde le store local.
- `OperationalObservabilityContractTest` (`morpheus-application`) : expurgation avant l'écriture, en-têtes
  d'autorisation en texte libre, compteurs et durées locaux, attributs canoniques et immuables.
- `SensitiveValueRedactorCrossPlatformTest` (`morpheus-application`) : chemins Windows, UNC et POSIX.
- `LocalWritePermissionHardenerTest` (`morpheus-application`) : durcissement au propriétaire seul, cible symbolique
  refusée.
- `LocalSourceInventorySecurityTest`, `IntermediateSymlinkBoundaryTest`, `ScanWorkspaceBoundaryTest`
  (`morpheus-application`) : répertoires ignorés, liens non suivis, racine symbolique refusée.

### Manual Enforcement

- La revue vérifie qu'aucune clé API n'est requise, qu'aucun appel externe n'est fait par défaut et que les tests
  principaux tournent sans LLM.
- Un durcissement non supporté reste rapporté `UNSUPPORTED` (`LocalWritePermissionHardener.Result`).

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [§4, stratégie de solution](../arc42/04-strategie-solution.md),
  [§8.9, observabilité et preuves](../arc42/08-concepts-transverses.md).
- Étude ou PR : [validation M0](../../project/validation/VALIDATION_M0.md),
  [validation M19](../../project/validation/VALIDATION_M19.md).
- Décisions liées : [ADR-0095](ARCH-0095-evidence-backed-assisted-reasoning.md) (raisonnement assisté),
  [ADR-0105](SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md) (secrets),
  [ADR-0106](BE-0106-inbound-bound-is-defensive-outbound-bound-is-a-defect.md) (bornes),
  [ADR-0146](BE-0146-journal-operationnel-slf4j-et-fichier-borne.md) (journal opérationnel),
  [ADR-0157](SEC-0157-aucun-contenu-n-est-lu-a-travers-un-lien-ni-hors-de-l-espace-de-travail.md) (lecture de l'espace
  de travail).
- Remplace : [ADR-0004](../../project/history/adr/SEC-0004-local-first-no-llm-core.md),
  [ADR-0087](../../project/history/adr/SEC-0087-local-first-operability-and-secure-diagnostic-defaults.md) · Remplacé par : —
