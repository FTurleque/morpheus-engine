# Audit MORPHEUS du 17 novembre 2026 — synthèse exécutive

> **État au 23 décembre 2026** (`b2f32d14`, build vert, 5 974 tests). Les dix sprints sont livrés et **soldés** : les trois partiels
> du 19 décembre se ferment avec l'acceptation des six ADR (22/12) et la correction d'AUD-SEC-26 (PR #703). Des six constats
> nés des revérifications, trois sont fermés, dont la seule Élevée ; **trois Faibles restent** (AUD-QUA-41, AUD-ARC-34,
> AUD-DEP-43). Bilan : 57 des 60 constats actionnables fermés, dont 28 avec une réserve écrite. Notes sur les constats non
> fermés : Architecture 99, Qualité 99, Sécurité 99, Tests 98, Performance 100, Dépendances 99. Ces notes ne comptent pas les
> réserves. Détail des passes : [`reverification-2026-12-19.md`](reverification-2026-12-19.md),
> [`reverification-2026-12-22.md`](reverification-2026-12-22.md), [`reverification-2026-12-23.md`](reverification-2026-12-23.md).
> Le texte ci-dessous est celui du 17 novembre.

**Dépôt** `FTurleque/morpheus-engine` · **révision** `a04f32bd` (`origin/main`, 17 novembre 2026, 21 h 40) · **version produit** 1.2.2 ·
**schéma SQLite** 24 · **date** 17 novembre 2026.

## Contexte

Nouvelle campagne, six axes, après la clôture de celle du 9 octobre ([`../2026-10-09/`](../2026-10-09/README.md)) : ses 138 constats
étaient tous corrigés, caducs ou tenus à la revérification du matin même. Cette campagne n'en reprend aucun, et ses
identifiants continuent leur numérotation : aucun identifiant ne désigne deux constats.

**Périmètre.** 3 123 fichiers suivis, 1 520 fichiers Java (712 en `src/main` pour 69 114 lignes, 808 en `src/test` pour
137 241 lignes), 18 modules Maven, 80 ADR en vigueur et 88 archivés. Le dépôt tient sous le seuil des 2 000 fichiers de
code : aucun module n'a été écarté *a priori*. Le cœur lu en profondeur a été classé par imports entrants, volume et
fréquence de modification : `morpheus-api`, `morpheus-cli`, `morpheus-mcp-transport`, `morpheus-application`,
`morpheus-store-sqlite`, `morpheus-provider-openspec`, `morpheus-mcp`, les intégrations MINOS/NEXUS, `morpheus-provider-sdk`.

**Build.** `./mvnw clean verify` sur la machine du mainteneur, Windows, JDK 21.0.13, dans un worktree détaché sur
`a04f32bd` : **BUILD SUCCESS en 9 min 50**, **5 475 tests**, 0 échec, 14 ignorés, dont **1 100** dans
`morpheus-architecture-tests`, les deux verdicts d'enforcement à **0**. Couverture à cette tête : agrégée 93,16 % lignes /
81,55 % branches, par module 90,49 % / 77,79 %, crédit emprunté 802 lignes / 383 branches. Les mesures de coût (regex,
connexions TLS, profondeur d'expression SQLite) ont été rejouées sur des programmes minimaux, pas sur le produit construit.

**Méthode.** Un agent par axe, lecture directe du code, aucun serveur d'indexation. Consolidation, puis relecture par
un agent qui n'avait produit aucun constat : **un doublon retiré, une fusion, cinq sévérités déplacées** (deux montées en
Élevée, trois descendues), un chiffre de titre faux corrigé, et **cinq dépendances de confort retirées** sur quatorze (une sixième est tombée avec le doublon).

## Constats

**62 constats** : 0 Critique, **4 Élevée**, 22 Moyenne, 28 Faible, 8 Info. Détail dans [`findings.md`](findings.md), données
dans [`findings.json`](findings.json).

## Notes par axe

Barème : 100 − 25 par Critique − 10 par Élevée − 4 par Moyenne − 1 par Faible, plancher 0 ; un constat compte sur chacun
de ses axes.

**Deux notes communiquent faux, et il faut le savoir avant de les lire.** *Performance* à 47 doit 20 points à deux
constats de sécurité qui portent aussi l'axe Performance (une connexion TLS suspendue, des regex quadratiques) : ses
propres constats ne comptent aucune Élevée. *Sécurité* à 49 ne dit pas que le produit est fragile : les trois Élevées
exigent chacune une condition — atteindre le port remote, déposer un fichier dans un workspace synchronisé, ou ouvrir
une session sur la machine de l'opérateur — et le cœur des défenses (authentification à temps constant, façade sans
contrebande de chemin, pin des plugins) tient. Enfin, ces notes ne se comparent pas aux 100 de la revérification du
matin : celles-là disaient qu'aucun constat de la campagne précédente ne restait ouvert, celles-ci comptent ce qu'une
campagne neuve a trouvé.

