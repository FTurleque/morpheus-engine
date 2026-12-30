# Commande /validate

Exécute le script de validation du milestone spécifié.

## Usage
- `/validate` → valide le dernier milestone livré
- `/validate m26` → valide le milestone M26
- `/validate all` → valide tous les milestones disponibles

## Ce que tu dois faire

1. **Identifier le milestone** depuis $ARGUMENTS (ex: "m26", "26", "M26" → tous valident M26). Sans
   argument, lire le dernier milestone livré dans `AGENTS.md` (section Milestones) — ne jamais
   le supposer.

2. **Trouver le script de validation** dans `scripts/` :
   ```
   ./mvnw test -pl morpheus-architecture-tests -Dtest=*M<N>*
   ```
   Et si le script existe : `powershell -NoProfile -ExecutionPolicy Bypass -File scripts/validate-m<N>.ps1` (Windows) /
   `bash scripts/validate-m<N>.sh` (Linux)

3. **Exécuter la validation** :
   - `./mvnw test -pl morpheus-architecture-tests -Dtest=*M<N>*`
   - Si un script spécifique existe pour ce milestone, l'exécuter aussi en passant la version courante
     lue dans `ProductMetadata` : les validateurs ont une version par défaut datée de leur milestone
   - Le verdict et les écarts arrivent filtrés par le filtre RTK local `.rtk/filters.toml` (non versionné, s'il existe). Lire le
     relevé `validation-output/<cible>/validation-summary.txt` plutôt que de rejouer la commande sans filtre ; la cible est
     `m19-linux` ou `m20-linux` pour ces deux validateurs sous Linux :
     - `validate-m19.ps1`, `validate-m19.sh` et `validate-m20.ps1` l'écrivent aussi en échec et n'effacent pas celui d'un run
       précédent : le verdict est la ligne `Result:` (`PASS` ou `FAIL`), si `Timestamp:` et `SHA:` sont ceux du run lancé ;
     - `validate-m20.sh` et tous les autres effacent l'ancien relevé au départ et n'en écrivent un qu'en réussite : présent, il
       vaut réussite ; absent, échec
   - Lire la cause d'un échec là où elle est écrite :
     - `m19` et `m20`, `.ps1` comme `.sh`, écrivent `failure-summary.txt` à côté du relevé : étape, erreur et, selon le
       script, fin du journal. Seul `validate-m20.sh` efface l'ancien : ailleurs, comparer aussi l'horodatage et le SHA ;
     - tout autre validateur n'écrit aucun relevé d'échec : il sort en code non nul.
       La cause est sur sa sortie, à garder dès le premier lancement. Le détail d'un test est dans
       `<module>/target/surefire-reports/`, celui du produit lancé, quand le validateur le garde, dans les `*.stderr.log`
       de `validation-output/<cible>/`

4. **Analyser les résultats** :
   - Lister les tests passants et échouants
   - Pour chaque échec, afficher le message d'erreur ArchUnit complet
   - Identifier la règle architecturale violée et le fichier concerné

5. **Pour `/validate all`** : itérer sur tous les répertoires
   `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m*/` existants (les découvrir par
   `glob`, ne pas supposer une plage figée) et rapporter le statut de chacun en tableau.

## Rapport

```
Milestone M<N> — Validation
├── ArchUnit gate:     ✅/❌ (<N constaté> tests)
├── API contracts:     ✅/❌
└── Dependency hygiene: ✅/❌ (0 warning attendu)
```

Les valeurs de ce gabarit sont des emplacements à remplir en live, jamais des valeurs à recopier
(cf. `.claude/rules/meta.md`).

Si des violations sont trouvées, fournir le chemin exact vers le test ArchUnit correspondant dans `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m<N>/`.
