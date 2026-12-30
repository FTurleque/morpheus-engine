# requirement-page-reads Specification

## Purpose
Define how a page of the requirements of a published snapshot is read: who cuts the page, in what order, with what
total, and identically on every store.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/requirement-page-reads.md](../../../docs/developer/specifications/requirement-page-reads.md).

## Requirements

### Requirement: A page of requirements SHALL be cut by the store port

The requirement store port MUST offer a read that takes a snapshot, the criteria of the read, a declared order, an
offset and a limit, and returns the requirements of that page together with the number of requirements the criteria
match. The application services that return a page of requirements MUST obtain it from that read, and MUST NOT load
every CURRENT requirement of the snapshot to return part of them. An adapter MUST NOT cut a page of requirements
itself.

#### Scenario: A search page is not built from the whole snapshot

- **WHEN** a requirement search asks for one page of a snapshot that holds more requirements than the page
- **THEN** the store hands the application at most the page's limit of requirements, and the total it counted

#### Scenario: The requirements of one published version are paged by the application

- **WHEN** the requirements of a published snapshot are requested over HTTP with an offset and a limit
- **THEN** the page is the one the port returned, and the HTTP adapter does not slice a longer list

#### Scenario: A count is asked as a count

- **WHEN** a surface reports how many CURRENT requirements a snapshot holds
- **THEN** it obtains that number from the port without receiving the requirements

### Requirement: Moving the page SHALL NOT change what a paged read returns

For every query, specification, offset and limit, the three paged requirement reads MUST return the same items in the
same order, the same total and the same indication that more remain as before the page moved. A term MUST match
without regard to case for every letter the application's normalisation folds, not only ASCII letters; a character
that is a wildcard in SQL MUST match only itself; and every term MUST be found for a requirement to match.

#### Scenario: An accented upper-case term

- **WHEN** a requirement's title holds an accented letter in upper case and the query holds it in lower case
- **THEN** the requirement matches on both stores

#### Scenario: A percent sign is a percent sign

- **WHEN** the query term is `%`
- **THEN** only the requirements whose search corpus contains that character match

#### Scenario: An offset beyond the total

- **WHEN** the offset is greater than or equal to the number of matches
- **THEN** the page is empty, the total is the number of matches and nothing more is announced

#### Scenario: The public contract is untouched

- **WHEN** the change is built
- **THEN** the convergence gates pass with no edit to the surface manifest or to an OpenAPI path, parameter or schema; only a description may change

### Requirement: The order of a requirement page SHALL be declared and total

The port MUST return a page in an order the caller names, and that order MUST be total: two requirements that the
named key does not separate are ordered by a second, unique key. Two successive pages of the same read over the same
snapshot MUST NOT repeat or skip a requirement.

#### Scenario: The pages of a read partition its matches

- **WHEN** every page of one read is requested in turn with the same limit
- **THEN** the pages put end to end are the matches, each once, in the declared order

#### Scenario: The store's order is the application's order

- **WHEN** the same read is made on the memory store and on the SQLite store over identities chosen to tell a textual
  order from the domain's order
- **THEN** both return the same sequence

### Requirement: Every shipped store SHALL answer a requirement page identically

The memory store and the SQLite store MUST return the same items, order and total for the same read, and each MUST
implement the paged read itself rather than inherit an answer computed from the whole population.

#### Scenario: Parity over the difficult fixture

- **WHEN** the parity suite runs the paged read on both stores over requirements with accented and non-Latin text,
  SQL wildcard characters, a missing key and a last partial page
- **THEN** every comparison is equal

#### Scenario: A shipped store without its own paged read is refused

- **WHEN** a store of the product stops declaring the paged read and falls back to the port's default
- **THEN** the architecture suite fails and names the store

### Requirement: A page and its total SHALL describe the same state

The items and the total returned by one paged read MUST be computed from the same state of the snapshot. A read of a
snapshot that is not published MUST keep its named refusal.

#### Scenario: The total agrees with the pages

- **WHEN** a paged read returns a total
- **THEN** requesting every page of that read returns exactly that many requirements

