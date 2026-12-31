# Tâches : décrire le code livré dans les pages actives

## Précisions de réalisation

- 3.3 adapte `RemoteServerArchitectureTest#leavingTheNonExpiringIdentityFormatStaysExplicitAndNeverRotatesTokens`, qui exige « reste supporté en 1.2.1 » : l'assertion suit la nouvelle phrase, sans perdre ce qu'elle protège.
- Garder les phrases que les tests de cohérence épinglent.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Provider OpenSpec et CI

- [x] 1.1 Dans `docs/developer/OPENSPEC_PROVIDER.md`, retirer la ligne « Phantom » du tableau, le paragraphe du faux positif, les trois premiers écarts connus et la mention de la section « Tests » ; garder les écarts de D2 — exigence : aucune modifiée ; constat AUD-DOC-02 ; vérification : chaque phrase restante relue contre `OpenSpecRequirementDeltaReader`, `OpenSpecRequirementDeltaReaderTest` exécuté et vert
- [x] 1.2 Dans `docs/developer/BUILD_AND_TEST.md` et `CONTRIBUTING.md`, dire quel validateur chaque plateforme exécute, et garder la commande Windows de M21 comme commande locale ou nocturne — exigence : aucune modifiée ; constat AUD-DOC-03 ; vérification : relecture contre `.github/workflows/ci.yml` et arc42 §11.3
- [x] 1.3 Préciser la même chose dans `docs/developer/README.md` et la section des gates de `docs/developer/REMOTE_SERVER_PLATFORM.md` — exigence : aucune modifiée ; constat AUD-DOC-03 ; vérification : une recherche de « M21 » dans les pages actives ne rend plus d'affirmation sur Windows que `ci.yml` contredit

## 2. Surfaces et serveur distant

- [x] 2.1 Dans `docs/developer/reference/PUBLIC_SURFACES.md`, nommer `PublicSurfaceManifestCoversEveryServedCliCommandTest` et ajouter `server.identity.migrate-legacy` à la liste M26 — exigence : aucune modifiée ; constat AUD-DOC-04 ; vérification : liste comparée aux lignes `server.` de `contracts/public-surfaces.tsv`
- [x] 2.2 Dans `docs/developer/REMOTE_SERVER_PLATFORM.md`, écrire que le mot de passe TLS vient de `MORPHEUS_SERVER_TLS_PASSWORD` seulement, et remplacer la liste des champs du statut par un renvoi au schéma OpenAPI — exigence : aucune modifiée ; constat AUD-DOC-05 ; vérification : relecture contre `RemoteApiLaunchOptions` et `docs/developer/reference/openapi/morpheus-v1-remote-m26.yaml` ; les tests d'architecture M26 qui lisent cette page restent verts

## 3. Mentions périmées

- [x] 3.1 Aligner la note sur la clé NVD de `docs/developer/COLD_START_RECOVERY.md` sur le registre des risques — exigence : aucune modifiée ; constat AUD-DOC-10 ; vérification : relecture contre `docs/architecture/risks/register.md` ; `DependencyCheckWorkflowContractTest` vert — constaté : la clé et les deux sources sont alignées par `settle-the-vulnerability-feed-sources` ; ce changement corrige les événements qui rafraîchissent la base et ceux qui lancent l’alerte
- [x] 3.2 Remplacer le renvoi à « Invariants structurants » par la rubrique « Ce que MORPHEUS ne confond jamais » du README, dans toute page active qui le porte — exigence : aucune modifiée ; constat AUD-DOC-10 ; vérification : aucune page active ne cite plus l'ancien titre, et le nouveau existe dans `README.md`
- [x] 3.3 Dans `docs/user/TEAM_REMOTE_SERVER.md`, dire que l'ancien format reste supporté sans nommer une version passée, et retirer l'identifiant interne de dette — exigence : aucune modifiée ; constat AUD-DOC-10 ; vérification : `UserDocumentationSpeaksOfTheInstalledProductTest` vert
- [x] 3.4 Corriger `docs/developer/PRODUCTION_INTEGRITY.md` (CLI seule, D3) et `docs/developer/QUERY_PLATFORM.md` (`MAX_PREDICATES`) — exigence : aucune modifiée ; constat AUD-DOC-10 ; vérification : relecture contre `contracts/public-surfaces.tsv` et `QueryBudgets` — constaté : la première moitié (CLI seule) est déjà en place

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate describe-the-delivered-code-in-active-pages --strict` — vérification : valide, aucun avertissement
- [x] 4.2 Lancer `./mvnw test -pl morpheus-architecture-tests -Dgroups=coherence` — vérification : 0 échec, avec le décompte — 30/12/2026, avec `-am` : 346 tests, 0 échec, 0 sauté
- [x] 4.5 Aucun code de production ne change : lancer `OpenSpecRequirementDeltaReaderTest`, `RemoteWriteResponseBoundDocumentationTest`, `UserDocumentationSpeaksOfTheInstalledProductTest` et les gates `*ArchitectureTest`, `*ContractTest`, `*Coherence*Test`, `Repository*Test`, `Governance*Test` par `./mvnw test -pl morpheus-architecture-tests -am -Dtest=…`, le JAR de `morpheus-provider-reference` étant construit avant ; la suite complète revient à la campagne — vérification : `BUILD SUCCESS` le 30/12/2026 sur l’arbre de ce changement, 1147 tests dont 995 du module d’architecture, 0 échec, 0 sauté

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Le suivi RT-13 se clôt avec `settle-the-vulnerability-feed-sources`.
