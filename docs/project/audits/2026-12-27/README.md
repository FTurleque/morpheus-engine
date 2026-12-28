# Audit MORPHEUS du 27 décembre 2026 : synthèse

Tableau de bord : [`tableau-de-bord.html`](tableau-de-bord.html), page autonome à ouvrir dans un navigateur.

**40 constats restent à traiter** sur 41 · **dépôt** `FTurleque/morpheus-engine` · **révision** `b808fef3` (`origin/main`) · **version** 1.2.5 · **schéma SQLite** 29.

## Verdict

Le produit est sain dans son cœur : couches respectées, build vert, aucune faille trouvée qu'un inconnu puisse exploiter à distance. Les deux constats les plus graves sont à sa périphérie : l'installeur Windows peut effacer une base de données placée sous le programme, et une garde de politique répond PASS quand le changement qu'elle surveille a été archivé. Les deux se corrigent en moins d'un jour chacun.

## Contexte

Nouvelle campagne après la clôture de celle du 17 novembre ([`../2026-11-17/`](../2026-11-17/README.md)), dont les 21 réserves écrites ne sont pas republiées. Seize commits et environ 28 500 lignes sont arrivés depuis, dont le lot « premier contact » : il a été lu en priorité. Pour la première fois, la documentation a son propre axe.

**Périmètre.** 3 773 fichiers suivis, 18 modules, 727 fichiers Java principaux (72 086 lignes). Lecture directe du code, aucun serveur d'indexation.

**Build.** `./mvnw clean verify` sur la machine du mainteneur, Windows, JDK 21.0.13.1, worktree détaché : **succès en 13 min 47**, **6 269 tests**, 0 échec, 23 ignorés, dont 1 347 d'architecture, les deux verdicts d'enforcement à 0. Couverture agrégée : 93,9 % des lignes, 83,3 % des branches.

**Méthode.** Un agent par axe, puis deux relecteurs qui n'avaient produit aucun constat. Des 42 constats bruts, deux paires ont été fusionnées et deux constats reclassés en Documentation ; la relecture a corrigé le texte de 19, abaissé une sévérité (AUD-DOC-02), ajouté un constat (AUD-DEP-48) et n'en a rejeté aucun.

## Notes par axe

**Une note trompe, à savoir avant de la lire.** *Qualité* à 49 ne dit pas que le code est fragile : 16 de ses 18 constats viennent d'autres axes et y comptent une seconde fois ; seuls deux naissent de l'axe lui-même. Et les sept notes ne se comparent pas aux 100 du 24 décembre, qui disaient seulement qu'aucun constat de l'ancienne campagne ne restait ouvert.

Barème : 100 − 25 par Critique − 10 par Élevée − 4 par Moyenne − 1 par Faible ; un constat compte sur chacun de ses axes.

| Axe | Note | Élevée | Moyenne | Faible | Info | Calcul |
|---|---|---|---|---|---|---|
| Architecture | 83 | 0 | 3 | 5 | 0 | 100 − 12 − 5 |
| Qualité | 49 | 2 | 5 | 11 | 0 | 100 − 20 − 20 − 11 |
| Sécurité | 88 | 0 | 2 | 4 | 0 | 100 − 8 − 4 |
| Tests | 77 | 1 | 2 | 5 | 0 | 100 − 10 − 8 − 5 |
| Performance | 90 | 0 | 2 | 2 | 1 | 100 − 8 − 2 |
| Dépendances | 79 | 1 | 2 | 3 | 0 | 100 − 10 − 8 − 3 |
| Documentation | 74 | 0 | 3 | 14 | 0 | 100 − 12 − 14 |

## Les cinq constats majeurs

1. **AUD-DEP-44 (Élevée)** : un répertoire de données choisi sous le répertoire du programme est effacé par la mise à jour Windows, puis par la désinstallation. Il faut le mode Avancé, mais la perte est définitive pour les politiques, portefeuilles, vues et audits. Établi par lecture, à reproduire sous Windows.
2. **AUD-QUA-42 (Élevée)** : une garde de contraintes bloquante passe d'UNKNOWN à PASS dès que son changement est archivé. Exécuté deux fois. Contraire à ADR-0093.
3. **AUD-PRF-33 (Moyenne)** : l'archive partage la borne de 100 000 lignes des exigences courantes. Ce dépôt en occupe 60 137 ; dans sept semaines à quatre mois selon le rythme, sa synchronisation sera refusée en entier.
4. **AUD-ARC-36 (Moyenne)** : un `sync` qui suit un `composition sync` remplace le snapshot composé sans le dire. Exécuté.
5. **AUD-DEP-45 (Moyenne)** : l'installeur oublie les répertoires personnalisés et rebranche les clients MCP sur la base par défaut, même en silencieux.

## Thèmes transverses

