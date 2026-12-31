# Conception : signaler un plancher de présence oublié et le refuser avant une release

**Profil :** complet — des validateurs et un workflow changent de comportement.

## Contexte

- [EXISTANT VÉRIFIÉ] `testsMinimum`, `generatedTestsMinimum` et `architectureTestsMinimum` sont lus par `read_quality_ratchet` et
  `Get-QualityRatchet` (`scripts/lib/`) ; `validate-m21.*` et `validate-d2.*` comparent les trois, `validate-m22.*` à
  `validate-m27.*` une partie.
- [EXISTANT VÉRIFIÉ] Les comptes viennent de `surefire_totals` et `Get-SurefireTotals`, rejoués par `scripts/tests/test_surefire_totals.py`.
- [EXISTANT VÉRIFIÉ] `validate-m20.ps1` lance `clean verify`, lit les totaux et refuse un saut inexpliqué ; `validate-m20.sh` ne lit
  aucun rapport.
- [EXISTANT VÉRIFIÉ] `ci.yml` lance `validate-m21.sh` à chaque pull request et à chaque fusion.
- [EXISTANT VÉRIFIÉ] Aucun contrôle ne compare une clé à la mesure ; le dernier relèvement date du 15 décembre 2026.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques |
|---|---|---|
| `gate-verdict-currency` | Un plancher de présence en retard est signalé par les validateurs qui le comparent | §Traitements, D1, D2 |
| `gate-verdict-currency` | La répétition de release demandée refuse un plancher de présence en retard | §Traitements, D3 |

## Composants et frontières

- `scripts/lib/presence-floor.sh` et `scripts/lib/Test-PresenceFloor.ps1` (à créer) : une implémentation par langage, comme les
  autres aides de ce répertoire. Elles reçoivent la clé, le compte, le plancher, l'écart maximal et le mode.
- Appelants : `validate-m21.*`, `validate-d2.*` en mode avertissement ; `validate-m20.ps1` en mode avertissement ou refus.
- `nightly.yml` choisit le mode ; le script ne lit pas lui-même le nom de l'événement.

## Modèle de domaine et invariants

Dans le fichier de ratchets, `presenceFloorMarginMaximum=10` (nom proposé). La valeur est celle que le fichier décrit déjà en prose.
Écart = compte observé moins plancher. Valeur à écrire = compte observé moins l'écart maximal. `testsMinimum` ne fait que monter.

## Traitements et interactions

1. Le validateur compare d'abord chaque compte à son plancher ; une régression refuse, comme aujourd'hui.
2. Puis il juge les trois écarts, sans s'arrêter au premier, pour donner toutes les valeurs à écrire en une fois.
3. En avertissement : une annotation `::warning::` sous GitHub Actions, la même ligne dans le résumé du validateur ailleurs.
4. En refus : les mêmes lignes, puis une sortie non nulle.

`validate-m20.ps1` reçoit l'option `-RefuseForgottenFloor` (à créer), que l'étape Windows de `release-rehearsal` ajoute quand
l'événement est `workflow_dispatch`. Le contrôle vient juste après la lecture des totaux, avant la construction des livrables.

## États et transitions

Sans objet : un écart est jugé à chaque exécution, sans mémoire.

## Contrats d'interface

`validate-m20.ps1` gagne une option facultative ; sans elle, il avertit. Aucune surface publique du produit ne change.

## Persistance et intégrité

Aucun script n'écrit le fichier de ratchets.

## Transactions, concurrence et idempotence

Sans objet : lecture seule, même entrée, même verdict.

## Sécurité et isolation

Sans objet : aucun secret, aucune entrée externe.

## Gestion des erreurs et reprise

Une clé absente ou invalide refuse par les aides de lecture existantes. La correction d'un refus est une pull request qui relève les
planchers, puis une nouvelle répétition.

## Observabilité

Message : clé, compte, plancher, écart, écart maximal, valeur à écrire.

## Performance et stratégie de mesure

Sans objet : trois comparaisons sur des comptes déjà lus.

## Compatibilité, migration et retour arrière

Le relèvement des planchers et le contrôle arrivent dans la même pull request ; sans relèvement, chaque exécution avertirait
aussitôt. Les relevés datés qui citent d'anciennes valeurs ne sont pas réécrits.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui juge l'écart, et avec quel mode ? | Gates et preuves ; Distribution et CI | les deux exigences | `docs/developer/specifications/gate-verdict-currency.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : la vue d'activité de la décision la remplace, comme pour tout gate, script ou workflow | | | |
| Activité ou décision | flowchart (activité) | Quel verdict un compte reçoit-il ? | Gates et preuves | les deux exigences | `docs/developer/specifications/gate-verdict-currency.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type de production, port ni record ne change | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie persisté ne change | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma SQLite ni format persisté du produit ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance entre modules n'est ajoutée ni retirée | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande, aucun outil MCP ni aucune route ne change | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus, port réseau ni installeur du produit ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe nouveau | | | |

