# En-têtes de sécurité des réponses HTTP (`http-response-headers`)

Spec de référence : [`openspec/specs/http-response-headers/spec.md`](../../../openspec/specs/http-response-headers/spec.md)
· Relevé du 2026-11-03 sur `836fffa5`.
 · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Toute réponse HTTP de MORPHEUS porte le même jeu d'en-têtes de sécurité, quel que soit le code qui l'a écrite : une
réponse qui écrit ses en-têtes elle-même finit par en oublier un.

- **Acteurs** : navigateur ou client HTTP du serveur local ; client du serveur distant.
- **Inclus** : réponses de succès, d'erreur, de route inconnue, de méthode refusée, d'origine refusée, de capacité
  interne refusée, de refus d'admission, et réponses de la façade distante (relayées ou rendues par elle).
- **Exclus** : le contenu des enveloppes JSON ; `WWW-Authenticate` et `Allow`, posés par des réponses particulières.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Every response of the local server SHALL carry the same security headers | cinq en-têtes sur toute réponse locale ; jamais `Access-Control-Allow-Origin` ni `Strict-Transport-Security` | `[EXIGENCE]` |
| R2 | Every response of the remote facade SHALL add transport security | le jeu local, plus `X-Request-Id` et `Strict-Transport-Security: max-age=31536000` ; jamais de CORS | `[EXIGENCE]` |
| R3 | The header set SHALL be declared once per server | une déclaration par serveur, utilisée par chaque écrivain ; un test lit de vraies réponses | `[EXIGENCE]` |

## Comportement détaillé

| En-tête | Valeur | Local | Distant |
|---|---|---|---|
| `Cache-Control` | `no-store` | oui | oui |
| `X-Content-Type-Options` | `nosniff` | oui | oui |
| `X-Frame-Options` | `DENY` | oui | oui |
| `Referrer-Policy` | `no-referrer` | oui | oui |
| `Content-Security-Policy` | `default-src 'none'; frame-ancestors 'none'` | oui | oui |
| `Strict-Transport-Security` | `max-age=31536000` | **jamais** (HTTP sur loopback) | oui |
| `X-Request-Id` | UUID tiré par requête | non | oui |
| `Access-Control-Allow-Origin` | — | **jamais** | **jamais** |