#### Scenario: A snapshot that is not published

- **WHEN** a requirement search names a snapshot that is neither ACTIVE nor RETIRED
- **THEN** it is refused with the refusal that names the snapshot and its state, as before

### Requirement: A reader of every CURRENT requirement SHALL be named with its reason

The classes that load the whole CURRENT population of a snapshot MUST be listed by name with the reason each needs
every requirement. A class that calls the unbounded read, or hands it on as a method reference, without being listed
MUST fail the build, and a listed class that neither calls nor references it any more MUST fail the build until it is
removed from the list.

#### Scenario: A new unbounded reader is refused

- **WHEN** a class that is not listed calls the unbounded read of CURRENT requirements
- **THEN** the architecture suite fails, names the class and says to page, to count or to state its reason

#### Scenario: The paged services are not in the list

- **WHEN** the list is read after the change
- **THEN** it names neither the requirement search, nor the specification context, nor the historical requirement
  read, nor the MCP tool service

#### Scenario: An unbounded read handed on as a method reference is refused

- **GIVEN** a class that is not listed
- **WHEN** it passes the unbounded read as a method reference instead of calling it
- **THEN** the architecture suite fails and names the class, as it does for a call

#### Scenario: A listed reader rewritten with a method reference stays listed

- **GIVEN** a listed class whose only use of the unbounded read is a method reference
- **WHEN** the architecture suite checks that every listed class still reads the whole population
- **THEN** the class is accepted

### Requirement: The cost of a deep page SHALL be held by a performance budget that runs

The requirement query budget MUST measure, over the large deterministic fixture, the first page, the last page and a
query that matches nothing, in the lane that runs the performance budgets on both platforms. The budget MUST NOT be
raised by this change.

#### Scenario: The last page is measured

- **WHEN** the performance lane runs
- **THEN** it reports a measurement for the last page of the fixture's query and fails if it exceeds the declared
  budget

#### Scenario: The budget is not weakened

- **WHEN** the change is reviewed
- **THEN** the declared budget of the requirement query gate is equal to or lower than before

### Requirement: The number of terms of a requirement search SHALL be bounded
A requirement search MUST carry at most a declared number of distinct terms, repeated terms counting once. A search beyond that number MUST be refused as an invalid request whose message names the bound, before the store is read, on HTTP, CLI and MCP alike, and MUST NOT surface as a database failure.

#### Scenario: A search at the bound
- **GIVEN** a published snapshot and a search of exactly the declared number of distinct terms
- **WHEN** the search is run
- **THEN** a page is returned as for any other search

#### Scenario: Repeated terms count once
- **GIVEN** a search that repeats one term many more times than the bound
- **WHEN** the search is run
- **THEN** it is accepted and returns the same page as the search of that term alone

#### Scenario: A search beyond the bound over HTTP
- **GIVEN** a published snapshot
- **WHEN** a client sends `GET /api/v1/projects/{projectId}/requirements` whose `query` holds one more distinct term than the bound
- **THEN** the server answers `400` with a named refusal that names the bound
- **AND** no database read is made and no worker is held beyond the refusal

#### Scenario: A search beyond the bound through the CLI and MCP
- **GIVEN** a published snapshot
- **WHEN** `requirements find` or `find_requirements` receives one more distinct term than the bound
- **THEN** each refuses with the same named reason, and nothing is read

### Requirement: The cost of matching a requirement SHALL NOT grow with each term beyond one corpus per row
A store that evaluates a requirement search MUST build the searched corpus of a requirement at most once per row read, whatever the number of terms, and MUST return the same page and total as when every term is matched separately.

#### Scenario: A search of many terms on the SQLite store
- **GIVEN** a snapshot on the SQLite store and a search at the term bound
- **WHEN** the page and its total are read
- **THEN** the corpus of each CURRENT row read is built once
- **AND** the page and total equal those of the in-memory store for the same search

### Requirement: Le corpus de recherche d'une exigence inclut ses scénarios