### Qui juge l'écart, et avec quel mode ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant (trait plein) et cible (pointillé) · Exigences : les deux exigences

```mermaid
flowchart LR
    ratchets["config/m21-quality-ratchets.properties"]
    reports["Rapports Surefire"]
    subgraph gates["Gates et preuves"]
        m21["validate-m21, validate-d2"]
        m20["validate-m20.ps1"]
        floor["Aide presence-floor (à créer)"]
    end
    subgraph ci["Distribution et CI"]
        pr["ci.yml"]
        cron["nightly.yml, schedule"]
        manual["nightly.yml, workflow_dispatch"]
    end
    pr --> m21
    cron --> m21
    cron --> m20
    manual -.->|"mode refus"| m20
    ratchets --> m21
    reports --> m21
    reports --> m20
    ratchets -.-> m20
    m21 -.->|"avertir"| floor
    m20 -.->|"avertir ou refuser"| floor
```

Un seul chemin refuse : la demande manuelle, celle que la procédure impose avant un tag.

### Quel verdict un compte reçoit-il ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : les deux exigences

```mermaid
flowchart TD
    A["Compte observé et plancher"] --> B{"Compte sous le plancher ?"}
    B -- "oui" --> X["Refus : régression"]
    B -- "non" --> C{"Écart au-delà du maximum ?"}
    C -- "non" --> P["Réussi"]
    C -- "oui" --> D{"Mode refus ?"}
    D -- "non" --> W["Avertissement, valeur à écrire"]
    D -- "oui" --> Y["Refus : plancher oublié, valeur à écrire"]
```

La régression garde la priorité : un compte ne peut pas être à la fois sous son plancher et trop au-dessus.

## Décisions

### D1 : Écrire la marge à côté des clés

- **Nature :** [PROPOSITION]
- **Exigences servies :** `gate-verdict-currency` › Un plancher de présence en retard est signalé par les validateurs qui le comparent
- **Choix :** une clé lue, égale à la marge que le fichier décrit.
- **Alternatives écartées :** un littéral dans chaque script, contraire à la capacité ; un pourcentage, sans source.
- **Compromis :** une marge de dix avertit dès le premier test ajouté après un relèvement exact ; l'avertissement est informatif.
- **ADR :** non concerné.

### D2 : Avertir là où les trois comptes sont comparés

- **Nature :** [PROPOSITION]
- **Exigences servies :** la même
- **Choix :** `validate-m21.*` et `validate-d2.*`.
- **Alternatives écartées :** tous les validateurs, qui répéteraient le même avertissement ; un échec de pull request, qui imposerait à
  chaque lot de relever trois valeurs mesurées sur deux systèmes et produirait des conflits entre lots.
- **Compromis :** un avertissement peut être ignoré jusqu'à la release suivante.
- **ADR :** non concerné.

### D3 : Refuser dans la répétition demandée, sur la jambe Windows

- **Nature :** [PROPOSITION]
- **Exigences servies :** `gate-verdict-currency` › La répétition de release demandée refuse un plancher de présence en retard
- **Choix :** option de `validate-m20.ps1`, passée sur `workflow_dispatch` seulement.
- **Alternatives écartées :** refuser sur le tag, qui consomme un numéro ; refuser dans la nocturne planifiée, qui resterait rouge entre
  deux releases ; ajouter la lecture des rapports à `validate-m20.sh`, inutile tant que les deux systèmes donnent le même compte ; une
  ligne de procédure seule, déjà insuffisante.
- **Compromis :** une répétition demandée sur une branche de travail peut échouer pour ce motif ; le message dit quoi écrire.
- **ADR :** non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Les valeurs sont recopiées dans une dizaine de pages actives et un test, au-delà des trois citées par l'audit | AUD-TST-37 | recherche de `3801`, `1872`, `1141` | tâche 1.4, relevés datés exclus |
| La répétition Linux ne lit aucun compte | `validate-m20.sh` | `validate-m20.ps1` | refus porté par la jambe Windows, limite écrite dans la page durable |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un plancher de présence en retard est signalé par les validateurs qui le comparent | les cinq | `scripts/tests/test_presence_floor.py`, mêmes cas dans les deux langages | écrite |
| La répétition de release demandée refuse un plancher de présence en retard | Plancher en retard, Planchers à jour | `scripts/tests/test_validator_entry_refusals.py`, classe `M20PowerShellCases` | écrite |
| idem | Plancher en retard pendant la nocturne | la même classe (avertissement sans l'option) et `ReleaseGateRehearsalContractTest` (l'option absente de l'exécution planifiée) | écrite |
| idem | Le refus cesse d'être demandé | `ReleaseGateRehearsalContractTest` | écrite |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/gate-verdict-currency.md` ; `docs/project/validation/RELEASE_QUALIFICATION.md` ; `.claude/rules/testing.md`.

## Questions ouvertes

Aucune.
