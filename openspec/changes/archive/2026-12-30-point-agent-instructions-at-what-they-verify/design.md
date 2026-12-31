# Conception : faire pointer les consignes d'agent sur ce qu'elles vérifient

**Profil :** complet, un gate de build est étendu.

## Contexte

- [EXISTANT VÉRIFIÉ] `.claude/commands/security-audit.md` annonce que ses chaînes sont toutes « assertées textuellement dans
  les sources ». Plusieurs ne sont lues par aucun test d'architecture (`PKCS12`, `VACUUM INTO`,
  `requires explicit remote mode`).
- [EXISTANT VÉRIFIÉ] `RemoteIdentityDecompositionContractTest` tient déjà une partie des chaînes d'identité dans leurs
  collaborateurs actuels ; la commande n'a pas suivi cette extraction.
- [EXISTANT VÉRIFIÉ] `GovernanceSurfaceCoherenceTest` déclare la liste des pages de gouvernance IA et refuse une surface
  absente. Il ne lit ni les numéros d'ADR ni la table d'audit.
- [EXISTANT VÉRIFIÉ] `.claude/rules/testing.md` donne déjà la bonne commande pour l'échelle agrégée.
- Motivation : voir `proposal.md`, section Why.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `stated-fact-currency` | Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur | D2, D3 |
| `stated-fact-currency` | Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier | D1 |

## Composants et frontières

Des pages sous `.claude/` et `.github/`, et des tests de `morpheus-architecture-tests`. `MarkdownTables` lit les tables d'une page pour les deux contrôles. Aucun module de production ne change. Voir la vue de composants.

## Modèle de domaine et invariants

Sans objet : aucun type de production ne change.

## Traitements et interactions

Le contrôle lit les pages déclarées, relève les numéros d'ADR et les lignes de la table d'audit, puis les confronte au registre et aux sources de production. Voir la vue d'activité.

## États et transitions

Sans objet : aucun cycle de vie.

## Contrats d'interface

Sans objet : aucune surface publique ne change.

## Persistance et intégrité

Sans objet : aucune donnée persistée.

## Transactions, concurrence et idempotence

Sans objet : aucun traitement concurrent.

## Sécurité et isolation

Aucun contrôle de sécurité n'est retiré ni affaibli. Un audit qui donne de faux échecs est lui-même un risque : il masque un échec réel.

## Gestion des erreurs et reprise

Chaque refus nomme la page, la ligne et la valeur. Toutes les divergences sont rendues en une fois.

## Observabilité

Sans objet : aucun journal ni compteur du produit.

## Performance et stratégie de mesure

Sans objet : lecture de quelques dizaines de pages et des fichiers nommés par la table.

## Compatibilité, migration et retour arrière

Sans effet sur le produit. Le retour arrière rend les anciennes pages et retire les méthodes de test.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quelle consigne est confrontée à quelle source ? | Gates et preuves | `stated-fact-currency` › Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur ; `stated-fact-currency` › Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier | `docs/developer/specifications/stated-fact-currency.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : pour un gate, la vue d'activité remplace la séquence | — | — | — |
| Activité ou décision | flowchart (activité, adaptation UML) | Quand une consigne est-elle refusée ? | Gates et preuves | `stated-fact-currency` › Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur ; `stated-fact-currency` › Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier | `docs/developer/specifications/stated-fact-currency.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type de production ne change | — | — | — |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie | — | — | — |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune donnée persistée | — | — | — |
| Paquets et modules | flowchart (paquets, adaptation UML) | Non applicable : aucune dépendance entre modules ni paquets ne change | — | — | — |
| Cas d'utilisation | flowchart (cas d'utilisation, adaptation UML) | Non applicable : aucune commande, aucun outil, aucune route n'est ajouté | — | — | — |
| Déploiement | flowchart (déploiement, adaptation UML) | Non applicable : aucun processus ni installeur ne change | — | — | — |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | — | — | — |

### Quelle consigne est confrontée à quelle source ?

Type : flowchart (composants, adaptation UML) · Portée : existant (plein) et cible (pointillé) · Exigences : `stated-fact-currency` › Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur ; `stated-fact-currency` › Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier

```mermaid
flowchart LR
    subgraph ia["Pages de gouvernance IA"]
        regles["Règles, commandes, agents, skills"]
        audit["commands/security-audit.md"]
    end
    subgraph gates["Gates et preuves"]
        g["GovernanceSurfaceCoherenceTest"]
        s["SecurityAuditCommandAnchorsTest (à écrire)"]
    end
    subgraph src["Sources"]
        pom["pom.xml et ratchets"]
        adr["docs/architecture/adr"]
        code["src/main des modules"]
    end
    g -->|"versions et cliquets"| regles
    g --> pom
    g -.->|"numéros d'ADR"| regles
    g -.-> adr
    s -.->|"table des chaînes"| audit
    s -.-> code
```

Les pages et leur déclaration restent celles du test existant. Seule la table d'audit demande un lecteur propre.

### Quand une consigne est-elle refusée ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `stated-fact-currency` › Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur ; `stated-fact-currency` › Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier

```mermaid
flowchart TD
    a(["Page de gouvernance IA"]) --> b{"Que lit-on ?"}
    b -->|"numéro d'ADR"| c{"Au registre en vigueur ?"}
    c -->|"oui"| ok["Conforme"]
    c -->|"non"| d["Échec : page, ligne, numéro, archivé ou inconnu"]
    b -->|"ligne d'une table d'audit"| m{"Fichier, attente, chaîne ?"}
    m -->|"non"| n["Échec : ligne mal formée"]
    m -->|"oui"| e{"Un seul fichier de ce nom ?"}
    e -->|"non"| f["Échec : fichier absent ou ambigu"]
    e -->|"oui"| h{"Chaîne présente ?"}
    h -->|"oui, et attendue"| ok
    h -->|"non, et interdite"| ok
    h -->|"autre cas"| i["Échec : ligne, fichier, chaîne"]
    ok --> j{"Au moins une valeur de chaque sorte,<br/>une table par section auditée ?"}
    j -->|"non"| k["Échec : contrôle à vide"]
    j -->|"oui"| l(["Passe"])
```

Le fichier est cherché avant la chaîne : sans cela, une chaîne interdite passerait à vide le jour où son fichier disparaît.

## Décisions

### D1 : une table que le build relit

- **Nature** : [PROPOSITION]
- **Exigences servies** : Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier
- **Choix** : la commande écrit une ligne par chaîne : fichier, attendue ou interdite, chaîne, dans une table par section. Toute table de la commande a cette forme : une ligne ou un bloc d'une autre forme est refusé, pas sauté, et une section de 1 à 5 sans table est refusée. `SecurityAuditCommandAnchorsTest` lit ces tables dans la commande et les confronte aux sources de production. C'est une assertion textuelle, car la cible est une page Markdown et des littéraux ; intention : un échec de l'audit désigne un vrai écart.
- **Alternatives écartées** : corriger les noms à la main sans contrôle (la prochaine extraction refait le défaut) ; remplacer les chaînes par la liste des tests à lancer (plusieurs chaînes ne sont tenues par aucun test).
- **Compromis** : déplacer une chaîne surveillée impose de toucher la commande ; les contrôles sur les workflows et les commandes `grep` de la page restent hors de la table.
- **ADR** : non concerné.

### D2 : les numéros d'ADR dans le test existant