| Axe | Note | Élevée | Moyenne | Faible | Info | Calcul |
|---|---|---|---|---|---|---|
| Architecture | 66 | 0 | 7 | 6 | 1 | 100 − 28 − 6 |
| Qualité | 52 | 1 | 7 | 10 | 1 | 100 − 10 − 28 − 10 |
| Sécurité | 49 | 3 | 4 | 5 | 3 | 100 − 30 − 16 − 5 |
| Tests | 56 | 1 | 7 | 6 | 1 | 100 − 10 − 28 − 6 |
| Performance | 47 | 2 | 7 | 5 | 1 | 100 − 20 − 28 − 5 |
| Dépendances | 87 | 0 | 2 | 5 | 3 | 100 − 8 − 5 |

## Les cinq constats majeurs

1. **AUD-SEC-19 (Élevée)** — le serveur HTTPS remote est lancé sans plafond de connexions ni délai de lecture des en-têtes.
   Une connexion non authentifiée arrêtée au milieu de la poignée TLS est encore ouverte après 100 s (mesuré sur un
   `HttpsServer` monté comme le bootstrap) : on épuise les descripteurs avant `authenticate()`.
2. **AUD-SEC-20 (Élevée)** — neuf expressions du provider OpenSpec, de forme `(.+?)\s*$`, ont un coût quadratique, et
   aucune borne ne limite la longueur d'une ligne : 80 000 caractères coûtent 19 s. Un fichier piégé dans un workspace
   synchronisé bloque un worker sans réagir à l'interruption ; huit bloquent l'API locale et remote.
3. **AUD-SEC-22 (Élevée)** — l'API locale n'authentifie aucun appelant. Tout autre compte de la machine peut enregistrer
   un répertoire, le synchroniser et écrire dans la base de l'opérateur, alors que cette base est durcie précisément
   contre les autres comptes et qu'aucun ADR n'assume cette ouverture.
4. **AUD-QUA-29 (Élevée)** — le lecteur de deltas OpenSpec ne tient pas compte des blocs de code dans une exigence, à la
   différence du lecteur de spécifications courantes : le même texte donne deux contenus, sans diagnostic, et un test
   épingle l'énoncé tronqué comme attendu.
5. **AUD-ARC-25 (Moyenne)** — la publication est câblée sur OpenSpec dans cinq classes de transport, et un projet ne porte
   aucun provider : la neutralité qu'ADR-0169 promet n'est prouvée qu'au niveau du port.

## Thèmes transverses

1. **Ce que les gates ne lisent pas dérive.** Le dépôt enforce énormément, et c'est précisément à la lisière de ce qui est
   lu que les écarts s'installent : les validateurs shell (copies de travail lues, comptage recopié dix-huit fois), le
   diagramme arc42 et un ADR qui disent le contraire d'une règle exécutable, une règle de code mort qui compte les tests
   comme appelants, un gate des tests sautés qui accepte toute condition d'OS, un cycle de paquets hors de toute règle.