1. **L'installeur ne connaît que le cas standard.** Les répertoires choisis en mode Avancé sont acceptés, puis oubliés à la mise à jour, jamais transmis au terminal, et effacés s'ils sont sous le programme. Le chemin par défaut, lui, est très bien tenu. (AUD-DEP-44, AUD-DEP-45, AUD-DEP-46, AUD-DEP-48)
2. **L'archive est entrée dans le modèle sans son statut ni son prix.** Depuis la 1.2.5, les changements archivés sont lus. Selon la lecture, ils existent, n'existent pas ou n'ont aucune contrainte ; ils consomment la même borne que les exigences courantes et sont relus même quand ils ne servent pas. (AUD-QUA-42, AUD-ARC-37, AUD-PRF-33, AUD-PRF-34, AUD-PRF-35, AUD-SEC-29, AUD-DOC-13)
3. **L'unification s'est arrêtée au cas d'usage.** Le cœur est unique, mais chaque transport décide encore seul de ce que vaut un projet absent, un répertoire disparu ou un refus nommé. Une commande publie toujours à côté du cas d'usage. (AUD-ARC-35, AUD-ARC-36, AUD-ARC-38, AUD-ARC-39, AUD-ARC-40, AUD-QUA-44)
4. **Protéger après avoir écrit.** Copie avant migration, sauvegarde et journaux naissent lisibles, puis sont restreints. La bonne primitive existe depuis décembre et n'a qu'un appelant. (AUD-SEC-27, AUD-SEC-28)
5. **Ce qu'aucun test ne lit prend du retard.** Planchers de présence restés au 15 décembre, exemples du guide de requêtes refusés par le parseur, pages de spécification qui citent des tests disparus, consignes d'agent périmées. Là où un test compare la page au code, aucun écart n'a été trouvé. (AUD-TST-37, AUD-TST-38, AUD-DOC-01, AUD-DOC-02, AUD-DOC-08, AUD-DOC-11)

## Sprints

| Sprint | Titre | Constats | Élevée | Moyenne | Faible | Charge (j) |
|---|---|---|---|---|---|---|
| 1 | Ne rien perdre, ne rien laisser passer | 5 | 2 | 2 | 1 | 1,25 à 5 |
| 2 | Les gates disent vrai | 5 | 0 | 1 | 4 | 1,25 à 5 |
| 3 | Fichiers privés et frontières de confiance | 5 | 0 | 2 | 3 | 1,25 à 5 |
| 4 | Une seule réponse par cas sur les trois surfaces | 5 | 0 | 1 | 4 | 2 à 7 |
| 5 | Synchronisation et archive : la borne et le coût | 6 | 0 | 3 | 3 | 3,75 à 12 |
| 6 | La documentation décrit le code livré | 14 | 0 | 1 | 13 | 4,25 à 16 |

Enveloppe de 13,75 à 50 jours. Détail et critères de sortie dans [`sprints.md`](sprints.md), urgence dans [`plan-action.md`](plan-action.md), carte dans [`architecture.md`](architecture.md), constats dans [`findings.md`](findings.md).

**Chemin critique.**

- **AUD-QUA-42** (S, sprint 1) : crée le résultat « changement absent ou archivé » qu'emploie AUD-ARC-37.
- **AUD-DEP-45** (S, sprint 1) : sans la mémoire des racines, réparer les clients en ligne de commande (AUD-DEP-46) étendrait le rebranchement sur la mauvaise base.
- **AUD-PRF-33** (M, sprint 5) : la borne choisie pour l'archive dicte ce que CLI.md doit conseiller (AUD-DOC-13). C'est aussi le seul constat qui a une échéance.

## Ce qui tient

Frontières de modules et racines de composition ; repli des accents et classement de la recherche, éprouvés sur tout Unicode et sur les deux stores ; reçu d'une synchronisation sans changement ; voie CI courte, qui rend la voie complète au moindre doute ; journal distant ; workflows sans `pull_request_target` et actions épinglées ; aucune CVE trouvée sur les versions livrées ; 4 587 liens Markdown, aucun cassé.

## Angles morts

- **Windows.** Les constats de l'installeur (AUD-DEP-44 à 46 et 48) sont établis par lecture : à reproduire sur une machine de test avant correction. ACL et arrêt des programmes non éprouvés.
- **Pas de graphe d'appels complet.** Sans indexation, le code atteint par réflexion, `ServiceLoader`, `var` ou lambda est mal couvert.
- **Cœur ancien survolé.** Transport MCP, intégrations MINOS et NEXUS, hôte de plugins, portefeuilles, politiques et vues : peu ou pas relus ligne à ligne. La priorité est allée au code arrivé depuis le 24 décembre.
- **Mesures hors du produit.** Les durées viennent de SQLite par Python et de classes compilées à part, sous Linux ; ni le surcoût de JDBC, ni la contention entre une synchronisation et des lecteurs n'ont été mesurés.
- **Dépendances.** Versions et avis consultés sur le web le 27 décembre ; le scan OWASP n'a pas été rejoué, et les transitives `networknt` et `snakeyaml` restent sans réponse.
- **GitHub.** Protection de branche, checks requis, secrets et fichiers publiés ne sont pas lisibles depuis le dépôt.
- **Règles d'architecture.** Seules deux règles aveugles aux références de méthode ont été relevées ; les autres règles de même forme n'ont pas été passées en revue une à une.
- **Secrets.** Recherche par noms de fichiers et motifs sur les commits récents, pas sur tout l'historique : rien trouvé.