`[EXISTANT VÉRIFIÉ]` La valeur HSTS ne porte pas `includeSubDomains` : MORPHEUS ne possède pas le domaine que
l'opérateur expose (commentaire de `MorpheusRemoteResponseWriter.applySecurityHeaders`).

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | `flowchart` (composants, adaptation UML) | Par quel point chaque réponse reçoit-elle ses en-têtes ? | API HTTP locale et distante | R1, R2, R3 | [ci-dessous](#par-quel-point-chaque-réponse-reçoit-elle-ses-en-têtes-) |
| Séquence (local) | `sequenceDiagram` (UML) | À quelle étape du serveur local chaque réponse est-elle écrite ? | API HTTP locale et distante | R1, R3 | [ci-dessous](#à-quelle-étape-du-serveur-local-chaque-réponse-est-elle-écrite-) |
| Séquence (distant) | `sequenceDiagram` (UML) | Dans quel ordre la façade pose-t-elle ses en-têtes et refuse-t-elle ? | API HTTP locale et distante | R2 | [journal d'accès](remote-access-journal.md#séquence-de-la-façade-distante) |

Non applicables : activité (aucune décision : les en-têtes sont posés sans condition) ; classes (deux fonctions, aucun type ne porte la règle) ; états et persistance (une réponse n'est ni suivie ni enregistrée) ; paquets (les écrivains et leurs points d'application sont dans `morpheus-api`) ; cas d'utilisation (aucun choix de l'acteur) ; déploiement et contexte (aucun composant réseau ajouté).

### Par quel point chaque réponse reçoit-elle ses en-têtes ?

Type : flowchart (composants, adaptation UML) · Existant vérifié par recherche des appels à `applySecurityHeaders` dans
`morpheus-api` · Exigences R1, R2, R3.

```mermaid
flowchart LR
    subgraph local["serveur local"]
        W["MorpheusHttpResponseWriter<br/>(succès, erreurs, 404, 405)"]
        O["LoopbackRequestProtectedHttpServer<br/>(origine refusée)"]
        I["MorpheusInternalCapability<br/>(capacité interne ou locale refusée)"]
        A["DatabaseWorkOffloadingHttpServer<br/>(LOCAL_SERVER_BUSY)"]
    end
    LH(["MorpheusHttpResponseWriter.applySecurityHeaders<br/>jeu local : 5 en-têtes"])
    W --> LH
    O --> LH
    I --> LH
    A --> LH
    subgraph distant["façade distante"]
        S["MorpheusRemoteHttpServer.serve<br/>(avant toute décision)"]
    end
    RH(["MorpheusRemoteResponseWriter.applySecurityHeaders<br/>5 en-têtes + HSTS + X-Request-Id"])
    S --> RH
```

Quatre écrivains locaux, un seul point d'application local (R1, R3). La façade pose ses en-têtes au début de
`serve`, avant l'authentification : un refus 401, 403 ou 429 les porte donc aussi (R2).

### À quelle étape du serveur local chaque réponse est-elle écrite ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigences R1, R3.

```mermaid
sequenceDiagram
    actor C as Client local
    participant O as LoopbackRequestProtectedHttpServer
    participant K as CapabilityProtectedHttpServer
    participant A as DatabaseWorkOffloadingHttpServer
    participant H as MorpheusHttpServer.handle
    participant W as MorpheusHttpResponseWriter
    C->>O: requête
    alt origine refusée
        O->>W: applySecurityHeaders
        O-->>C: 403 LOCAL_REQUEST_ORIGIN_REJECTED
    else capacité absente ou fausse
        O->>K: requête
        K->>W: applySecurityHeaders
        K-->>C: 401
    else aucun travailleur libre à temps
        K->>A: requête
        A->>W: applySecurityHeaders
        A-->>C: 429 LOCAL_SERVER_BUSY
    else requête traitée
        A->>H: requête sur un travailleur
        H->>W: réponse ou erreur
        W->>W: applySecurityHeaders
        W-->>C: 200, 400, 404, 405, 409 ou 500
    end
```

Trois gardes répondent sans passer par le gestionnaire de routes. Chacune appelle la même fonction avant d'écrire son refus,
donc aucune n'a sa propre liste d'en-têtes. La garde de capacité n'existe que si le serveur en a une ; `health`, `metrics` et
`version` atteignent `MorpheusHttpServer.handle` sans l'étape des travailleurs.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` La façade distante déclare sa propre copie des cinq en-têtes locaux au lieu d'appeler la
  déclaration locale. C'est conforme à R3 (« une fois par serveur ») ; deux déclarations des mêmes valeurs peuvent
  toutefois diverger. `MorpheusRemoteResponseWriterTest#securityHeadersRemainStrictRequestScopedAndCorsFree` fixe les
  valeurs distantes, `LocalResponseSecurityHeadersTest` les valeurs locales ; aucun test ne compare les deux jeux.
  `[QUESTION]` Faut-il exiger l'égalité des deux jeux ?
- `[EXISTANT VÉRIFIÉ]` Le titre de R1 vise toute réponse du serveur local, mais l'énumération de sa description ne nomme ni
  le refus d'admission `LOCAL_SERVER_BUSY` ni le refus de capacité (`401`). Les deux passent par le même point d'application.
  `CapabilityProtectedHttpServerTest` lit les cinq en-têtes du refus de capacité ; `LocalAdmissionTest` ne lit que
  `X-Content-Type-Options` sur le refus d'admission : preuve partielle pour cette réponse.
- `[EXISTANT VÉRIFIÉ]` Le scénario « A refusal of the facade carries it too » nomme 401, 403 et 429 ; les autres refus de la
  façade (404, 405, 500, 502, 503, 504) portent aussi les en-têtes, posés avant toute décision.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A success and a refusal are protected alike | organigramme ci-dessus | archive `2026-10-30-set-the-same-security-headers-on-every-response` | [`LocalResponseSecurityHeadersTest`](../../../morpheus-api/src/test/java/com/morpheus/api/local/LocalResponseSecurityHeadersTest.java)`#aSuccessAnErrorAndARefusedOriginCarryTheSameSecurityHeaders` |
| R1 | An error is protected like a success | idem | idem | même test : 400, 404, 405 et 409 sur un serveur démarré ; refus de capacité : [`CapabilityProtectedHttpServerTest`](../../../morpheus-api/src/test/java/com/morpheus/api/local/CapabilityProtectedHttpServerTest.java)`#protectsRootAndMoreSpecificContextsIncludingLateHandlerAssignment` ; `LOCAL_SERVER_BUSY` : **preuve partielle**, `LocalAdmissionTest#aRequestThatWaitedItsBoundWithoutAWorkerIsRefusedByNameWithARetryAfter` |
| R1 | A local response claims neither CORS nor HTTPS | séquence | scénario ajouté sur un interdit déjà énoncé par R1 | `LocalResponseSecurityHeadersTest#aSuccessAnErrorAndARefusedOriginCarryTheSameSecurityHeaders` |
| R2 | A proxied response carries HSTS | idem | idem | [`MorpheusRemoteResponseWriterTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemoteResponseWriterTest.java)`#securityHeadersRemainStrictRequestScopedAndCorsFree` ; `MorpheusRemoteHttpServerTest#remoteFacadeRequiresBearerEnforcesRolesAndBoundsConcurrency` |
| R2 | A refusal of the facade carries it too | idem | idem | `MorpheusRemoteHttpServerTest#remoteFacadeRequiresBearerEnforcesRolesAndBoundsConcurrency` (assertion `assertFacadeSecurityHeaders`) |
| R2 | A remote response opens no cross-origin access | organigramme | scénario ajouté sur un interdit déjà énoncé par R2 | `MorpheusRemoteResponseWriterTest#securityHeadersRemainStrictRequestScopedAndCorsFree` ; même assertion du serveur démarré |
| R3 | The origin refusal uses the shared set | idem | idem | [`LocalHttpResponseWriterArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/LocalHttpResponseWriterArchitectureTest.java)`#localHttpResponseWritingStaysExtractedCanonicalAndHardened` |
| R3 | A new response path is caught | — | idem | `LocalResponseSecurityHeadersTest` (lecture de vraies réponses) |

## Sources

- Règle de sécurité du dépôt : `.claude/rules/security.md`, sections « Serveur local » et « Serveur remote ».
- Page développeur : [`../REMOTE_SERVER_PLATFORM.md`](../REMOTE_SERVER_PLATFORM.md).
- Séquence de la façade : [`remote-access-journal.md`](remote-access-journal.md#séquence-de-la-façade-distante).
