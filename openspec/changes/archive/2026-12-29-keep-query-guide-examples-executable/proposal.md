# Proposition : tenir exécutables les exemples du guide des requêtes

## Why

Un utilisateur qui recopie les exemples du guide des requêtes reçoit un refus (AUD-DOC-01).
`docs/user/QUERY_VIEWS_REPORTING.md` donne cinq commandes sur l'entité `requirement` qui filtrent ou projettent le champ
`status`. Aucune exigence n'a ce champ : `QuerySchemaRegistry` ne le déclare que pour `PORTFOLIO_MEMBERSHIP`. La commande
s'arrête sur `QUERY_FIELD_UNKNOWN`. Les expressions données en exemple citent aussi `priority`, champ qu'aucune entité ne
porte. L'aide embarquée est juste ; seul le guide s'est écarté, et rien ne compare ses exemples au schéma.

## What Changes

- Les exemples du guide emploient des champs que l'entité citée déclare.
- Chaque expression de filtre donnée en exemple est écrite avec son entité, donc jugeable.
- Le build passe chaque exemple de requête des guides utilisateur actifs à l'analyseur du produit et refuse celui que le
  produit refuserait, en nommant la page, la ligne et le diagnostic.

## Type et parties touchées

Type : documentaire, avec un gate. Parties : Gates et preuves ; Requêtes et analyse (lue, non modifiée).

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities

- `stated-fact-currency` : ajout de l'exigence « Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL ».

## Périmètre et exclusions

**Inclus :** les pages actives de `docs/user/`, le gate, la page durable de la capacité.

**Exclus :**

- Le schéma de requête : aucun champ n'est ajouté à une entité pour rendre un exemple vrai.
- Les autres commandes des guides. Celles de l'aide embarquée relèvent de `cli-command-help` et du change
  `keep-command-help-equal-to-its-options`.
- Les guides de mise à niveau et les notes de version, relevés datés.

## Acteurs et surfaces concernés

Utilisateur de la CLI qui recopie un exemple ; mainteneur qui change le schéma de requête. CLI, MCP, HTTP local et HTTP distant partagent l'analyseur : aucun ne change.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Cinq commandes du guide emploient `status` sur `requirement` | existant vérifié | `docs/user/QUERY_VIEWS_REPORTING.md`, sections « Exécuter une requête en CLI », « Saved views » et export |
| `REQUIREMENT` ne déclare pas `status` ; aucune entité ne déclare `priority` | existant vérifié | `QuerySchemaRegistry` |
| Un champ inconnu est refusé avant exécution | existant vérifié | `QueryDslParser#parse`, `QueryValidator` ; diagnostic `QUERY_FIELD_UNKNOWN` |
| Le contrôle réutilise l'analyseur du produit | proposition | `design.md`, D1 |

## Impact

`docs/user/QUERY_VIEWS_REPORTING.md`, un test sous `morpheus-architecture-tests`, la page durable `stated-fact-currency.md`. Un champ retiré du schéma fera désormais échouer le build tant que le guide l'emploie. Aucune rupture, aucune migration, aucun ADR.

## Questions ouvertes

Aucune.
