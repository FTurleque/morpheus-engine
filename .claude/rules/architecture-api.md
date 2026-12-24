---
paths:
  - "morpheus-api/**"
  - "morpheus-architecture-tests/**/Http*Test.java"
  - "morpheus-architecture-tests/**/Api*Test.java"
---

# Règles — Adaptateur HTTP

Complète `architecture.md` ; la sécurité des serveurs local et remote est dans `security.md`.

## `morpheus-api` : un rôle, un paquet, et six types pour les voisins (ADR-0155)
`remote` > `local` > routeurs (`routes.bodiless`, `routes.shareddecoder`, `routes.owncontext`) > services du paquet
parent > `transport` : une dépendance qui remonte cet ordre est un cycle, refusé par
`ApiPackageCyclesArchitectureTest` ; la plomberie, les services et les routeurs ont en plus leur règle d'ordre, qui
n'attend pas qu'un cycle se ferme (`ApiServicesAndTransportPackagesArchitectureTest`,
`HttpRoutesFamilyArchitectureTest#noRouterReachesTheLocalServer`). Une nouvelle classe va dans le paquet de son rôle,
un nouveau service `*ApiService` dans `com.morpheus.api`, un nouveau routeur dans le paquet de son groupe. Les autres modules n'utilisent que `AllowedWorkspaceRoots`, `LoopbackHostPolicy`,
`MorpheusHttpServer`, `MorpheusRemoteHttpServer`, `MorpheusRemoteIdentityFile` et `MorpheusRemoteRole`
(`ApiEntryTypesArchitectureTest`, règle et texte) : un type public de l'adaptateur l'est pour ses propres paquets.

> `noClassOutsideTheAdapterDependsOnATypeOfTheAdapterBesideTheEntryTypes`, `thePackagesOfTheHttpAdapterFormNoCycle`
## Familles technologiques de l'adaptateur HTTP (ADR-0150)

`com.morpheus.api` suit le même patron : SQL, exécution de processus, environnement du
processus et flux standard y sont refusés (le serveur reçoit sa configuration, mot de passe TLS compris, de la CLI) ;
bibliothèque JSON, réseau sortant, fils d'exécution et accès fichier n'y sont atteints que par les classes que
`ApiTechnologyBoundaryArchitectureTest` nomme ; l'horloge murale y est libre ; la réflexion reste au gate du produit. Ses
listes sont aussi des tables de faits. Ce gate dit quelles classes atteignent une famille ; les règles plus fines du
module restent où elles sont et ne s'y répètent pas (`DatabaseWorkArchitectureTest`,
`HttpRoutesTransportBoundaryArchitectureTest`).

> `ApiTechnologyBoundaryArchitectureTest` — `everyFamilyOfTheVocabularyHasARegimeInTheHttpAdapter`, `aFamilyTheHttpAdapterRefusesIsReachedByNoClassOfTheAdapter`, `aConfinedFamilyIsReachedOnlyByTheClassesOfTheHttpAdapterNamedForIt`, `everyClassNamedForAConfinedFamilyOfTheHttpAdapterStillReachesIt`

## Interdits des routeurs : par famille ou par groupe

Les cinq interdits vrais pour **tous** les routeurs (les paquets `com.morpheus.api.remote` et `com.morpheus.api.local`,
l'appel `sendResponseHeaders`, `MorpheusHttpPathParser`, `JsonMediaType`) vivent dans
`HttpRoutesFamilyArchitectureTest`, règle **et** texte ; n'y ajouter qu'un interdit vérifié sur chacun des
`*HttpRoutes`. Une suite propre à un routeur ne répète aucun interdit de type qu'une règle de famille ou de groupe tient
déjà. L'interdit vise **la mécanique** (`sendResponseHeaders`), pas le collaborateur : le writer partagé
`MorpheusHttpResponseWriter` se règle par groupe.

La frontière transport/JSON se règle par capacité dans `HttpRoutesTransportBoundaryArchitectureTest`, en **trois groupes
qui sont trois paquets** de `com.morpheus.api.routes` : `bodiless`, `shareddecoder`, `owncontext`, nommés par
`ROUTERS_WITHOUT_A_BODY`, `ROUTERS_THROUGH_THE_SHARED_DECODER`, `ROUTERS_REGISTERING_THEIR_OWN_CONTEXT`. Ranger un
routeur, c'est le classer : un routeur rangé ailleurs (le paquet parent, un paquet qu'aucune règle ne nomme) est refusé,
et `theClassificationRefusesARouterLeftInTheParentPackageAndOneInAnUnnamedPackage` le prouve.

Le troisième groupe, dont les routeurs enregistrent leur propre contexte HTTP au lieu d'être portés en champ par le
serveur, a deux règles :

- ces routeurs *doivent* dépendre de `MorpheusHttpRequestDecoder` **et de `MorpheusHttpResponseWriter`**, et ne dépendent
  ni de `tools.jackson..`, ni d'`HttpRequestBodyReader`, ni de `CanonicalJsonSerializer`. Les volets Jackson et
  sérialiseur gardent leur doublon textuel, ces classes déclarant des constantes inlinables ; pour le décodeur, le
  reader et le writer, la règle seule suffit. Le writer est **exigé** ici et **interdit** dans les deux autres groupes ;
- eux seuls demandent leurs segments à `MorpheusHttpRequestDecoder.pathSegments*`
  (`onlyARouterThatRegistersItsOwnContextAsksTheDecoderForThePath`), le serveur ne leur en remettant aucun. L'interdit de
  famille sur `MorpheusHttpPathParser` tient le parseur ; cette règle tient le chemin. Un routeur porté par le serveur
  qui demanderait le chemin au décodeur passerait l'interdit de famille et referait la seconde lecture qu'il interdit.

La règle de configuration est **transverse**, liée à aucun groupe :
`everyApiJsonMapperIsStrictAboutUnknownPropertiesAndTrailingTokens` exige les deux features de désérialisation stricte de
**tout** `JsonMapper.builder()` de `morpheus-api`, dont le décodeur est le seul site.

`MorpheusHttpServer` n'est la frontière d'aucun groupe : ne l'interdire nulle part. Aucun routeur ne le mentionne : les
enveloppes (`ApiSuccess`, `ApiError`, `ApiErrorEnvelope`) sont des types de `com.morpheus.api.transport`, les records de
requête des types du paquet des routeurs, et `API_PREFIX`, que `javac` inline, est déclaré par `MorpheusHttpRouteTable`.
Le serveur local, dans `com.morpheus.api.local`, dépend des routeurs et jamais l'inverse.

Les assertions visant des cibles sans famille (services, plomberie `LocalHttp*`, serveur remote) **ne migrent pas**.

> Rien ne compare cette section aux deux classes qu'elle décrit : **relire la classe avant de modifier ce texte**. Les
> noms de constantes ci-dessus sont la seule prise fiable.
