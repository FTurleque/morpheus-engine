---
id: GEN-0089
title: "Garder l'intégrité du produit et faire converger ses surfaces publiques"
domain: general
rules: false
---

# Garder l'intégrité du produit et faire converger ses surfaces publiques

## Context

MORPHEUS est un produit publié, avec trois adaptateurs publics (CLI, MCP STDIO, HTTP) et une chaîne de livraison
Windows et Linux. Son risque principal est la divergence silencieuse : une version différente selon le transport, une
capacité servie mais non déclarée, une qualité non mesurée, une release invérifiable, une recherche de mise à jour qui
devient une mutation automatique.

### Critères de décision

1. Une divergence fait échouer le build avant la publication. Ce critère prime.
2. Le produit reste local-first : aucune dépendance réseau cachée.
3. Une preuve n'est jamais présentée pour plus qu'elle n'est (un checksum n'est pas une signature).

### Alternatives

Étudiées à l'époque :

- **Déduire le contrat public de la documentation** — un texte humain n'est pas un contrat machine fiable.
- **Imposer les mêmes commandes, routes et outils partout** — la parité porte sur l'intention et la sémantique, pas sur
  la forme du transport.
- **Dériver les chemins de la CLI des `case` des sous-commandes** — ils mêlent commandes, actions et noms d'option.
  **Prendre l'aide pour source** — elle peut omettre une commande servie. **Tenir la liste dans le seul test** — c'est
  une seconde liste qui peut mentir.
- **Chercher les mises à jour au démarrage, ou les appliquer** — la première option cache une dépendance réseau, la
  seconde modifie le programme sans autorisation explicite.
- **Accepter un manifeste de mise à jour en `http:`** — aucune intégrité de transport pour un SHA-256 et une attestation
  qu'il faut pouvoir croire. L'admettre sur la boucle locale n'a pas de besoin : les essais passent par `file:`.

### Détail des comparaisons du manifeste

- Colonne `http` : les exclusions motivées sont les routes du seul serveur distant et les sondes d'exploitation.
- Colonne `mcp` : chaque outil servi figure dans une seule ligne.
- Colonne `cli` : un chemin est la suite de mots avant la première option (`version`, `portfolio list`,
  `policy pack create`). Les exclusions sont les points d'entrée du processus (`help`, `paths`, lanceurs `api` et `mcp`)
  et les formes dont une autre ligne porte la capacité ; une exclusion pour un chemin non déclaré ou déjà nommé est
  refusée. L'aide documente chaque chemin, hors ceux qui mènent à elle (`help`, `reason help`).
- Une action ajoutée au seul `switch` d'une sous-commande est inatteignable tant que son chemin n'est pas déclaré.

### Détail des preuves de livraison

- Le comptage des exécutions suit `.claude/rules/testing.md` ; les seuils et leurs deux échelles sont décrits dans [les budgets de qualité](../../developer/QUALITY_BUDGETS.md).
- `ProductMetadata.version()` rend la version empaquetée, sinon la propriété `morpheus.project.version`, sinon le
  marqueur `development`.
- La provenance contient au moins version, commit, référence source et environnement de build. Une signature n'est
  exigée que si une identité de signature réelle est configurée. `failBuildOnCVSS` vaut 7.0 dans le POM racine.
- La découverte de mise à jour valide version, canal, URI d'artefact et SHA-256, puis compare la version cible à la
  version courante. L'artefact d'un manifeste `file:` est en `file:` ou `https:`, jamais dans un autre schéma. Ce
  manifeste sert aux tests, à la qualification packagée et aux diagnostics.

## Decision

**Statut : acceptée (2026-07-27).** Responsable : mainteneur du dépôt.

Version, surfaces et seuils ont chacun une source unique, que le build compare au produit : une divergence échoue avant
la publication.

1. **Tests** : seuils de `config/m21-quality-ratchets.properties` seul ; exécutions déclarées et générées, chacune sous
   sa clé, écrites par `validate-m21.*` et `validate-d2.*` dans `validation-summary.txt` ; pas
   d'`allowZeroInvocations = true`.
2. **Version** : `ProductMetadata.version()` seule ; CLI, MCP et HTTP y délèguent.
3. **Manifeste** : `contracts/public-surfaces.tsv`, seul contrat des capacités (READ / WRITE) ; une absence est un
   sentinelle, qui ne cache rien de servi. Chaque colonne est comparée dans les deux sens (`http` :
   `MorpheusHttpRouteTable` et OpenAPI ; `mcp` : outils servis ; `cli` : `CliCommandPaths`) ; une surface servie a
   exactement une ligne, ou une exclusion motivée.
4. **CLI** : `MorpheusMain.run` refuse un chemin non déclaré et laisse à sa commande un chemin interrompu
   (`portfolio`, `policy pack`) ; l'aide documente chaque chemin.
5. **Approvisionnement** : SBOM CycloneDX, SHA-256 et provenance par release ; checksum jamais dit signature, signature
   jamais simulée. Actions par SHA de 40 caractères ; OWASP au `failBuildOnCVSS` ; CodeQL `security-extended` ;
   `NVD_API_KEY` par `-DnvdApiKeyEnvironmentVariable=NVD_API_KEY`, aucun secret sur `pull_request`.
