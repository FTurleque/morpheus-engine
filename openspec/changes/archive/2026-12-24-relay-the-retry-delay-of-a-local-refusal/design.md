# Conception : relayer le délai d'un refus du serveur local

**Profil :** complet : une réponse HTTP distante gagne un en-tête.

## Contexte

- [EXISTANT VÉRIFIÉ] `DatabaseWorkOffloadingHttpServer` pose `Retry-After` sur son refus.
- [EXISTANT VÉRIFIÉ] `MorpheusRemoteProxyTransport.relay` recopie `Content-Type`, `Allow` et la longueur, rien d'autre.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `local-admission-control` | The local ceiling SHALL follow the database and not the setting of the facade | D1 |

## Composants et frontières

`com.morpheus.api.remote` seulement ; aucune dépendance nouvelle.

## Modèle de domaine et invariants

Sans objet : aucun type ne change.

## Traitements et interactions

Voir la séquence de « Diagrammes ».

## États et transitions

Sans objet : aucun cycle de vie n'est touché.

## Contrats d'interface

Statut, code et corps inchangés. `Retry-After` apparaît quand la réponse locale en porte un, et seulement alors.

## Persistance et intégrité

Sans objet : aucune donnée n'est touchée.

## Transactions, concurrence et idempotence

Sans objet : le refus reste sûr à rejouer, le gestionnaire n'a pas commencé.

## Sécurité et isolation

La liste des en-têtes relayés reste fermée. La valeur vient du serveur local de MORPHEUS, jamais du client.

## Gestion des erreurs et reprise

Le client distant sait quand réessayer.

## Observabilité

Sans objet : aucun compteur ni journal ne change.

## Performance et stratégie de mesure

Sans objet : un en-tête de plus sur un refus.

## Compatibilité, migration et retour arrière

Un client qui ignore l'en-tête ne voit aucune différence ; annuler le commit suffit.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui pose et qui recopie le délai ? | API HTTP locale et distante | `local-admission-control` › The local ceiling SHALL follow the database and not the setting of the facade | vue de composants de `local-admission-control.md`, inchangée |
| Séquence | sequenceDiagram (UML) | Que reçoit le client distant d'un refus local ? | API HTTP locale et distante | idem | `local-admission-control.md`, séquence relayée |
| Activité | flowchart (activité) | Non applicable : aucune décision nouvelle | | | |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type du domaine ni port ne change | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun statut | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma touché | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance nouvelle | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune route nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable : mêmes processus et mêmes ports | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui pose et qui recopie le délai ?

Type : flowchart (vue de composants, adaptation UML) · Portée : cible · Exigences : `local-admission-control` › The local
ceiling SHALL follow the database and not the setting of the facade

```mermaid
flowchart LR
    C(["Client distant"])
    subgraph api["API HTTP locale et distante"]
        T["MorpheusRemoteProxyTransport<br/>relay"]
        O["DatabaseWorkOffloadingHttpServer<br/>RETRY_AFTER_SECONDS"]
    end
    O -->|"429 et Retry-After"| T
    T -.->|"429 et Retry-After"| C
```

Le délai a un seul propriétaire, le serveur local. La façade le recopie sans le connaître.

### Que reçoit le client distant d'un refus local ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : idem

```mermaid
sequenceDiagram
    actor C as Client distant
    participant T as MorpheusRemoteProxyTransport
    participant O as DatabaseWorkOffloadingHttpServer
    C->>T: requête
    T->>O: relais
    alt un travailleur à temps
        O-->>T: réponse
        T-->>C: réponse, sans Retry-After
    else aucun travailleur à temps
        O-->>T: 429 LOCAL_SERVER_BUSY, Retry-After
        T-->>C: 429 LOCAL_SERVER_BUSY, même Retry-After
    end
```

## Décisions

### D1 : recopier l'en-tête comme `Allow`
- **Nature** : [DÉCISION]
- **Exigences servies** : `local-admission-control` › The local ceiling SHALL follow the database and not the setting of the facade
- **Choix** : `relay` recopie `Retry-After` s'il est présent, par le même moyen que `Allow`.
- **Alternatives écartées** : poser le délai dans la façade, qui en ferait un second propriétaire ; relayer tous les en-têtes,
  qui ouvrirait une liste fermée.
- **Compromis** : un futur en-tête local devra être ajouté à la liste.
- **ADR** : non concerné.

## Écarts constatés

Aucun.

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| The local ceiling SHALL follow the database and not the setting of the facade | A relayed request finds no worker in time | `RemoteRequestWaitsForALocalWorkerTest#anAdmittedRemoteRequestWaitsForAWorkerThenIsServedOrRefusedByName` | complété |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/local-admission-control.md` (séquence relayée, écart retiré) ; `docs/user/release-notes/RELEASE_NOTES_1.2.2.md`.

## Questions ouvertes

Aucune.
