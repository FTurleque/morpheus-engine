package com.morpheus.api;

import com.morpheus.api.local.MorpheusHttpServer;
import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.query.RequirementSearchQuery;
import com.morpheus.store.sqlite.runtime.SqliteConnectionScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A requirement search carries a bounded number of distinct terms, and a longer one is refused as a bad request.
 *
 * <p>Measured before the bound, on the SQLite store: about a thousand terms, repeated or distinct, exhaust the expression
 * depth of SQLite and the route answers {@code 409 STATE_CONFLICT} ("Cannot read a page of CURRENT requirement
 * versions"), a database failure dressed as a conflict; fewer terms are served, each one calling the corpus function
 * once per row.</p>
 */
class MorpheusRequirementSearchBoundIntegrationTest {
    /** The widest query the HTTP layer admits: {@code HttpQueryBudget.MAX_PARAMETER_VALUE_BYTES}. */
    private static final int QUERY_PARAMETER_BUDGET = 8_000;

    @TempDir
    Path tempDirectory;

    private final ApiTestSupport http = new ApiTestSupport();

    @Test
    void aSearchBeyondTheBoundIsRefusedWith400AndNamesTheBound() {
        try (MorpheusHttpServer server = MorpheusHttpServer.start(tempDirectory.resolve("morpheus.db"), "127.0.0.1", 0, ApiTestProviders.catalog())) {
            String route = publishedRequirementsRoute(server);

            String atTheBound = terms(RequirementSearchQuery.MAX_TERMS);
            assertEquals(200, http.get(server, route + atTheBound).status(), "a search at the bound is served");

            ApiTestSupport.Response beyond = http.get(server, route + terms(RequirementSearchQuery.MAX_TERMS + 1));
            assertEquals(400, beyond.status(), beyond.body());
            assertTrue(beyond.body().contains("\"code\":\"BAD_REQUEST\""), beyond.body());
            assertTrue(beyond.body().contains("at most " + RequirementSearchQuery.MAX_TERMS + " distinct terms"),
                    "the refusal names the bound: " + beyond.body());

            String thousands = IntStream.range(0, QUERY_PARAMETER_BUDGET / 4).mapToObj(index -> "t" + index)
                    .collect(Collectors.joining("+"));
            ApiTestSupport.Response wide = http.get(server, route + thousands.substring(0, QUERY_PARAMETER_BUDGET));
            assertEquals(400, wide.status(), "many distinct terms are refused, not a database failure: " + wide.body());
        }
    }

    @Test
    void aSearchBeyondTheBoundOpensNoDatabaseConnectionAndOneAtTheBoundOpensOne() {
        OperationalRuntime observed = OperationalRuntime.of(OperationalLogMode.OFF);
        try (MorpheusHttpServer server = MorpheusHttpServer.start(
                tempDirectory.resolve("morpheus.db"), "127.0.0.1", 0, observed, ApiTestProviders.catalog())) {
            String route = publishedRequirementsRoute(server);
            long afterPublication = connectionsOpened(observed);

            assertEquals(200, http.get(server, route + terms(RequirementSearchQuery.MAX_TERMS)).status());
            long afterTheServedSearch = connectionsOpened(observed);
            assertEquals(1L, afterTheServedSearch - afterPublication, "a served search opens one connection");

            assertEquals(400, http.get(server, route + terms(RequirementSearchQuery.MAX_TERMS + 1)).status());
            assertEquals(0L, connectionsOpened(observed) - afterTheServedSearch,
                    "a refused search is decided before the database is opened");
        }
    }

    @Test
    void aTermRepeatedManyTimesCountsOnceAndAnswersLikeTheTermAlone() {
        try (MorpheusHttpServer server = MorpheusHttpServer.start(tempDirectory.resolve("morpheus.db"), "127.0.0.1", 0, ApiTestProviders.catalog())) {
            String route = publishedRequirementsRoute(server);

            ApiTestSupport.Response single = http.get(server, route + "session");
            assertEquals(200, single.status(), single.body());

            String repeated = "session+".repeat(QUERY_PARAMETER_BUDGET / "session+".length());
            ApiTestSupport.Response repeatedTerm = http.get(server, route + repeated + "session");
            assertEquals(200, repeatedTerm.status(), repeatedTerm.body());
            assertEquals(totalMatches(single.body()), totalMatches(repeatedTerm.body()));
            assertTrue(totalMatches(single.body()) > 0, single.body());
        }
    }

    private String publishedRequirementsRoute(MorpheusHttpServer server) {
        String registration = "{\"workspace\":"
                + http.jsonString(RepositoryRoot.fixture("openspec-basic").toString()) + "}";
        String projectId = http.field(http.postJson(server, "/projects", registration).body(), "projectId");
        assertEquals(200, http.post(server, "/projects/" + projectId + "/sync").status());
        return "/projects/" + projectId + "/requirements?query=";
    }

    private static long connectionsOpened(OperationalRuntime observed) {
        return observed.metrics().snapshot().counters().getOrDefault(SqliteConnectionScope.CONNECTIONS_OPENED, 0L);
    }

    private static int totalMatches(String body) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\"totalMatches\":(\\d+)").matcher(body);
        assertTrue(matcher.find(), body);
        return Integer.parseInt(matcher.group(1));
    }

    private static String terms(int count) {
        return IntStream.range(0, count).mapToObj(index -> "t" + index).collect(Collectors.joining("+"));
    }
}
