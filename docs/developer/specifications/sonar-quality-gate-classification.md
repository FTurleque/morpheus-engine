# Rapport lu et hôte du jeton du classificateur Sonar (`sonar-quality-gate-classification`)

Spec de référence : [`openspec/specs/sonar-quality-gate-classification/spec.md`](../../../openspec/specs/sonar-quality-gate-classification/spec.md)
· Relevé du 2026-12-15 sur `6d062450`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

`scripts/classify-sonar-quality-gate.sh` interroge SonarQube Cloud avec `SONAR_TOKEN` pour classer le verdict du gate.
Il ne lit que l'analyse produite par le scanner du job et n'envoie le jeton qu'à l'hôte configuré.

- **Acteurs** : job `sonar` de `ci.yml` sur `main` ; auteur d'un changement du script.
- **Inclus** : le script, son test d'exécution (`scripts/tests/test_classify_sonar_quality_gate.py`), le test de contrat.
- **Exclus** : la politique de verdict (`OK`, `ERROR`, `NONE`), qui reste celle de `trustedMainSonarJobDistinguishesARealGateFailureFromNotComputed`.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Le classificateur DOIT lire le rapport de tâche au chemin exact du module racine | `target/sonar/report-task.txt` sous le workspace, aucun autre fichier de ce nom ; absent à ce chemin : refus nommé | `[EXIGENCE]` |
| R2 | Le classificateur NE DOIT PAS envoyer le jeton Sonar hors de l'hôte configuré | `ceTaskUrl` et `serverUrl` sous `https://sonarcloud.io`, vérifiés avant la première requête | `[EXIGENCE]` |

## Comportement détaillé

- **R1** `[EXISTANT VÉRIFIÉ]` : le script lit le chemin exact, sans recherche dans l'arbre ; un rapport absent à la
  racine échoue par « refusing to hide a technical scanner failure », sans requête.