- **Nature** : [PROPOSITION]
- **Exigences servies** : Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur
- **Choix** : une méthode de plus dans `GovernanceSurfaceCoherenceTest`, qui possède déjà la liste des pages. Les cellules d'une colonne « ADR » sont lues, car c'est là qu'étaient les cinq numéros périmés. Les préfixes admis viennent des noms de fichier du registre et de l'archive, donc `CVE-2026-…` n'est pas un ADR ; un préfixe qui n'est pas celui de l'ADR est refusé. L'exemple de lien au libellé trompeur de `.claude/rules/documentation.md` est réécrit sans numéro réel.
- **Alternatives écartées** : étendre `AdrSourceCitationTest` (il lit les ADR, pas les pages IA) ; admettre un ADR archivé marqué (aucune page n'en a besoin).
- **Compromis** : une page qui voudrait citer un ADR archivé devra donner son chemin sous `docs/project/history/adr/`.
- **ADR** : non concerné.

### D3 : lire la mesure agrégée plutôt que rejouer son gate

- **Nature** : [PROPOSITION]
- **Exigences servies** : aucune : correction de consigne
- **Choix** : `/governance` et `coverage-ratchet` demandent un `./mvnw clean verify`, puis la lecture de `m21-aggregate-coverage-summary.txt`.
- **Alternatives écartées** : `./mvnw verify -pl morpheus-coverage-report` seul (le gate a besoin des rapports de tout le réacteur).
- **Compromis** : la vérification prend la durée d'un build complet.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| `PKCS12`, `TLSv1.3`, `TLSv1.2` attendus dans `MorpheusRemoteHttpServer` | `security-audit.md` | `MorpheusRemoteHttpServerBootstrap` | corrigé ici |
| `X-Frame-Options`, `Content-Security-Policy` | idem | `MorpheusRemoteResponseWriter` | corrigé ici |
| `PLUGIN_SHA256_REQUIRED` ; `String upstreamMethod = …` | idem | `MorpheusRemoteProxyTargetResolver` ; `MorpheusRemoteProxyTransport` | corrigé ici |
| `MessageDigest.isEqual`, `SecureRandom`, `TOKEN_BYTES = 32` attendus dans `MorpheusRemoteIdentityFile` | idem | `RemoteIdentityCredentialService` | corrigé ici |
| `MAX_AUDIT_RECORDS = 512` ; `FileChannel`, `FileLock` | idem | `RemoteIdentityAudit` ; `RemoteIdentityFileStore` | corrigé ici |
| Deux chaînes attendues de `MorpheusHttpServer` : le refus « provider-plugin probe is remote-only » et la garde loopback | idem, sections 2 et 4 | `MorpheusProviderPluginHttpRoutes` ; `MorpheusLocalHttpServerBootstrap` | corrigé ici ; absent du constat d'audit |
| « Tous sont assertés textuellement » | en-tête de la commande | aucun test d'architecture ne lit plusieurs de ces chaînes | phrase corrigée ; vraie pour la table une fois le contrôle livré |
| ADR 0062, 0018, 0027, 0061, 0017 | `.claude/rules/build.md` | en vigueur : ADR-0179 (MCP), ADR-0182 (persistance), ADR-0185 (distribution), ADR-0133 (Java et Maven) | corrigé ici |
| La même garde loopback attribuée à `MorpheusHttpServer` | `.claude/rules/security.md`, `.claude/agents/security-reviewer.md` | `MorpheusLocalHttpServerBootstrap` | corrigé ici ; absent du constat d'audit |
| `sha256` attendu de `MorpheusRemoteIdentityFile` | `security-audit.md` | la façade n'en a que des délégations ; l'empreinte est calculée par `RemoteIdentityCredentialService` | corrigé ici |
| Les interdits du proxy et du jeton ne visaient que les façades | `security-audit.md` | les en-têtes, l'appel amont et le format du fichier sont dans `MorpheusRemoteResponseWriter`, `MorpheusRemoteProxyTransport`, `RemoteIdentityCodec` et `RemoteIdentityCredentialService` | lignes ajoutées, celles des façades gardées |
| JSON sans ADR | `.claude/rules/build.md` | ADR-0123, point 8, fixe Jackson 3 | corrigé ici |
| R5 dite « tenue par la revue » pour `security-audit.md` | `docs/developer/specifications/provider-plugin-pinned-entry.md` | `SecurityAuditCommandAnchorsTest` tient les deux messages de la commande | corrigé ici |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur | Les pages de la révision courante citent des ADR en vigueur | `GovernanceSurfaceCoherenceTest`, méthode nouvelle, sur le dépôt | écrite |
| Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur | ADR archivé, numéro inconnu, nombre ordinaire, aucun numéro | même classe, arbres plantés | écrite |
| Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier | Les attentes de la révision courante sont vraies | `SecurityAuditCommandAnchorsTest`, sur le dépôt | écrite |
| Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier | chaîne déplacée, chaîne interdite, fichier disparu, table retirée | même classe, arbres plantés | écrite |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/stated-fact-currency.md` (objet, deux exigences, deux vues, traçabilité) ; `provider-plugin-pinned-entry.md` (preuve de R5) ; `.github/AI_GOVERNANCE.md` ; `.claude/commands/security-audit.md`, `governance.md` et `validate.md` ; `.claude/skills/coverage-ratchet/SKILL.md` ; `.claude/rules/build.md`, `documentation.md`, `security.md` et `adr.md` ; `.claude/agents/security-reviewer.md`.

## Questions ouvertes

Aucune.
