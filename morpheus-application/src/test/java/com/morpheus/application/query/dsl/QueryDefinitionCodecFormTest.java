package com.morpheus.application.query.dsl;

import com.morpheus.domain.project.ProjectSpecificationId;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QueryDefinitionCodecFormTest {
    private final QueryDefinitionCodec codec = new QueryDefinitionCodec();

    private static QueryDefinition query(Optional<QueryFilter> filter, List<QuerySort> sort, List<String> projection) {
        return new QueryDefinition(
                new ProjectQueryScope(ProjectSpecificationId.generate()),
                QueryEntityType.REQUIREMENT,
                filter,
                sort,
                new QueryProjection(projection),
                QueryPage.first(10));
    }

    private static String refusal(Runnable decoding) {
        return assertThrows(IllegalArgumentException.class, decoding::run).getMessage();
    }

    private interface Writer {
        void write(DataOutputStream out) throws IOException;
    }

    private static String encoded(Writer writer) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            writer.write(out);
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
    }

    @Test
    void aNegatedFilterRoundTripsThroughTheNotBranch() {
        QueryDefinition negated = query(Optional.of(new QueryNot(QueryPredicate.exists("title"))), List.of(), List.of());

        QueryDefinition decoded = codec.decode(codec.encode(negated));

        assertEquals(negated, decoded);
        assertTrue(decoded.filter().orElseThrow() instanceof QueryNot);
    }

    @Test
    void aDefinitionWithoutAFilterRoundTripsWithAnAbsentFilter() {
        QueryDefinition unfiltered = query(Optional.empty(), List.of(), List.of());

        assertEquals(Optional.empty(), codec.decode(codec.encode(unfiltered)).filter());
    }

    @Test
    void sortKeysAndProjectionFieldsRoundTripInTheirDeclaredOrder() {
        QueryDefinition ordered = query(Optional.empty(),
                List.of(new QuerySort("title", QuerySortDirection.DESC), new QuerySort("key", QuerySortDirection.ASC)),
                List.of("key", "title"));

        QueryDefinition decoded = codec.decode(codec.encode(ordered));

        assertEquals(ordered, decoded);
        assertEquals(List.of("key", "title"), decoded.projection().fields());
        assertEquals("title", decoded.sort().get(0).field());
    }

    @Test
    void aPredicateWithValuesRoundTripsItsValuesInOrder() {
        QueryDefinition withValues = query(
                Optional.of(new QueryPredicate("title", QueryOperator.IN, List.of("b", "a"))), List.of(), List.of());

        assertEquals(List.of("b", "a"), ((QueryPredicate) codec.decode(codec.encode(withValues))
                .filter().orElseThrow()).values());
    }

    @Test
    void theEncodingIsUrlSafeUnpaddedAndDeterministicForOneDefinition() {
        QueryDefinition definition = query(Optional.of(QueryPredicate.exists("title")), List.of(), List.of("title"));

        String first = codec.encode(definition);

        assertEquals(first, codec.encode(definition));
        assertTrue(first.matches("[A-Za-z0-9_-]+"));
    }

    @Test
    void twoDefinitionsThatDifferInTheirPageEncodeDifferently() {
        ProjectQueryScope scope = new ProjectQueryScope(ProjectSpecificationId.generate());
        QueryDefinition first = new QueryDefinition(scope, QueryEntityType.REQUIREMENT, Optional.empty(), List.of(),
                QueryProjection.defaults(), QueryPage.first(10));
        QueryDefinition second = new QueryDefinition(scope, QueryEntityType.REQUIREMENT, Optional.empty(), List.of(),
                QueryProjection.defaults(), QueryPage.first(20));

        assertNotEquals(codec.encode(first), codec.encode(second));
    }

    @Test
    void aBlankOrNullEncodingIsRefusedByName() {
        assertEquals("encoded query definition must not be blank", refusal(() -> codec.decode(null)));
        assertEquals("encoded query definition must not be blank", refusal(() -> codec.decode("   ")));
    }

    @Test
    void anotherCodecVersionIsRefusedWithTheVersionItCarried() throws IOException {
        String future = encoded(out -> out.writeInt(2));

        assertEquals("unsupported query definition codec version: 2", refusal(() -> codec.decode(future)));
    }

    @Test
    void aScopeTagThatNoScopeUsesIsRefused() throws IOException {
        String unknown = encoded(out -> {
            out.writeInt(1);
            out.writeByte(9);
        });

        assertEquals("unsupported query scope tag", refusal(() -> codec.decode(unknown)));
    }

    @Test
    void aFilterTagThatNoFilterUsesIsRefused() throws IOException {
        String unknown = encoded(out -> {
            out.writeInt(1);
            out.writeByte(1);
            out.writeUTF(ProjectSpecificationId.generate().toString());
            out.writeUTF(QueryEntityType.REQUIREMENT.name());
            out.writeBoolean(true);
            out.writeByte(9);
        });

        assertEquals("unsupported query filter tag", refusal(() -> codec.decode(unknown)));
    }

    @Test
    void aPayloadCutShortIsRefusedAsTruncated() throws IOException {
        String truncated = encoded(out -> {
            out.writeInt(1);
            out.writeByte(1);
        });

        assertEquals("encoded query definition is truncated", refusal(() -> codec.decode(truncated)));
    }

    @Test
    void aSortCountPastTheBudgetIsRefusedBeforeItIsRead() throws IOException {
        String oversized = encoded(out -> {
            out.writeInt(1);
            out.writeByte(1);
            out.writeUTF(ProjectSpecificationId.generate().toString());
            out.writeUTF(QueryEntityType.REQUIREMENT.name());
            out.writeBoolean(false);
            out.writeInt(QueryBudgets.MAX_SORT_FIELDS + 1);
        });

        assertEquals("sort count is outside supported bounds: " + (QueryBudgets.MAX_SORT_FIELDS + 1),
                refusal(() -> codec.decode(oversized)));
    }

    @Test
    void aNegativeProjectionCountIsRefused() throws IOException {
        String negative = encoded(out -> {
            out.writeInt(1);
            out.writeByte(1);
            out.writeUTF(ProjectSpecificationId.generate().toString());
            out.writeUTF(QueryEntityType.REQUIREMENT.name());
            out.writeBoolean(false);
            out.writeInt(0);
            out.writeInt(-1);
        });

        assertEquals("projection count is outside supported bounds: -1", refusal(() -> codec.decode(negative)));
    }

    @Test
    void dataAfterTheLastFieldIsRefusedAsTrailing() throws IOException {
        String trailing = encoded(out -> {
            out.writeInt(1);
            out.writeByte(1);
            out.writeUTF(ProjectSpecificationId.generate().toString());
            out.writeUTF(QueryEntityType.REQUIREMENT.name());
            out.writeBoolean(false);
            out.writeInt(0);
            out.writeInt(0);
            out.writeInt(0);
            out.writeInt(10);
            out.writeByte(7);
        });

        assertEquals("encoded query definition contains trailing data", refusal(() -> codec.decode(trailing)));
    }
}