2. **La frontière de confiance s'arrête à l'authentification.** Le modèle de menace est soigné pour un appelant
   authentifié ; il l'est beaucoup moins avant (poignée TLS), à côté (les autres comptes locaux, les permissions du fichier
   d'identités) et dans le contenu lu (longueur de ligne, nombre de termes de recherche, JVM pair par requête).
3. **Les bornes protègent la taille des données, pas le coût de la composition.** Documents, traversées et trames sont
   bornés. Mais un appel d'orchestration refait dix rapports complets, une évaluation de politiques en refait un par
   règle, une lecture de liens fait une requête par lien — et aucun budget M19 ne regarde ces chemins.
4. **La copie qui diverge.** Table « échec → statut HTTP » recopiée cinq fois et déjà divergente, codes de sortie CLI
   différents d'une sous-commande à l'autre, invariants de persistance écrits deux fois, lecteurs OpenSpec qui lisent le
   même texte différemment.

## Sprints

| Sprint | Titre | Constats | Charge (j) |
|---|---|---|---|
| 1 | Les mesures disent vrai | 8 | 2,75 à 10 |
| 2 | Signaler avant de corriger | 5 | 2,75 à 9 |
| 3 | Les Élevées : remote, frontière locale, lecture OpenSpec | 8 | 5 à 16 |
| 4 | Chaîne d'approvisionnement | 6 | 3 à 10 |
| 5 | Le coût des lectures | 5 | 3,5 à 11 |
| 6 | Store SQLite : schéma et portfolio | 5 | 2 à 7 |
| 7 | Plugins et carte : la décision écrite d'abord | 6 | 2,25 à 8 |
| 8 | Code mort et lecteurs OpenSpec | 4 | 3,25 à 10 |
| 9 | Le socle des transports | 5 | 2,75 à 9 |
| 10 | Chantiers de fond | 2 | 4 à 11 |

Enveloppe totale de 31,25 à 101 jours, sans la revue, la CI ni les arbitrages écrits. Détail, critères de sortie et ordre
interne dans [`sprints.md`](sprints.md) ; le plan par urgence est dans [`plan-action.md`](plan-action.md).

**Chemin critique.** Le graphe des dépendances est clairsemé (9 arêtes) ; quatre constats en conditionnent d'autres :
AUD-QUA-27 (le sort des classes mortes), AUD-SEC-20 avec AUD-QUA-29 (les lecteurs OpenSpec à réécrire une fois avant de
les factoriser), AUD-ARC-26 (un constat S qui conditionne un chantier M), AUD-DEP-30 (la ligne Reactor).

## Angles morts

- **Pas de graphe d'appels complet.** Sans indexation, le code atteint par réflexion, par `ServiceLoader` ou par lambda est
  mal couvert ; les références par réflexion n'ont été suivies que par les deux fichiers `META-INF/services`.
- **Comportement à l'exécution non observé** hors des trois mesures citées : la connexion TLS suspendue a été mesurée sur
  un serveur minimal, pas sur le binaire jpackage ; la durée d'une ligne piégée de 1 Mio est extrapolée ; la profondeur
  d'expression compilée dans sqlite-jdbc 3.54.1.0 n'est pas confirmée.
- **Aucune mesure de temps sur le produit** : les coûts de l'axe Performance sont des nombres de requêtes comptés dans le
  code ; un seul plan de requête a été rejoué, avec le SQLite de Python.
- **Survolés** : le couplage interne des 36 paquets de `morpheus-application` au-delà des cycles, le transport MCP serveur
  et les serveurs HTTP (non relus après la campagne précédente), `store-memory`, la logique propre de chaque validateur.
- **Dépendances transitives** non comparées aux avis de sécurité (json-schema-validator, snakeyaml-engine, jackson 2.x tiré
  par le SDK MCP), correspondance SHA ↔ tag des actions GitHub non vérifiée, protections du dépôt invisibles depuis
  l'archive.
- **Windows** : ACL lues, non rejouées ; les dix-neuf conditions d'OS des tests non exécutées hors du build du mainteneur.