6. **Mise à jour** : lecture seule, sur demande, URI fournie ; rien n'est téléchargé, installé ni remplacé. Refus avant
   réseau de `http:` (« insecure update manifest scheme ») et de tout schéma hors `file:` / `https:` (« unsupported
   update manifest scheme »). Un manifeste `https:` exige `artifactUri` et `attestationUri` en `https:`
   (`UpdateManifest.requireRemoteDiscoveryContract`) ; `file:` en dispense.

Périmètre : adaptateurs publics, CI, release. Hors périmètre : toolchain (ADR-0133), options de la CLI (ADR-0186).

## Do's and Don'ts

### Do

- Comparer le compte déclaré à `testsMinimum` et le compte généré à `generatedTestsMinimum`, chacun nommé dans son
  refus.
- Passer le flux de chaque `@TestFactory` par `GeneratedCases.nonEmpty`.
- Déclarer dans le même changement la ligne du manifeste, l'opération OpenAPI ou le chemin `CliCommandPaths` d'une
  surface qui bouge.
- Écrire un sentinelle explicite pour toute absence sur un transport.
- Réserver `NVD_API_KEY` aux événements de confiance.

### Don't

- Ne pas recopier un seuil hors de sa source, ni comparer un compte à l'autre clé ou à leur somme.
- Ne pas coder une version produit dans un adaptateur.
- Ne pas laisser une case vide dans le manifeste, ni redéfinir une capacité dans la documentation.
- Ne pas utiliser de tag mutable `uses: <action>@v…`.
- Ne pas passer `-DnvdApiKey=${NVD_API_KEY}` en ligne de commande.
- Ne pas accéder au réseau au démarrage pour chercher une mise à jour.

## Consequences

### Positive

- Un seul contrat machine identifie les capacités, comparé à ce que chaque transport sert.
- La version ne diverge pas entre CLI, MCP et HTTP.
- Une release se vérifie par son SBOM, ses checksums et sa provenance.
- Retirer une option de la CLI se lit sous la clé des exécutions générées, pas comme une suppression de tests.

### Negative

- La CI est plus longue : deux systèmes et JaCoCo.
- Le manifeste se maintient à chaque évolution publique.
- Une source de mise à jour servie seulement en `http:` est inutilisable.

### Risks

- La garde de la CLI s'arrête aux chemins : une option renommée, une intention ou une note fausse, une commande qui
  échoue autrement que par « inconnue » lui échappent. L'aide et son test tiennent les options.
- Une baisse injustifiée de `generatedTestsMinimum` ressemble à une baisse justifiée : le lot doit la dire.
- Un seuil de couverture n'affirme pas une couverture suffisante de chaque domaine.
- Une politique de signature exige une identité cryptographique réelle, et peut demander un autre ADR.

### Réversibilité

Chaque contrôle se retire séparément dans le code. Le manifeste et les sentinelles sont lus par plusieurs gates :
changer leur format coûte la réécriture de ces tests. Rien n'est persisté chez l'utilisateur.

## Compliance and Enforcement

### Automated Enforcement

Dans `morpheus-architecture-tests`, sauf mention contraire :

- `ProductionIntegrityContractTest` : version à source unique, manifeste explicite, aucune découverte de mise à jour au
  démarrage.
- `PublicHttpRouteConvergenceTest`, `PublicSurfaceManifestCoversEveryServedToolTest`,
  `PublicSurfaceManifestCoversEveryServedCliCommandTest` : colonnes `http`, `mcp` et `cli`.
- `CliCommandPathsTest` (`morpheus-cli`) : chemin déclaré routé et documenté, chemin non déclaré refusé.
- `TestFactoryAssertsItsSourceTest` : fabriques non vides, aucun `allowZeroInvocations = true`.
- `CoverageScaleSeparationTest`, `D2RepositoryHardeningArchitectureTest` : clés lues par les validateurs,
  `failBuildOnCVSS` épinglé, CodeQL (`.github/workflows/codeql.yml`), chemin `pull_request` sans mise à jour de
  confiance.
- `RepositoryTextHygieneContractTest#everyWorkflowActionIsPinnedByACommitSha`, `DependencyCheckWorkflowContractTest` :
  actions épinglées, `NVD_API_KEY` par variable d'environnement.
- `ProductIntegrityTest` (`morpheus-application`) et `UpdateTrustBoundaryContractTest` : schémas refusés avant tout
  accès, contrat distant, découverte qui n'affirme pas une vérification d'éditeur.
- `scripts/validate-m21.*` et `scripts/validate-d2.*` : chaque compte comparé à sa clé.

### Manual Enforcement

- La revue vérifie l'intention et les notes d'une ligne du manifeste, la justification d'une baisse de
  `generatedTestsMinimum` et l'absence de signature simulée.

## References

- Changement OpenSpec : [compare-the-cli-with-the-convergence-manifest](../../../openspec/changes/archive/2026-10-21-compare-the-cli-with-the-convergence-manifest/proposal.md)
  (point 4).
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [preuve du jalon M21](../../project/validation/VALIDATION_M21.md),
  [intégrité du produit côté utilisateur](../../user/PRODUCT_INTEGRITY.md) ; ADR-0185 (release), ADR-0189 (local-first).
- Remplace : aucun · Remplacé par : —
