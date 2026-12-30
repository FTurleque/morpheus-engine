# Conception : décrire le code livré dans les pages actives

**Profil :** court, des pages Markdown seulement, sans comportement exécutable ni frontière modifiés.

## Contexte

- [EXISTANT VÉRIFIÉ] `OpenSpecRequirementDeltaReader` consulte le masque des blocs de code pour les exigences, leur fin et
  leurs scénarios. Sur l'exemple « Phantom » de la page, le provider lit le seul delta `ADDED A` et signale la section
  `Notes` par `UNRECOGNIZED_SECTION`. `docs/developer/specifications/openspec-provider-reading.md` le décrit justement.
- [EXISTANT VÉRIFIÉ] Dans `.github/workflows/ci.yml`, Linux lance `validate-m21.sh` ; Windows lance `validate-m28.ps1`,
  ou `mvnw.cmd clean verify` pour une pull request de documentation seule. `validate-m21.ps1` tourne dans la lane nocturne
  (`scripts/README.md`).
- [EXISTANT VÉRIFIÉ] `RemoteApiLaunchOptions` et `TlsKeystorePassword` ne lisent le mot de passe TLS que dans
  `MORPHEUS_SERVER_TLS_PASSWORD`.
- Motivation : voir `proposal.md`, section Why.

## Exigences couvertes

Sans objet : aucune exigence ne change (`skip_specs: true`). Les pages sont rendues conformes à `openspec-provider-reading`, `public-surface-convergence` et à l'ADR-0105, inchangés.

## Composants et frontières

Sans objet : aucune frontière ne bouge.

## Modèle de domaine et invariants

Sans objet : aucun type de production ne change.

## Traitements et interactions

Sans objet : aucun traitement ne change.

## États et transitions

Sans objet : aucun cycle de vie.

## Contrats d'interface

Sans objet : aucune surface publique ne change.

## Persistance et intégrité

Sans objet : aucune donnée persistée.

## Transactions, concurrence et idempotence

Sans objet : aucun traitement concurrent.

## Sécurité et isolation

Sans objet : lecture de fichiers suivis du dépôt, sans donnée externe.

## Gestion des erreurs et reprise

Sans objet : aucun refus ne change.

## Observabilité

Sans objet : aucun journal ni compteur du produit.

## Performance et stratégie de mesure

Sans objet : aucun traitement ne change.

## Compatibilité, migration et retour arrière

Sans objet : des pages se reviennent par un `git revert`.

## Diagrammes

Sans objet : profil court, aucun comportement exécutable ni aucune frontière ne change.

## Décisions

### D1 : corriger sur place, et renvoyer quand une source existe

- **Nature** : [PROPOSITION]
- **Exigences servies** : aucune exigence modifiée
- **Choix** : une phrase fausse est corrigée dans sa page. Une énumération qui a déjà une source machine est remplacée par un renvoi : les champs du statut distant vont au schéma de `docs/developer/reference/openapi/morpheus-v1-remote-m26.yaml`.
- **Alternatives écartées** : recopier les champs manquants (la liste vieillirait encore) ; un gate par phrase (aucune source comparable pour de la prose).
- **Compromis** : le lecteur ouvre l'OpenAPI pour la liste complète ; la prose reste gardée par la revue.
- **ADR** : non concerné.

### D2 : garder les écarts encore vrais du provider

- **Nature** : [PROPOSITION]
- **Exigences servies** : aucune exigence modifiée
- **Choix** : la section « Écarts connus » conserve le préfixe littéral `## `, le contenu de `RENAMED` et l'en-tête qui suit un bloc jamais fermé.
- **Alternatives écartées** : supprimer la section (cacherait des limites réelles).
- **Compromis** : aucun.
- **ADR** : non concerné.

### D3 : ne nommer que la CLI dans `PRODUCTION_INTEGRITY.md`

- **Nature** : [PROPOSITION]
- **Exigences servies** : aucune exigence modifiée
- **Choix** : la recherche de mise à jour est décrite comme un appel explicite de la CLI. C'est vrai avant et après le retrait de l'outil MCP.
- **Alternatives écartées** : attendre le lot qui retire l'outil (la page resterait fausse).
- **Compromis** : la même page peut être touchée par `remove-the-update-stub-from-the-mcp-catalogue` : relire à l'intégration.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Le « faux positif assumé » n'existe plus (AUD-DOC-02) | `OPENSPEC_PROVIDER.md`, tableau, « Écarts connus », « Tests » | `OpenSpecRequirementDeltaReader` | corrigé ici |
| « même gate exact-head sur Windows et Ubuntu » (AUD-DOC-03) | `BUILD_AND_TEST.md` ; `CONTRIBUTING.md` ; `docs/developer/README.md` ; `REMOTE_SERVER_PLATFORM.md` | `ci.yml` | corrigé ici |
| « Aucune garde ne vérifie encore la colonne `cli` » ; `server.identity.migrate-legacy` omise (AUD-DOC-04) | `PUBLIC_SURFACES.md` | test de convergence ; `contracts/public-surfaces.tsv` | corrigé ici |
| Mot de passe TLS « environnement/propriété » ; liste de champs incomplète (AUD-DOC-05) | `REMOTE_SERVER_PLATFORM.md` | ADR-0105 ; OpenAPI M26 | corrigé ici |
| Dates de la clé NVD, « supporté en 1.2.1 », `MAX_FILTERS`, rubrique « Invariants structurants » (AUD-DOC-10) | pages citées dans la proposition | registre des risques ; `QueryBudgets` ; `README.md` | corrigé ici |
| Suivi RT-13 périmé (AUD-DOC-10) | `DOCUMENTATION_STATUS.md` | `pom.xml` | porté par `settle-the-vulnerability-feed-sources` |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| aucune modifiée | les liens et les ancres des pages résolvent | `RepositoryDocumentationCoherenceTest` | existant |
| aucune modifiée | chaque affirmation corrigée se lit dans sa source | relecture phrase par phrase, source notée dans la tâche | à faire |
| `public-surface-convergence`, inchangée | la colonne `cli` reste comparée | `PublicSurfaceManifestCoversEveryServedCliCommandTest` | existant |

## Documentation durable et diagrammes à mettre à jour

Les pages nommées dans la proposition. Aucun diagramme n'est touché.

## Questions ouvertes

Aucune.
