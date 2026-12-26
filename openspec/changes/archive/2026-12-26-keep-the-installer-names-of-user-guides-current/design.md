# Conception : tenir à jour les noms d'installeur des guides utilisateur

**Profil :** complet — un gate de build est ajouté.

## Contexte

- [EXISTANT VÉRIFIÉ] `docs/user/QUICKSTART.md`, §1 : trois noms de fichier en `1.0.0`, titre « MORPHEUS 1.0 ».
- [EXISTANT VÉRIFIÉ] `UserDocumentationSpeaksOfTheInstalledProductTest` parcourt les pages actives de `docs/user/` et exempte
  par leur nom des notes de version datées ; il interdit des mentions, il ne compare aucune version.
- [EXISTANT VÉRIFIÉ] Les noms d'assets d'une release suivent les formes `MORPHEUS-<version>-windows-x64-setup.exe`,
  `morpheus-<version>-windows-x64.zip`, `morpheus-<version>-linux-x64.tar.gz` (README, `VALIDATION_RELEASE_1.2.4.md`).

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `stated-fact-currency` | Un nom d'installeur cité par un guide utilisateur actif DOIT porter la version du POM racine | D1, D2 |

## Composants et frontières

Un test de `morpheus-architecture-tests` ; `docs/user/QUICKSTART.md`. Aucun module de production.

## Modèle de domaine et invariants

Sans objet : aucun code de production.

## Traitements et interactions

Voir la vue d'activité.

## États et transitions

Sans objet.

## Contrats d'interface

Sans objet : aucune surface publique.

## Persistance et intégrité

Sans objet.

## Transactions, concurrence et idempotence

Sans objet.

## Sécurité et isolation

Sans objet : lecture de fichiers du dépôt par le build.

## Gestion des erreurs et reprise

Sans objet.

## Observabilité

Sans objet.

## Performance et stratégie de mesure

Sans objet : lecture d'une vingtaine de pages.

## Compatibilité, migration et retour arrière

Sans effet sur le produit. Chaque montée de version met à jour les pages concernées, comme `INSTALLATION.md` aujourd'hui.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Non applicable : un test et des pages, sans dépendance nouvelle | | | |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : pour un gate, la vue d'activité remplace la séquence | | | |
| Activité ou décision | flowchart (activité) | Comment le gate juge-t-il une page de `docs/user/` ? | Gates et preuves | l'exigence ajoutée | page durable `stated-fact-currency.md` |
| Domaine et ports | classDiagram (UML) | Non applicable | | | |
| États | stateDiagram-v2 (UML) | Non applicable | | | |
| Persistance | erDiagram (entité-relation) | Non applicable | | | |
| Paquets et modules | flowchart (paquets) | Non applicable | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable | | | |
| Déploiement | flowchart (déploiement) | Non applicable | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Comment le gate juge-t-il une page de `docs/user/` ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `stated-fact-currency` › Un nom d'installeur cité par un guide utilisateur actif DOIT porter la version du POM racine

```mermaid
flowchart TD
    p(["Page de docs/user/"]) --> ex{"Guide de mise à niveau ou note de version ?"}
    ex -->|"oui"| skip["Non lue"]
    ex -->|"non"| noms["Relever les noms d'installeur et d'archive"]
    noms --> v{"Chaque nom porte la version du POM ?"}
    v -->|"non"| ko["Échec : page, ligne, version lue"]
    v -->|"oui"| ok["Page conforme"]
    ok --> total{"Au moins un nom relevé sur l'ensemble ?"}
    total -->|"non"| vide["Échec : contrôle à vide"]
    total -->|"oui"| fin(["Passe"])
```

## Décisions

### D1 : le contrôle porte sur les noms de fichier, pas sur toute version en prose
- **Nature** : [DÉCISION]
- **Exigences servies** : l'exigence ajoutée
- **Choix** : motif des trois formes d'asset ; intention : un nom qu'un lecteur va chercher à télécharger doit exister
  (assertion textuelle, Markdown n'offrant pas d'autre prise : skill `enforcement-choice`).
- **Alternatives écartées** : refuser toute version autre que la courante (interdirait les phrases d'histoire, légitimes).
- **Compromis** : un titre comme « MORPHEUS 1.0 » échappe au motif ; il est corrigé à la main dans ce changement.
- **ADR** : non concerné.

### D2 : exemptions par nom de fichier
- **Nature** : [DÉCISION]
- **Exigences servies** : l'exigence ajoutée
- **Choix** : `UPGRADE_*.md` et `release-notes/RELEASE_NOTES_*.md`, relevés datés ; le test vérifie que chaque exemption
  désigne un fichier qui existe, comme le fait le test voisin.
- **Alternatives écartées** : marqueur dans la page (une page pourrait s'exempter elle-même).
- **Compromis** : un nouveau type de relevé daté demandera d'étendre le motif.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| `QUICKSTART.md` nomme 1.0.0 | `docs/user/QUICKSTART.md` | POM racine | corrigé ici |
| `DOCUMENTATION_STATUS.md` dit « Release stable publiée 1.2.0 » et « Maven Wrapper 3.10.0 » | `docs/project/governance/DOCUMENTATION_STATUS.md` | `CONTRIBUTING.md`, `.mvn/wrapper/maven-wrapper.properties` (3.10.3) | hors périmètre, cité en exclusion |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un nom d'installeur … version du POM racine | les quatre | test de `morpheus-architecture-tests`, sur le dépôt et sur des arbres plantés | à écrire |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/stated-fact-currency.md` ; `docs/developer/PRODUCT_VERSION.md` (pages à mettre à jour à
chaque version) ; `docs/user/QUICKSTART.md`.

## Questions ouvertes

Aucune.
