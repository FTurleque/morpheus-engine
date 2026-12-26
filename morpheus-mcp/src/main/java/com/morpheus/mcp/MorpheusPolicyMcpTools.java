package com.morpheus.mcp;

import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.policy.PolicyAuditPage;
import com.morpheus.application.policy.PolicyBudgets;
import com.morpheus.application.policy.PolicyConfiguration;
import com.morpheus.application.policy.PolicyConflictException;
import com.morpheus.application.policy.PolicyIds;
import com.morpheus.application.policy.PolicyPublicViews;
import com.morpheus.application.policy.PolicyRule;
import com.morpheus.application.policy.PolicyScope;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.query.dsl.QueryDefinitionCodec;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.portfolio.PortfolioId;
import com.morpheus.domain.project.ProjectSpecificationId;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import static com.morpheus.mcp.SharedToolProperties.names;
import static com.morpheus.mcp.SharedToolProperties.scopeId;
import static com.morpheus.mcp.SharedToolProperties.scopeKind;

/** Strict M25 MCP policy tools delegating all semantics to shared application services. */
public final class MorpheusPolicyMcpTools implements McpToolFamily {
    static final String CREATE = "create_policy_pack";
    static final String LIST = "list_policy_packs";
    static final String GET = "get_policy_pack";
    static final String VERSIONS = "list_policy_pack_versions";
    static final String UPDATE = "update_policy_pack";
    static final String ACTIVATE = "activate_policy_pack";
    static final String DEACTIVATE = "deactivate_policy_pack";
    static final String PUT_OVERRIDE = "put_policy_override";
    static final String LIST_OVERRIDES = "list_policy_overrides";
    static final String EVALUATE = "evaluate_policies";
    static final String DRY_RUN = "dry_run_policy_pack";
    static final String AUDIT = "get_policy_audit";

    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final CanonicalJsonSerializer json = new CanonicalJsonSerializer();
    private final QueryDefinitionCodec queryCodec = new QueryDefinitionCodec();