Le corpus dans lequel un terme est cherché DOIT (MUST) réunir, pour une exigence, sa clé, son titre, son énoncé, et le
titre, l'action et le résultat attendu de chaque scénario du même snapshot qui la référence. Un scénario qui ne référence
aucune exigence NE DOIT PAS (MUST NOT) entrer dans le corpus d'une exigence.

#### Scenario: Un terme présent seulement dans un scénario
- **GIVEN** un snapshot publié où un terme figure dans le résultat attendu d'un scénario et nulle part dans la clé, le titre ou l'énoncé de son exigence
- **WHEN** ce terme est cherché
- **THEN** l'exigence est rendue, sur le store mémoire et sur le store SQLite

#### Scenario: Deux termes répartis entre l'énoncé et un scénario
- **GIVEN** une exigence dont l'énoncé porte un terme et dont un scénario porte l'autre
- **WHEN** les deux termes sont cherchés ensemble
- **THEN** l'exigence est rendue

#### Scenario: Un scénario sans exigence
- **GIVEN** un scénario qui ne référence aucune exigence et qui porte un terme absent de toute exigence
- **WHEN** ce terme est cherché
- **THEN** la page est vide et le total vaut zéro

#### Scenario: Un scénario d'un autre snapshot
- **GIVEN** un terme présent seulement dans un scénario d'un snapshot retiré
- **WHEN** ce terme est cherché dans le snapshot `ACTIVE`
- **THEN** l'exigence n'est pas rendue

### Requirement: Un terme correspond sans tenir compte des signes diacritiques

La normalisation appliquée au corpus et aux termes DOIT (MUST) replier les signes diacritiques en plus de la casse : une
lettre accentuée et sa lettre de base correspondent l'une à l'autre, dans les deux sens. Le repli DOIT être le même sur
chaque store livré, et NE DOIT PAS (MUST NOT) changer le texte rendu d'une exigence.

#### Scenario: Requête sans accent, texte accentué
- **GIVEN** une exigence dont l'énoncé contient « spécification »
- **WHEN** `specification` est cherché
- **THEN** l'exigence est rendue sur les deux stores, et son énoncé est rendu avec ses accents

#### Scenario: Requête accentuée, texte sans accent
- **GIVEN** une exigence dont le titre contient « specification »
- **WHEN** « spécification » est cherché
- **THEN** l'exigence est rendue sur les deux stores

#### Scenario: Le nombre de termes reste borné après repli
- **GIVEN** une recherche dont deux termes ne diffèrent que par un accent
- **WHEN** elle est exécutée
- **THEN** les deux termes comptent pour un seul terme distinct au regard de la borne déclarée

### Requirement: Une recherche avec termes ordonne ses résultats par rang de pertinence

Quand une recherche d'exigences porte au moins un terme, ses résultats DOIVENT (MUST) être ordonnés par rang, puis par
l'ordre d'identité déclaré. Rang 1 : chaque terme figure dans le titre ou la clé. Rang 2 : chaque terme figure dans le
titre, la clé ou l'énoncé. Rang 3 : les autres correspondances. L'ordre DOIT rester total et identique sur chaque store.

#### Scenario: Titre avant énoncé
- **GIVEN** deux exigences qui correspondent au terme cherché, l'une par son titre, l'autre par son seul énoncé, la seconde ayant la plus petite identité
- **WHEN** le terme est cherché
- **THEN** l'exigence qui correspond par son titre est rendue la première, sur le store mémoire et sur SQLite

#### Scenario: Plusieurs termes répartis
- **GIVEN** une exigence dont le titre porte un terme et l'énoncé l'autre, et une exigence dont le titre porte les deux
- **WHEN** les deux termes sont cherchés
- **THEN** la seconde est de rang 1 et précède la première, de rang 2

#### Scenario: Égalité de rang
- **GIVEN** trois exigences de même rang
- **WHEN** la recherche est paginée avec une limite de un
- **THEN** les trois pages rendent chacune une exigence, dans l'ordre d'identité, sans répétition ni omission

#### Scenario: Lecture sans terme
- **WHEN** les exigences sont lues sans aucun terme
- **THEN** l'ordre est celui d'avant ce changement