- **R2** `[EXISTANT VÉRIFIÉ]` : l'hôte est une constante du script, égale à `-Dsonar.host.url` de `ci.yml` (assertion du
  test de contrat). `ceTaskUrl` doit commencer par l'hôte suivi de `/`, `serverUrl` l'égaler ou commencer par lui suivi de
  `/` ; un hôte qui ne fait que commencer comme l'hôte attendu (`https://sonarcloud.io.attacker.example`) est refusé. Le
  refus nomme le champ et l'hôte attendu, jamais la valeur reçue, avant toute requête.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Que décide le classificateur avant d'envoyer le jeton ? | Distribution et CI | R1, R2 | [ci-dessous](#que-décide-le-classificateur-avant-denvoyer-le-jeton-) |
| Séquence | sequenceDiagram (UML, séquence) | Que demande le classificateur à SonarQube Cloud, et que rend-il ? | Distribution et CI ; système externe SonarQube Cloud | R1, R2 | [ci-dessous](#que-demande-le-classificateur-à-sonarqube-cloud-et-que-rend-il-) |

Non applicables : composants (un script, un workflow, un hôte : les participants de la séquence) ; classes (aucun type de production) ; états (les statuts de la tâche et du gate sont ceux de SonarQube Cloud, lus dans la séquence) ; persistance (aucune table) ; paquets (aucune frontière de module) ; cas d'utilisation (aucune surface publique) ; déploiement (un job hébergé, sans processus MORPHEUS) ; contexte (un seul système externe, déjà participant de la séquence).

### Que décide le classificateur avant d'envoyer le jeton ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`scripts/classify-sonar-quality-gate.sh`) · Exigences R1, R2.

```mermaid
flowchart TD
    A["target/sonar/report-task.txt à la racine ?"] -->|non| X["refus : scanner échoué avant le rapport"]
    A -->|oui| B["ceTaskUrl sous l'hôte configuré ?"]
    B -->|non| Y["refus nommé, aucune requête"]
    B -->|oui| C["serverUrl égal à l'hôte ou sous lui ?"]
    C -->|non| Y
    C -->|oui| D["requêtes avec SONAR_TOKEN : tâche, puis gate"]
```

Tous les refus précèdent la première requête : un rapport falsifié ne peut pas désigner le destinataire du jeton.

### Que demande le classificateur à SonarQube Cloud, et que rend-il ?

Type : sequenceDiagram (UML, séquence) · Existant vérifié (`scripts/classify-sonar-quality-gate.sh`) · Exigences R1, R2.

```mermaid
sequenceDiagram
    participant J as Job sonar (ci.yml)
    participant C as classify-sonar-quality-gate.sh
    participant S as sonarcloud.io
    J->>C: exécuter, SONAR_TOKEN dans l'environnement
    C->>C: lire target/sonar/report-task.txt
    alt jeton, rapport, champ ou hôte refusé
        C-->>J: erreur nommée, sortie 1, aucune requête
    else rapport conforme
        loop tant que PENDING ou IN_PROGRESS, lectures bornées
            C->>S: GET ceTaskUrl
            S-->>C: statut de la tâche
        end
        alt échec, annulation, délai ou analysisId absent
            C-->>J: erreur technique, sortie 1
        else SUCCESS
            loop tant que NONE, lectures bornées
                C->>S: GET /api/qualitygates/project_status
                S-->>C: statut du gate
            end
            alt OK
                C-->>J: sortie 0
            else ERROR
                C-->>J: conditions en échec, sortie 1
            else NONE après les essais
                C-->>J: avertissement et résumé, sortie 0
            else réponse illisible ou statut inconnu
                C-->>J: erreur technique, sortie 1
            end
        end
    end
```

Le jeton part dans l'en-tête `Authorization` de chaque `GET`, vers l'hôte contrôlé auparavant. Le nombre de lectures et leurs
délais sont des constantes du script. Seul `NONE` est toléré : l'absence de verdict vient du service, un gate illisible reste une
erreur.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Test d'exécution en Python** : les scénarios d'exécution vivent dans le banc `scripts/tests`, que
  la CI lance déjà, plutôt que dans un test Java du module d'architecture ; le test de contrat Java garde la constante
  d'hôte, le chemin exact et l'ordre (contrôle avant `sonar_get`).
- **Preuve manquante (R1, premier passage sur `main`)** : le rapport trouvé à la racine se constate sur le premier job
  `sonar` de `main` après fusion (journal du job).
- **Limite locale** : la classe de tests qui exécute le script avec `jq` est ignorée sans `jq` ; elle tourne en CI.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Un rapport planté dans un module n'est pas lu | organigramme | archive `2026-12-15-send-the-sonar-token-only-to-the-configured-host` | `test_classify_sonar_quality_gate.py` › `test_the_report_of_the_root_module_is_the_one_read` |
| R1 | Un rapport absent à la racine fait échouer le job | idem | idem | idem › `test_a_report_found_only_in_a_module_is_not_read` |
| R2 | Un rapport qui désigne un autre hôte est refusé | idem | idem | idem › `test_a_task_address_on_another_host_is_refused_before_any_request`, `test_a_server_address_on_another_host_is_refused_before_any_request` |
| R2 | Un hôte qui ne fait que commencer comme l'hôte attendu est refusé | idem | idem | idem › `test_a_host_that_only_begins_like_the_expected_one_is_refused` |
| R2 | Un rapport conforme est classé comme aujourd'hui | séquence | idem | idem › `test_a_server_address_equal_to_the_host_is_not_refused` ; `ClassifySonarQualityGateTest` (en CI) |
| R2 | Le contrat refuse un classificateur sans contrôle d'hôte | idem | idem | [`SonarQualityGateClassificationContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m21/SonarQualityGateClassificationContractTest.java)`#theClassifierReadsTheRootReportAndSendsTheTokenOnlyToTheConfiguredHost` (violations plantées : comparaison de `ceTaskUrl` retirée, `find` du workspace rétabli) |

## Sources

- Script : `scripts/classify-sonar-quality-gate.sh` ; workflow : `.github/workflows/ci.yml`.
- Pages liées : [`dependency-version-management.md`](dependency-version-management.md) (version du scanner).