    public MorpheusPolicyMcpTools(Path databasePath, OperationalRecorder recorder) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    /**
     * The versions and the audit records of a pack only ever grow (one version per update, one record per configuration
     * change), so the tools that list them take a page; {@code get_policy_pack} shares the identifier and does not.
     */
    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(
                write(CREATE, "Create one versioned provider-neutral policy pack.",
                        List.of(name(), rulesProperty(), actor(), reason()),
                        "name", "rules", "actor", "reason"),
                read(LIST, "List policy pack identities and current registry metadata.", List.of()),
                read(GET, "Read one policy pack by stable identity.", List.of(packId()), "id"),
                read(VERSIONS, "List immutable versions of one policy pack, oldest first, one page at a time (offset, limit; default 50, maximum 100).",
                        List.of(packId(), PageArguments.offset(), PageArguments.limit()),
                        "id"),
                write(UPDATE, "CAS-update a policy pack by creating a new immutable version.",
                        List.of(
                                packId(),
                                McpToolProperty.integer("expectedRevision",
                                        "Current revision of the pack, as get_policy_pack returns it; another value is "
                                                + "refused as stale.",
                                        1),
                                name(), rulesProperty(), actor(), reason()),
                        "id", "expectedRevision", "name", "rules", "actor", "reason"),
                write(ACTIVATE, "Explicitly activate one immutable policy version in a project or portfolio scope.",
                        List.of(
                                packId(), versionId(), scopeKind(), scopeId(),
                                McpToolProperty.integer("expectedRevision",
                                        "Revision of the pack's activation in this scope, as list_policy_activations "
                                                + "returns it, or 0 when the pack is not active there; another value is "
                                                + "refused as stale.",
                                        0),
                                actor(), reason()),
                        "id", "versionId", "scopeKind", "scopeId", "expectedRevision", "actor", "reason"),
                write(DEACTIVATE, "CAS-deactivate one policy pack from a scope.",
                        List.of(
                                packId(), scopeKind(), scopeId(),
                                McpToolProperty.integer("expectedRevision",
                                        "Revision of the pack's activation in this scope, as list_policy_activations "
                                                + "returns it; another value is refused as stale.",
                                        1),
                                actor(), reason()),
                        "id", "scopeKind", "scopeId", "expectedRevision", "actor", "reason"),
                write(PUT_OVERRIDE, "Create or CAS-update one explicit audited policy override.",
                        List.of(
                                packId(),
                                McpToolProperty.nonEmptyText("ruleId",
                                        "Rule identifier (UUID): the id of a rule in the version active in this scope, as "
                                                + "list_policy_pack_versions returns it."),
                                McpToolProperty.oneOf("mode",
                                        "Decision given to the rule whatever it observes: DISABLE gives PASS, FORCE_WARN "
                                                + "gives WARN, FORCE_BLOCK gives BLOCK.",
                                        List.of("DISABLE", "FORCE_WARN", "FORCE_BLOCK")),
                                scopeKind(), scopeId(),
                                McpToolProperty.integer("expectedRevision",
                                        "Revision of the existing override, as list_policy_overrides returns it, or 0 to "
                                                + "create one; another value is refused as stale.",
                                        0),
                                actor(), reason()),
                        "id", "ruleId", "mode", "scopeKind", "scopeId", "expectedRevision", "actor", "reason"),
                read(LIST_OVERRIDES, "List policy overrides for one explicit scope.",
                        List.of(scopeKind(), scopeId()),
                        "scopeKind", "scopeId"),
                read(EVALUATE, "Evaluate active policies read-only for one explicit scope.",
                        List.of(
                                scopeKind(), scopeId(),
                                McpToolProperty.nonEmptyText("id",
                                        "Policy pack identifier (UUID) returned by list_policy_activations, to evaluate "
                                                + "that pack only; absent evaluates every pack active in the scope.")),
                        "scopeKind", "scopeId"),
                read(DRY_RUN, "Dry-run one policy version without activation or mutation.",
                        List.of(packId(), versionId(), scopeKind(), scopeId()),
                        "id", "versionId", "scopeKind", "scopeId"),
                read(AUDIT, "Read immutable policy configuration audit records, oldest first, one page at a time (offset, limit; default 50, maximum 100).",
                        List.of(packId(), PageArguments.offset(), PageArguments.limit()),
                        "id"));
    }

    @Override
    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        return definitions().stream().map(this::tool).toList();
    }

    private static McpToolDefinition read(
            String name, String description, List<McpToolProperty> properties, String... required) {
        return new McpToolDefinition(
                name, description, properties, List.of(required), McpToolIntent.READ, McpToolProfile.ALL);
    }

    private static McpToolDefinition write(
            String name, String description, List<McpToolProperty> properties, String... required) {
        return new McpToolDefinition(
                name, description, properties, List.of(required), McpToolIntent.WRITE, McpToolProfile.ALL);
    }

    private McpServerFeatures.SyncToolSpecification tool(McpToolDefinition definition) {
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(definition.toTool())
                .callHandler((exchange, request) -> call(definition.name(), request.arguments()))
                .build();
    }

    private McpSchema.CallToolResult call(String toolName, Map<String, Object> rawArguments) {
        try {
            Map<String, Object> arguments = McpArguments.orEmpty(rawArguments);
            try (MorpheusMcpRuntime runtime = new MorpheusMcpRuntime(databasePath, recorder)) {
                Object result = switch (toolName) {
                    case CREATE -> PolicyPublicViews.definition(runtime.registry().create(
                            McpArguments.requiredString(arguments, "name"), rules(arguments),
                            McpArguments.requiredString(arguments, "actor"), McpArguments.requiredString(arguments, "reason")));
                    case LIST -> PolicyPublicViews.definitions(runtime.registry().list());
                    case GET -> PolicyPublicViews.definition(runtime.registry().get(pack(arguments)));
                    case VERSIONS -> PageArguments.slice(
                            arguments, () -> runtime.registry().versions(pack(arguments)), PolicyPublicViews::version);
                    case UPDATE -> PolicyPublicViews.definition(runtime.registry().update(
                            pack(arguments), McpArguments.requiredInteger(arguments, "expectedRevision", 1, Long.MAX_VALUE),
                            McpArguments.requiredString(arguments, "name"), rules(arguments),
                            McpArguments.requiredString(arguments, "actor"), McpArguments.requiredString(arguments, "reason")));
                    case ACTIVATE -> PolicyPublicViews.activation(runtime.registry().activate(
                            scope(arguments), pack(arguments), PolicyIds.VersionId.parse(McpArguments.requiredString(arguments, "versionId")),
                            McpArguments.requiredInteger(arguments, "expectedRevision", 0, Long.MAX_VALUE),
                            McpArguments.requiredString(arguments, "actor"), McpArguments.requiredString(arguments, "reason")));
                    case DEACTIVATE -> {
                        runtime.registry().deactivate(
                                scope(arguments), pack(arguments), McpArguments.requiredInteger(arguments, "expectedRevision", 1, Long.MAX_VALUE),
                                McpArguments.requiredString(arguments, "actor"), McpArguments.requiredString(arguments, "reason"));
                        yield Map.of("deactivated", true);
                    }
                    case PUT_OVERRIDE -> PolicyPublicViews.override(runtime.registry().putOverride(
                            scope(arguments), pack(arguments), PolicyIds.RuleId.parse(McpArguments.requiredString(arguments, "ruleId")),
                            PolicyConfiguration.OverrideMode.valueOf(McpArguments.requiredString(arguments, "mode").toUpperCase(Locale.ROOT)),
                            McpArguments.requiredInteger(arguments, "expectedRevision", 0, Long.MAX_VALUE),
                            McpArguments.requiredString(arguments, "actor"), McpArguments.requiredString(arguments, "reason")));
                    case LIST_OVERRIDES -> PolicyPublicViews.overrides(runtime.registry().overrides(scope(arguments)));
                    case EVALUATE -> {
                        PolicyScope evaluationScope = scope(arguments);
                        Optional<String> packId = McpArguments.optionalString(arguments, "id");
                        if (packId.isPresent()) {
                            yield PolicyPublicViews.report(runtime.evaluation().evaluatePack(
                                    evaluationScope, PolicyIds.PackId.parse(packId.orElseThrow())));
                        }
                        yield PolicyPublicViews.governance(runtime.evaluation().evaluate(evaluationScope));
                    }
                    case DRY_RUN -> PolicyPublicViews.report(runtime.evaluation().dryRun(
                            scope(arguments), pack(arguments), PolicyIds.VersionId.parse(McpArguments.requiredString(arguments, "versionId"))));
                    case AUDIT -> {
                        PolicyAuditPage page = runtime.registry().audit(pack(arguments), PageArguments.request(arguments));
                        yield PagedEnvelope.page(
                                page.pageRequest(), page.totalMatches(), page.hasMore(),
                                page.items().stream().map(PolicyPublicViews::audit).toList());
                    }
                    default -> throw new IllegalArgumentException("unknown M25 MCP tool: " + toolName);
                };
                return McpSchema.CallToolResult.builder()
                        .addTextContent(json.toJson(result))
                        .isError(false)
                        .build();
            }
        } catch (IllegalArgumentException | IllegalStateException | KnowledgeStoreException | PolicyConflictException expected) {
            return McpToolFailure.result(expected);
        }
    }

    private List<PolicyRule> rules(Map<String, Object> arguments) {
        Object raw = arguments.get("rules");
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException("rules must be a non-empty array");
        }
        if (list.size() > PolicyBudgets.MAX_RULES_PER_PACK) {
            throw new IllegalArgumentException("rules exceeds maximum " + PolicyBudgets.MAX_RULES_PER_PACK);
        }
        List<PolicyRule> result = new ArrayList<>(list.size());
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> rawRule)) {
                throw new IllegalArgumentException("rules must contain objects");
            }
            Map<String, Object> rule = McpArguments.nestedObject(rawRule, "rules");
            PolicyIds.RuleId id = McpArguments.optionalString(rule, "id").map(PolicyIds.RuleId::parse).orElseGet(PolicyIds.RuleId::generate);
            PolicyRule.Kind kind = PolicyRule.Kind.valueOf(McpArguments.requiredString(rule, "kind").toUpperCase(Locale.ROOT));
            PolicyRule.Severity severity = PolicyRule.Severity.valueOf(McpArguments.requiredString(rule, "severity").toUpperCase(Locale.ROOT));
            PolicyRule.Config config = switch (kind) {
                case CONSTRAINT_GUARD -> new PolicyRule.ConstraintGuard(
                        ChangeId.parse(McpArguments.requiredString(rule, "changeId")),
                        ChangeLifecycleState.valueOf(McpArguments.requiredString(rule, "targetState").toUpperCase(Locale.ROOT)));
                case LIFECYCLE_GUARD -> new PolicyRule.LifecycleGuard(
                        ChangeId.parse(McpArguments.requiredString(rule, "changeId")),
                        ChangeLifecycleState.valueOf(McpArguments.requiredString(rule, "sourceState").toUpperCase(Locale.ROOT)),
                        ChangeLifecycleState.valueOf(McpArguments.requiredString(rule, "targetState").toUpperCase(Locale.ROOT)));
                case QUALITY_THRESHOLD -> new PolicyRule.QualityThreshold(
                        PolicyRule.QualityMetric.valueOf(McpArguments.requiredString(rule, "qualityMetric").toUpperCase(Locale.ROOT)),
                        PolicyRule.Comparison.valueOf(McpArguments.requiredString(rule, "comparison").toUpperCase(Locale.ROOT)),
                        McpArguments.requiredFiniteNumber(rule, "threshold"));
                case QUERY_ASSERTION -> new PolicyRule.QueryAssertion(
                        queryCodec.decode(McpArguments.requiredString(rule, "queryDefinition")),
                        PolicyRule.Comparison.valueOf(McpArguments.requiredString(rule, "comparison").toUpperCase(Locale.ROOT)),
                        McpArguments.requiredInteger(rule, "expectedCount", 0, Long.MAX_VALUE));
            };
            result.add(new PolicyRule(id, McpArguments.requiredString(rule, "description"), kind, severity, config));
        }
        return List.copyOf(result);
    }


    private PolicyIds.PackId pack(Map<String, Object> arguments) {
        return PolicyIds.PackId.parse(McpArguments.requiredString(arguments, "id"));
    }

    private PolicyScope scope(Map<String, Object> arguments) {
        String kind = McpArguments.requiredString(arguments, "scopeKind").toUpperCase(Locale.ROOT);
        String id = McpArguments.requiredString(arguments, "scopeId");
        return switch (kind) {
            case "PROJECT" -> new PolicyScope.Project(ProjectSpecificationId.parse(id));
            case "PORTFOLIO" -> new PolicyScope.Portfolio(PortfolioId.parse(id));
            default -> throw new IllegalArgumentException("scopeKind must be PROJECT or PORTFOLIO");
        };
    }

    private static McpToolProperty packId() {
        return McpToolProperty.nonEmptyText("id",
                "Policy pack identifier (UUID) returned by list_policy_packs or create_policy_pack.");
    }

    private static McpToolProperty versionId() {
        return McpToolProperty.nonEmptyText("versionId",
                "Identifier (UUID) of one version of that pack: the versionId returned by list_policy_pack_versions, "
                        + "not its number.");
    }

    private static McpToolProperty name() {
        return McpToolProperty.nonEmptyText("name", "Name of the pack.", PolicyBudgets.MAX_PACK_NAME);
    }

    private static McpToolProperty actor() {
        return McpToolProperty.nonEmptyText("actor",
                "Who makes this change, kept in the policy audit; " + PolicyBudgets.MAX_ACTOR + " characters at most.");
    }

    private static McpToolProperty reason() {
        return McpToolProperty.nonEmptyText("reason",
                "Why this change is made, kept in the policy audit; " + PolicyBudgets.MAX_REASON
                        + " characters at most.");
    }

    private static McpToolProperty rulesProperty() {
        List<McpToolProperty> rule = List.of(
                McpToolProperty.nonEmptyText("id",
                        "Rule identifier (UUID) to keep from a previous version, as list_policy_pack_versions returns "
                                + "it; absent for a new rule, which receives one."),
                McpToolProperty.nonEmptyText("description",
                        "What the rule requires, in words.", PolicyBudgets.MAX_RULE_DESCRIPTION),
                McpToolProperty.oneOf("kind",
                        "What the rule checks, which decides the other fields it needs. CONSTRAINT_GUARD: no constraint "
                                + "blocks the change from targetState (changeId, targetState). LIFECYCLE_GUARD: the "
                                + "transition is allowed (changeId, sourceState, targetState). QUALITY_THRESHOLD: a "
                                + "project metric meets a threshold (qualityMetric, comparison, threshold). "
                                + "QUERY_ASSERTION: a query returns an expected number of rows (queryDefinition, "
                                + "comparison, expectedCount). The first three do not apply to a PORTFOLIO scope.",
                        List.of("CONSTRAINT_GUARD", "LIFECYCLE_GUARD", "QUALITY_THRESHOLD", "QUERY_ASSERTION")),
                McpToolProperty.oneOf("severity",
                        "Decision when the rule fails: BLOCKER gives BLOCK, INFO and WARNING give WARN.",
                        List.of("INFO", "WARNING", "BLOCKER")),
                McpToolProperty.nonEmptyText("changeId",
                        "Change identifier (UUID) returned by list_changes. Required by CONSTRAINT_GUARD and "
                                + "LIFECYCLE_GUARD."),
                McpToolProperty.nonEmptyText("sourceState",
                        "Lifecycle state the change leaves, different from targetState. Required by LIFECYCLE_GUARD; "
                                + "same values as targetState."),
                McpToolProperty.nonEmptyText("targetState",
                        "Lifecycle state the change enters. Required by CONSTRAINT_GUARD and LIFECYCLE_GUARD. One of "
                                + names(ChangeLifecycleState.values()) + "."),
                McpToolProperty.nonEmptyText("qualityMetric",
                        "Metric of the project's ACTIVE snapshot. Required by QUALITY_THRESHOLD. One of "
                                + names(PolicyRule.QualityMetric.values()) + "."),
                McpToolProperty.oneOf("comparison",
                        "How the observed value must compare with threshold or expectedCount for the rule to pass: GTE "
                                + "means observed >= expected. Required by QUALITY_THRESHOLD and QUERY_ASSERTION.",
                        List.of("EQ", "NE", "LT", "LTE", "GT", "GTE")),
                new McpToolProperty("threshold",
                        "Value the metric is compared with; from 0 to 100 for a _PERCENT metric. Required by "
                                + "QUALITY_THRESHOLD.",
                        Map.of("type", "number")),
                McpToolProperty.nonEmptyText("queryDefinition",
                        "Query in the encoded form (URL-safe Base64) MORPHEUS stores, not filter text, SQL or JSON; no "
                                + "MCP tool returns one. Required by QUERY_ASSERTION, whose scope it must share."),
                McpToolProperty.integer("expectedCount",
                        "Number of rows the query result is compared with. Required by QUERY_ASSERTION.", 0));
        return new McpToolProperty("rules",
                "Every rule of the pack, " + PolicyBudgets.MAX_RULES_PER_PACK + " at most; an update replaces them all.",
                PayloadMap.of(
                        "type", "array",
                        "minItems", 1,
                        "maxItems", PolicyBudgets.MAX_RULES_PER_PACK,
                        "items", McpToolDefinition.objectSchema(rule, List.of("description", "kind", "severity"))));
    }
}
