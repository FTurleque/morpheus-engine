# Conception : séparer les ébauches de cadrage de la référence du modèle

**Profil :** court, deux pages et des renvois, sans comportement exécutable ni frontière modifiés.

## Contexte

- [EXISTANT VÉRIFIÉ] `docs/developer/reference/README.md` range les ébauches sous « Contrats de ports » et « Modèle de
  domaine », sans qualification. `docs/developer/README.md`, `docs/developer/ARCHITECTURE.md` et
  `docs/architecture/arc42/08-concepts-transverses.md` y renvoient de la même façon.
- [EXISTANT VÉRIFIÉ] `SpecificationProvider` déclare `id`, `version`, `remote` et `probe`, qui rend un
  `ProviderProbeResult` ; la lecture passe par `SpecificationContentReader`. L'ébauche décrit `discover` et un instantané de
  provider.
- [EXISTANT VÉRIFIÉ] La persistance se partage entre plusieurs ports : `SpecificationKnowledgeStore`,
  `SnapshotBusinessContentStore`, `VersionedRequirementStore`, `TraceabilityStore`, `SyncStateStore`,
  `EntityIdentityStore`, `PortfolioStore`, `PolicyPackStore`, `SavedViewStore` et d'autres. L'ébauche n'en décrit qu'un.
- [EXISTANT VÉRIFIÉ] `docs/project/README.md` classe `ECOSYSTEME.md` « actif », et `docs/architecture/arc42/03-contexte-perimetre.md` le
  cite parmi ses sources actives ; la page porte la même notice historique que les ébauches.

## Exigences couvertes

Sans objet : aucune exigence ne change (`skip_specs: true`).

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

### D1 : laisser les ébauches à leur place et qualifier les renvois

- **Nature** : [PROPOSITION]
- **Exigences servies** : aucune exigence modifiée
- **Choix** : chaque index les cite sous un intitulé « Cadrage C0 (historique) ».
- **Alternatives écartées** : les déplacer sous `docs/project/` : leurs chemins sont cités par le cahier des charges, par arc42 et par des relevés datés, et `openspec/config.yaml` nomme le dossier ; le gain se limite au rangement.
- **Compromis** : deux natures de pages cohabitent dans `docs/developer/reference/` ; l'intitulé et le nom `CURRENT_…` les distinguent.
- **ADR** : non concerné.

### D2 : écrire une référence courte faite de liens

- **Nature** : [PROPOSITION]
- **Exigences servies** : aucune exigence modifiée
- **Choix** : `docs/developer/reference/domain/CURRENT_MODEL.md` donne, par paquet du domaine, le rôle de chaque type principal ; `docs/developer/reference/contracts/CURRENT_PORTS.md` donne, par port, son rôle, ses implémentations et l'ADR qui le tient. Chaque nom est un lien vers son fichier source : `RepositoryDocumentationCoherenceTest` refuse le lien si le type disparaît. Les attributs et signatures restent dans la Javadoc.
- **Alternatives écartées** : recopier les attributs (la copie vieillirait) ; engendrer la page depuis le code (outil à maintenir par une seule personne) ; un gate dédié (le contrôle des liens suffit).
- **Compromis** : un type ajouté et non décrit n'est pas signalé.
- **ADR** : non concerné.

### D3 : s'appuyer sur la vue de classes d'arc42

- **Nature** : [PROPOSITION]
- **Exigences servies** : aucune exigence modifiée
- **Choix** : la page du modèle renvoie à arc42 §8.1 pour les relations et à l'ADR-0119 pour le cycle de vie d'un changement.
- **Alternatives écartées** : dessiner un second diagramme de classes (vue concurrente).
- **Compromis** : le lecteur suit un lien de plus.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Types décrits et absents du code (AUD-DOC-09) | les quatre ébauches | `morpheus-domain`, `morpheus-application` | référence réelle écrite ici, ébauches qualifiées |
| `ECOSYSTEME.md` classé « actif » (AUD-DOC-09) | `docs/project/README.md` | notice de la page | classé « daté » |
| `ECOSYSTEME.md` cité comme source active | `docs/architecture/arc42/03-contexte-perimetre.md` | même notice | mention qualifiée ; absente du constat d'audit |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| aucune modifiée | chaque type et chaque port cité existe | `RepositoryDocumentationCoherenceTest`, par les liens | existant |
| aucune modifiée | les listes de ports et de types principaux sont complètes au jour de l'écriture | comparaison avec les interfaces publiques de `morpheus-application` et les paquets de `morpheus-domain` | à faire |
| aucune modifiée | aucune page active ne présente une ébauche comme la référence | recherche des quatre chemins hors `docs/project/` et de leurs intitulés | à faire |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/reference/domain/CURRENT_MODEL.md` (à créer) et `docs/developer/reference/contracts/CURRENT_PORTS.md` (à créer) ; `docs/developer/reference/README.md`, `docs/developer/README.md`, `docs/developer/ARCHITECTURE.md`, `docs/architecture/arc42/03-contexte-perimetre.md`, `docs/architecture/arc42/08-concepts-transverses.md`, `docs/project/README.md`. Aucun diagramme n'est touché.

## Questions ouvertes

Aucune.
