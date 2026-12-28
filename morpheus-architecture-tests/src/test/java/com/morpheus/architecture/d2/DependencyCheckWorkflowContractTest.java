package com.morpheus.architecture.d2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morpheus.architecture.CoherenceCheck;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.architecture.TextOrder;
import com.morpheus.architecture.WorkflowText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

@CoherenceCheck
class DependencyCheckWorkflowContractTest {

    /**
     * Intent: a scheduled refresh, a push on main and a manual run of {@code security.yml} each keep a concurrency
     * group of their own, and only a pull request is cancelled by a newer run, so a merge never cancels the refresh
     * that would save the database cache. The mechanism is textual because the target is a workflow file.
     */
    @Test
    void aTrustedRunIsNeverCancelledByAnotherTrustedRun() throws IOException {
        String block = WorkflowText.concurrencyBlock(
                Files.readString(RepositoryRoot.locate().resolve(".github/workflows/security.yml")));

        assertTrue(block.contains("group: morpheus-security-${{ github.event_name == 'pull_request' "
                        + "&& github.ref || github.run_id }}\n"),
                "security.yml shares one concurrency group between its schedule and push events: a push on main "
                        + "would cancel the scheduled refresh, and the cache it would have saved. Key the group of "
                        + "every event but pull_request by run: " + block);
        assertTrue(block.contains("cancel-in-progress: ${{ github.event_name == 'pull_request' }}"),
                "security.yml cancels a run for an event other than pull_request, so a schedule or push run can be "
                        + "cancelled by another: " + block);
    }

    @Test
    void trustedUpdateUsesTheApiKeyWhenPresentAndAFreshCacheWhenNoSourceRefreshed() throws IOException {
        String security = Files.readString(RepositoryRoot.locate().resolve(".github/workflows/security.yml"));

        int updateStart = security.indexOf("- name: Update Dependency-Check vulnerability database (trusted events)");
        int saveStart = security.indexOf("- name: Save trusted Dependency-Check database");
        int scanStart = security.indexOf("- name: Run OWASP Dependency-Check scan");
        assertTrue(updateStart >= 0 && saveStart > updateStart && scanStart > saveStart,
                "security workflow must keep trusted update, cache save, then aggregate scan in that order");

        String trustedUpdate = security.substring(updateStart, saveStart);
        assertTrue(trustedUpdate.contains("id: dependency-check-update"),
                "trusted update step must expose whether a database refresh actually occurred");
        assertTrue(trustedUpdate.contains("NVD_API_KEY: ${{ secrets.NVD_API_KEY }}"),
                "trusted updates must still consume the configured GitHub secret when available");
        assertTrue(trustedUpdate.contains("if [[ -n \"${NVD_API_KEY:-}\" ]]"),
                "the secret must be tested before Dependency-Check consumes it");
        assertTrue(trustedUpdate.contains("-DnvdApiKeyEnvironmentVariable=NVD_API_KEY"),
                "a non-empty key must be passed by environment-variable name, never by value");
        assertTrue(trustedUpdate.contains("org.owasp:dependency-check-maven:13.1.0:update-only"),
                "trusted updates with a key must continue to refresh the NVD database");
        assertFalse(trustedUpdate.contains("-DnvdApiKey=${NVD_API_KEY}"),
                "the NVD secret value must never appear on the Maven command line");

        assertTrue(trustedUpdate.contains("# By decision, the anonymous API update is never attempted"),
                "the branch without a key must state that leaving out the anonymous update is a decision");
        assertFalse(trustedUpdate.contains("#8716") || trustedUpdate.contains("not qualified"),
                "the anonymous update is ruled out, so nothing may present it as waiting for an upstream fix or for "
                        + "a qualification");
        assertTrue(trustedUpdate.contains("No trusted Dependency-Check database is available"),
                "missing cache must fail closed when neither source refreshed the database");
        assertTrue(trustedUpdate.contains("Trusted Dependency-Check database is stale"),
                "stale cache must fail closed when neither source refreshed the database");
        assertTrue(trustedUpdate.contains("DEPENDENCY_CHECK_MAX_CACHE_AGE_HOURS"),
                "the trusted fallback must use the same freshness budget as pull-request scans");

        String saveStep = security.substring(saveStart, scanStart);
        assertTrue(saveStep.contains("steps.dependency-check-update.outputs.updated == 'true'"),
                "the workflow must publish a new trusted cache only after a real NVD refresh");
    }

    /**
     * A fail-closed gate that nobody can see coming fails everything at once, with no warning and no diagnosis.
     *
     * <p>The refusal itself is correct and is asserted above; what this test adds is that the refusal is legible.
     * When both refresh sources fail, the workflow can only reuse a cache some earlier trusted event produced. While
     * that cache is fresh nothing looks wrong, and the first visible symptom is every pull request failing
     * simultaneously the moment the freshness budget runs out. Three properties turn that cliff into a slope, and
     * each is pinned here because each is the kind of thing a later edit removes without noticing: the age
     * and remaining margin are published in the job summary along with which path produced the database, an
     * approaching expiry is announced before it fails, and the failure names its own reason so an infrastructure
     * outage cannot be read as a vulnerability.</p>
     */
    @Test
    void databaseFreshnessAndFailureReasonsAreObservableBeforeAndWhenTheyStopTheBuild() throws IOException {
        Path root = RepositoryRoot.locate();
        String security = Files.readString(root.resolve(".github/workflows/security.yml"));
        String report = Files.readString(root.resolve("scripts/report-dependency-check-cache.sh"));
        String classify = Files.readString(root.resolve("scripts/classify-dependency-check-failure.sh"));

        assertTrue(report.contains("GITHUB_STEP_SUMMARY"),
                "cache freshness must reach the job summary, not only the log of a job nobody opens while green");
        assertTrue(report.contains("| Obtained via | ${source_label} |"),
                "the summary must carry a provenance row for its caller to fill; that the caller fills it with "
                        + "what the sentinel recorded rather than with a literal is asserted by "
                        + "theProvenancePublishedOnAPullRequestIsReadFromTheSentinelNotFromALiteral");
        assertTrue(report.contains("| Remaining before expiry |"),
                "the summary must publish the margin left before the freshness budget expires");
        assertTrue(report.contains("| Budget consumed | ${consumed_percent}% |"),
                "the summary must publish how much of the freshness budget is already spent");

        assertTrue(report.contains("if (( age_seconds * 3 >= max_age_seconds * 2 )); then"),
                "an approaching expiry must be announced at two thirds of the budget, not discovered at 100%");
        assertTrue(report.contains("::warning::Dependency-Check database has consumed"),
                "the approaching-expiry alert must be a visible annotation, not a plain log line");

        assertTrue(security.contains("bash ./scripts/report-dependency-check-cache.sh \"${age_seconds}\" "
                        + "\"${refreshed_by:-unknown}\""),
                "pull-request scans must publish the freshness of the cache they were handed, and name where "
                        + "that cache came from rather than how it reached them");
        assertTrue(security.contains("Dependency-Check trusted cache fallback PASS (${age_seconds}s since "
                        + "its last trusted refresh; maximum ${max_age_seconds}s; ${refresh_skipped_because})."),
                "the fallback must say out loud that it refreshed nothing, and which of the two reasons it "
                        + "was; the provenance row carries where the database came from, never why this run "
                        + "renewed nothing");
        assertTrue(security.contains("\"NVD API key refresh\""),
                "a real refresh must be reported through the same summary as the fallback, so the two paths are "
                        + "told apart by what the run says rather than by reading the workflow");

        int staleOccurrences = security.split("MORPHEUS_DEPENDENCY_CHECK_FAILURE=STALE_DATABASE", -1).length - 1;
        assertTrue(staleOccurrences >= 3,
                "every freshness refusal -- missing cache on a pull request, missing cache on a trusted event, "
                        + "and an expired cache -- must name STALE_DATABASE as its reason");
        assertTrue(security.contains("This is an infrastructure failure, not a vulnerability finding"),
                "a stale database must state that it is not a CVE finding");

        assertTrue(classify.contains("VULNERABILITY_THRESHOLD_EXCEEDED")
                        && classify.contains("SCAN_EXECUTION_FAILED"),
                "a scan failure must distinguish a crossed CVSS threshold from an analyzer that never finished");
        assertTrue(classify.contains(
                        "One or more dependencies were identified with vulnerabilities that have a CVSS score "
                                + "greater than or equal to"),
                "the threshold classification must key off what Dependency-Check actually prints when "
                        + "failBuildOnCVSS stops the build, never off a guess");
        assertTrue(classify.contains("is not STALE_DATABASE"),
                "the scan failure summary must state explicitly that it is not the stale-database failure");
        assertTrue(classify.trim().endsWith("exit 1"),
                "classifying a failure must never turn it into a success");

        assertTrue(security.contains(
                        "bash ./scripts/classify-dependency-check-failure.sh \"${log}\" "
                                + "\"product runtime dependencies\"")
                        && security.contains("bash ./scripts/classify-dependency-check-failure.sh \"${log}\" "
                                + "\"build and test dependencies\""),
                "both aggregate scans must classify their own failure");
        assertFalse(security.contains("continue-on-error"),
                "the security workflow must stay fail-closed: naming a failure must not make it survivable");
    }

    /**
     * A summary that names where the scanned database came from is the only continuous evidence that
     * {@code NVD_API_KEY} is still being read.
     *
     * <p>The sentinel has recorded {@code refreshedBy} from the start, and its writer states why: so a summary can
     * name the path without re-deriving it. Nothing read it. All three call sites of the freshness report passed a
     * literal instead, and the pull-request one -- the only summary anyone opens daily -- passed a literal that
     * describes how the database reached the run rather than how it was produced. It said {@code trusted cache
     * restored for this pull request} whether the refresh behind that cache had used the key or not. The key
     * disappearing would therefore have changed nothing visible until the 72h budget expired three days later,
     * under {@code STALE_DATABASE} -- the same reason a legitimately old cache produces.</p>
     *
     * <p>The assertion that should have caught this was green on the wrong subject: it checked that the template
     * {@code | Obtained via | ${source_label} |} existed in the reporting script, while its own message promised
     * that the summary tells an API-key refresh apart from the fallback. A template accepts any string. What
     * follows pins the chain end to end -- the writer records the provenance, the reader re-emits it on the only
     * path the pull-request step reads, and that step extracts it and passes it on -- because a break anywhere
     * along that chain degrades into {@code unknown} without failing anything.</p>
     *
     * <p>Every rule below was broken and its failure observed before this test was accepted, because the
     * assertion it replaces was green on the very literal its message claimed to forbid. Measured on
     * 2026-09-17: removing the extraction line, letting the literal reappear anywhere in the step, renaming the
     * key the writer records, pointing the reader at another key, and deleting the reader OK-path re-emission
     * each failed exactly one assertion. Putting the literal back at the call site, dropping the
     * {@code :-unknown} default, and drifting the API-key label each failed two, the second being in
     * {@link #databaseFreshnessAndFailureReasonsAreObservableBeforeAndWhenTheyStopTheBuild()}.</p>
     */
    @Test
    void theProvenancePublishedOnAPullRequestIsReadFromTheSentinelNotFromALiteral() throws IOException {
        Path root = RepositoryRoot.locate();
        String security = Files.readString(root.resolve(".github/workflows/security.yml"));
        String writer = Files.readString(root.resolve("scripts/write-dependency-check-sentinel.sh"));
        String reader = Files.readString(root.resolve("scripts/read-dependency-check-sentinel.sh"));

        String freshnessStep = section(security,
                "- name: Verify restored Dependency-Check database freshness",
                "- name: Remove stale Dependency-Check update lock");

        assertTrue(freshnessStep.contains(
                        "refreshed_by=\"$(sed -n 's/^refreshedBy=//p' <<< \"${facts}\" | head -n 1)\""),
                "the pull-request path must read the provenance out of the sentinel facts it has already parsed, "
                        + "exactly as it reads the age");
        assertTrue(freshnessStep.contains("bash ./scripts/report-dependency-check-cache.sh \"${age_seconds}\" "
                        + "\"${refreshed_by"),
                "the pull-request summary must publish what the sentinel recorded, passed as the variable it was "
                        + "extracted into");
        assertFalse(freshnessStep.contains("\"trusted cache restored for this pull request\""),
                "a literal at this call site is the defect this test exists for: it states how the database "
                        + "reached this run, which never varies, in the row that must state how it was produced");
        assertTrue(freshnessStep.contains("\"${refreshed_by:-unknown}\""),
                "a sentinel carrying no provenance must publish `unknown`, never an empty cell: an empty cell "
                        + "reads as a broken table, and an unknown is never silently a pass here");

        assertTrue(writer.contains("refreshedBy=${source_label}"),
                "the sentinel must record how the refresh was obtained, or the summary has nothing to name");
        assertTrue(reader.contains("recorded_source=\"$(value_of refreshedBy)\""),
                "the reader must take the provenance from the sentinel key the writer writes");
        int okEmit = reader.indexOf("emit_and_exit OK");
        assertTrue(okEmit >= 0, "the reader must keep an OK path for the pull-request step to read");
        assertTrue(reader.substring(okEmit).contains("\"refreshedBy=${recorded_source}\""),
                "the reader must re-emit the provenance on its OK path, the only path the pull-request summary "
                        + "reads: dropping it degrades that summary to `unknown` in silence");

        String trustedUpdate = section(security,
                "- name: Update Dependency-Check vulnerability database (trusted events)",
                "- name: Save trusted Dependency-Check database");
        assertTrue(trustedUpdate.contains("\"${DEPENDENCY_CHECK_SCHEMA_VERSION}\" \"NVD API key refresh\""),
                "the API-key path must keep writing this exact label into the sentinel: it is the string a later "
                        + "pull-request summary echoes to prove the secret was read");
    }

    /**
     * A provenance the update step cannot have produced is a deviation worth naming and never worth refusing.
     *
     * <p>A refresh performed by the update step carries one of two labels: the API-key refresh or the data-feed
     * refresh. Any other provenance means that something else wrote the sentinel, or that the sentinel carries
     * none.</p>
     *
     * <p>The step warns and lets the scan proceed. Refusing would discard a database that is perfectly readable and
     * still inside its freshness budget -- and that budget already bounds how long the deviation can last. What the
     * step may not do is pass over it in silence: the deviation would then surface only as STALE_DATABASE, the same
     * reason an honestly old cache gives.</p>
     *
     * <p>Each rule below was broken and its failure observed on 2026-09-17: removing the guard, downgrading the
     * annotation to a plain log line, dropping the analyzer and ref from its text, dropping the RT-13 pointer,
     * and adding an {@code exit 1} inside the block each failed exactly one assertion, this one.</p>
     */
    @Test
    void aProvenanceThisBranchCannotHaveProducedIsWarnedAboutAndNeverRefused() throws IOException {
        String security = Files.readString(RepositoryRoot.locate().resolve(".github/workflows/security.yml"));
        String freshnessStep = section(security,
                "- name: Verify restored Dependency-Check database freshness",
                "- name: Remove stale Dependency-Check update lock");

        int deviation = freshnessStep.indexOf(
                "if [[ \"${refreshed_by:-unknown}\" != 'NVD API key refresh' "
                        + "&& \"${refreshed_by:-unknown}\" != 'NVD data feed refresh' ]]; then");
        assertTrue(deviation >= 0,
                "the pull-request step must compare the provenance it publishes against the two labels the update "
                        + "step can write, the API-key refresh and the data-feed refresh");

        String warning = freshnessStep.substring(deviation, freshnessStep.indexOf("\n          fi", deviation));
        assertTrue(warning.contains("::warning::Dependency-Check database was obtained via"),
                "the deviation must be a visible annotation, not a log line in a green job nobody opens");
        assertTrue(warning.contains("${plugin_version:-unknown}")
                        && warning.contains("${refreshed_on_ref:-unknown}"),
                "the annotation must name which analyzer wrote the sentinel and on which ref, because that is "
                        + "where the search for what wrote it starts");
        assertTrue(warning.contains("read the update step of the last trusted run"),
                "the annotation must say what to read next");
        assertFalse(warning.contains("12.2.2") || warning.contains("bootstrapping"),
                "main is the only long-lived branch, so no other branch may be given as the expected origin");
        assertTrue(warning.contains("RT-13"),
                "the annotation must point at the risk it is the standing evidence for");
        assertFalse(warning.contains("exit "),
                "a provenance from elsewhere must never stop the scan: refusing would discard a readable "
                        + "database still inside its freshness budget, which already bounds the deviation");
    }
    /**
     * A refresh that failed is not a refresh -- and it is also not, by itself, a reason to refuse the scan.
     *
     * <p>The budget is the refusal, and it is already there: a database past
     * {@code DEPENDENCY_CHECK_MAX_CACHE_AGE_HOURS} stops every scan, and a database with no sentinel at all
     * stops it too. The no-key branch has always relied on exactly that -- it refreshes nothing, says so, and
     * lets the budget decide. The key branch did not. It ran the refresh as a bare command under an exiting
     * shell, so a key the NVD refuses killed the step outright while a trusted cache 15h old sat unused, and
     * the failure surfaced as a raw Maven error rather than under a MORPHEUS reason. Observed on 2026-09-17:
     * run 35269719882 on {@code develop}, {@code Error updating the NVD Data: Invalid API Key}.</p>
     *
     * <p>An invalid or unactivated key is epistemically the same as an absent one: nothing here refreshed the
     * feed. The two now converge on one handling and stay distinguishable in every message through
     * {@code refresh_skipped_because}. What must not converge is what a failed refresh is allowed to leave
     * behind -- no sentinel, and {@code updated=false}, so nothing downstream can mistake this run for a
     * refresh or publish a cache in its name.</p>
     *
     * <p>Each rule below was broken and its failure observed on 2026-09-17: the refresh back as a bare
     * command, the two causes collapsed into one string, the missing MORPHEUS reason, the literal back in the
     * fallback summary, and the budget refusal removed each failed exactly one assertion. Moving
     * {@code updated=true} out of the success branch failed two, the second in
     * {@link #freshnessIsReadFromARefreshSentinelAndNeverFromAFileModificationTime()}.</p>
     */
    @Test
    void aRefreshThatFailedIsNotARefreshAndIsAlsoNotByItselfARefusal() throws IOException {
        String security = Files.readString(RepositoryRoot.locate().resolve(".github/workflows/security.yml"));
        String trustedUpdate = section(security,
                "- name: Update Dependency-Check vulnerability database (trusted events)",
                "- name: Save trusted Dependency-Check database");

        assertTrue(trustedUpdate.contains("if ./mvnw \\"),
                "the key-path refresh must be a condition, not a bare command: under an exiting shell a "
                        + "refused key kills the step while a perfectly fresh trusted cache sits unused");
        assertTrue(trustedUpdate.contains("refresh_skipped_because='NVD_API_KEY was refused by the NVD'")
                        && trustedUpdate.contains("refresh_skipped_because='NVD_API_KEY is not configured'"),
                "both ways of not refreshing must be named apart, so a run says which one it was instead of "
                        + "leaving it to be inferred from the workflow");
        assertTrue(trustedUpdate.contains("MORPHEUS_DEPENDENCY_CHECK_REFRESH=REFRESH_FAILED"),
                "a refused key must carry a MORPHEUS reason of its own, not surface as a raw Maven error that "
                        + "reads like an analyzer crash");

        String onSuccess = trustedUpdate.substring(
                trustedUpdate.indexOf("update-only 2>&1 | tee \"${update_log}\"; then"),
                trustedUpdate.indexOf("refresh_skipped_because='NVD_API_KEY was refused"));
        assertTrue(onSuccess.contains("write-dependency-check-sentinel.sh")
                        && onSuccess.contains("echo \"updated=true\""),
                "the sentinel and updated=true must stay inside the branch a successful refresh takes, so a "
                        + "failed refresh can neither date a database it did not renew nor publish a cache");

        String fallback = trustedUpdate.substring(
                trustedUpdate.indexOf("if [[ -n \"${refresh_skipped_because}\" ]]"));
        assertTrue(fallback.contains("bash ./scripts/report-dependency-check-cache.sh \"${age_seconds}\" "
                        + "\"${refreshed_by:-unknown}\""),
                "the fallback summary must name the provenance the sentinel recorded, the same rule the "
                        + "pull-request path follows");
        assertTrue(fallback.split(Pattern.quote("exit 1"), -1).length - 1 == 2,
                "the fallback must keep both refusals -- no sentinel at all, and a sentinel past its budget -- "
                        + "because the budget is what refuses, and it is all that refuses");
    }
    /**
     * A failed refresh names the key only when the log says the key was refused.
     *
     * <p>Until 2026-09-22 every non-zero exit of the key-path refresh became "NVD_API_KEY was refused by the
     * NVD" and a warning telling the operator to replace the key: an NVD outage, a 5xx, a quota, a network cut
     * or an unreachable Maven repository all read as a bad key, and the recovery guide had to warn its reader not
     * to believe the annotation before reading the log (finding CI-1). The step now captures its output the way
     * both scan steps of the same file already do, and classifies on the marker the NVD printed when it did
     * refuse the key: {@code Invalid API Key}, run 35269719882 on 2026-09-17. Everything else keeps the same
     * fallback and the same budget, but under a cause that does not accuse the key.</p>
     *
     * <p>Capturing through {@code tee} is only safe under {@code pipefail}: without it the condition would test
     * {@code tee}, which always succeeds, and a failed refresh would write the sentinel and publish a cache.
     * The step sets it explicitly rather than relying on the default {@code shell: bash} flags.</p>
     *
     * <p>Each rule below was broken and its failure observed on 2026-09-22, each failing exactly its own
     * assertion: the single attribution restored (no {@code grep}, one {@code else} naming the key), the other
     * cause renamed to the refused-key string, the generic message told to replace the key, and
     * {@code set -o pipefail} removed. The step itself was also run under {@code bash -eo pipefail} against a
     * stub {@code mvnw} printing the 2026-09-17 marker, a 503, and a success: each took its own branch, and only
     * the success wrote the sentinel and {@code updated=true}.</p>
     */
    @Test
    void aFailedRefreshNamesTheKeyOnlyWhenTheLogSaysTheKeyWasRefused() throws IOException {
        String security = Files.readString(RepositoryRoot.locate().resolve(".github/workflows/security.yml"));
        String trustedUpdate = section(security,
                "- name: Update Dependency-Check vulnerability database (trusted events)",
                "- name: Save trusted Dependency-Check database");

        TextOrder.assertBefore("the trusted update step of security.yml", trustedUpdate,
                "set -o pipefail", "| tee \"${update_log}\"",
                "the refresh output is piped through tee, so the step must set pipefail before it or the "
                        + "condition tests tee and a failed refresh reads as a success");
        assertTrue(trustedUpdate.contains("update_log=\"${RUNNER_TEMP}/dependency-check-update.log\"")
                        && trustedUpdate.contains("| tee \"${update_log}\""),
                "the refresh must keep its own output, the way both scan steps do, or no cause can be read");
        assertTrue(trustedUpdate.contains("grep -qF 'Invalid API Key' \"${update_log}\""),
                "the cause must be read from the refresh log, never assumed from a non-zero exit status");

        int keyRefused = trustedUpdate.indexOf("refresh_skipped_because='NVD_API_KEY was refused by the NVD'");
        int otherCause = trustedUpdate.indexOf(
                "refresh_skipped_because='the NVD refresh failed with NVD_API_KEY configured'");
        int noKey = trustedUpdate.indexOf("refresh_skipped_because='NVD_API_KEY is not configured'");
        assertTrue(keyRefused >= 0 && otherCause > keyRefused && noKey > otherCause,
                "a refused key and any other refresh failure must be two causes, named apart, so a reader "
                        + "tells them apart without opening the log");

        String otherCauseBranch = trustedUpdate.substring(otherCause, noKey);
        assertTrue(otherCauseBranch.contains("MORPHEUS_DEPENDENCY_CHECK_REFRESH=REFRESH_FAILED"),
                "a refresh that failed for another reason is still a failed refresh and keeps the same reason code");
        assertFalse(otherCauseBranch.contains("Replace NVD_API_KEY")
                        || otherCauseBranch.contains("invalid or unactivated"),
                "a failure the log does not attribute to the key must not send anyone to replace a working key");
        assertTrue(trustedUpdate.substring(keyRefused, otherCause).contains("Replace NVD_API_KEY"),
                "a key the NVD did refuse must still say to replace it");
    }
    /**
     * The workflow must scan with the Dependency-Check the repository pins, not a version of its own.
     *
     * <p>The goal coordinates in {@code security.yml} carry the version explicitly, so a POM bump that forgets
     * the workflow leaves CI scanning with a different analyzer than the one the build declares -- and what
     * the workflow assumes of its refresh paths was established for the pinned version. Deriving the expectation from the POM is what keeps
     * the two from drifting apart the way the D2 validators already did.</p>
     */
    @Test
    void everyDependencyCheckInvocationUsesTheVersionTheRootPomPins() throws IOException {
        Path root = RepositoryRoot.locate();
        String pom = Files.readString(root.resolve("pom.xml"));
        String security = Files.readString(root.resolve(".github/workflows/security.yml"));

        Matcher property = Pattern.compile(
                        "<dependency-check\\.maven\\.plugin\\.version>([^<]+)</dependency-check\\.maven\\.plugin\\.version>")
                .matcher(pom);
        assertTrue(property.find(), "the root POM must pin the Dependency-Check version");
        String pinned = property.group(1).trim();

        Matcher invocations = Pattern.compile("dependency-check-maven:([0-9][^:]*):").matcher(security);
        int found = 0;
        while (invocations.find()) {
            assertTrue(pinned.equals(invocations.group(1)),
                    () -> "security.yml invokes Dependency-Check " + invocations.group(1)
                            + " while the root POM pins " + pinned);
            found++;
        }
        assertTrue(found >= 3,
                "security.yml must keep its update-only and both aggregate scans on the pinned version");
    }

    /**
     * The cache key must answer whether this analyzer can read this database, and only the schema decides that.
     *
     * <p>The key used to carry the plugin version, with a restore-key falling back to the previous one. That
     * pair contradicted itself: if the version in the key meant anything the fallback discarded the meaning,
     * and if it meant nothing the key was decoration. Measured rather than assumed, it meant nothing --
     * Dependency-Check 12.2.2 and 13.0.0 both declare {@code data.version=5.6} and ship byte-identical
     * {@code data/initialize.sql} and {@code data/dbStatements.properties}, because upstream changed the schema
     * at 12.2.2 and not at 13.0.0. So the fallback was not the defect it looked like, and the plugin-versioned
     * key was: a routine bump orphaned a readable database, and the fallback added to compensate would have
     * matched an unreadable one just as willingly had the schema really moved.</p>
     *
     * <p>Keyed on the schema the key means exactly one thing, and nothing is left to fall back to: a schema
     * change yields a different key, no match, and an honest cold start. That is also the only outcome a
     * fallback could have produced anyway, since every scan runs {@code -DautoUpdate=false}, under which
     * Dependency-Check refuses a mismatched schema rather than migrating it.</p>
     */
    @Test
    void theTrustedCacheIsKeyedOnTheSchemaVersionAndNeverFallsBackAcrossSchemas() throws IOException {
        Path root = RepositoryRoot.locate();
        String pom = Files.readString(root.resolve("pom.xml"));
        String security = Files.readString(root.resolve(".github/workflows/security.yml"));

        Matcher schema = Pattern.compile(
                        "<dependency-check\\.data\\.version>([^<]+)</dependency-check\\.data\\.version>")
                .matcher(pom);
        assertTrue(schema.find(),
                "the root POM must pin the Dependency-Check H2 schema version the cache key is built from");
        String pinnedSchema = schema.group(1).trim();

        assertTrue(security.contains("DEPENDENCY_CHECK_SCHEMA_VERSION: '" + pinnedSchema + "'"),
                "security.yml must build its cache key from the schema version the root POM pins, so a bump of "
                        + "one cannot silently leave the other behind");

        String expectedKey = "key: dependency-check-schema${{ env.DEPENDENCY_CHECK_SCHEMA_VERSION }}-trusted-"
                + "${{ runner.os }}-${{ github.run_id }}";
        assertTrue(security.split(Pattern.quote(expectedKey), -1).length - 1 == 2,
                "the restore and the save must address the same schema-keyed cache entry");

        for (String line : security.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("key: dependency-check") || trimmed.startsWith("dependency-check-")) {
                assertTrue(trimmed.contains("DEPENDENCY_CHECK_SCHEMA_VERSION"),
                        () -> "every Dependency-Check cache key and restore-key must carry the schema version, "
                                + "so none of them can match a database this analyzer cannot read: " + trimmed);
            }
        }
        assertFalse(Pattern.compile("dependency-check-v[0-9]").matcher(security).find(),
                "no plugin-versioned cache key may survive: the plugin version is not the schema version and "
                        + "does not track it");
    }

    /**
     * Freshness must be a fact a refresh recorded, never an mtime the filesystem happened to leave behind.
     *
     * <p>The previous probe read {@code stat -c %Y} on whichever file {@code find ... -print -quit} reached
     * first, which is neither the database nor the newest file, and compared it to now. Two further mechanisms
     * made that number meaningless even had it picked the right file: {@code actions/cache} restores through
     * tar, which preserves mtimes, so the timestamp describes the last write by Dependency-Check rather than
     * the restore; and an incremental {@code update-only} that rewrites nothing leaves an old mtime on a
     * current database. The 54h age the first freshness report published was that artefact, not an age.</p>
     *
     * <p>The sentinel is written by the refresh itself, so its presence is evidence and its absence is the
     * absence of evidence -- which is not freshness. It carries the writing plugin version, which is what makes
     * a database refreshed by one analyzer and scanned by another visible at runtime instead of silent.</p>
     */
    @Test
    void freshnessIsReadFromARefreshSentinelAndNeverFromAFileModificationTime() throws IOException {
        Path root = RepositoryRoot.locate();
        String security = Files.readString(root.resolve(".github/workflows/security.yml"));
        String writer = Files.readString(root.resolve("scripts/write-dependency-check-sentinel.sh"));
        String reader = Files.readString(root.resolve("scripts/read-dependency-check-sentinel.sh"));

        assertFalse(security.contains("stat -c %Y"),
                "no freshness reading may go through a file modification time");
        assertFalse(security.contains("-print -quit"),
                "no freshness reading may depend on whichever file the directory walk reaches first");

        assertTrue(writer.contains("refreshedAtEpoch=$(date +%s)"),
                "the sentinel must record when the refresh actually completed");
        assertTrue(writer.contains("pluginVersion=${plugin_version}"),
                "the sentinel must record which analyzer refreshed the database, so cross-version reuse is "
                        + "visible at runtime rather than silent");
        assertTrue(writer.contains("schemaVersion=${schema_version}"),
                "the sentinel must record the schema the database was written against");
        assertTrue(writer.contains("sentinel=\"${data_dir}/dependency-check-refresh.sentinel\""),
                "the sentinel must live inside the cached data directory, so it travels with the cache it dates");

        int updateStart = security.indexOf("- name: Update Dependency-Check vulnerability database (trusted events)");
        int saveStart = security.indexOf("- name: Save trusted Dependency-Check database");
        String trustedUpdate = security.substring(updateStart, saveStart);
        String sentinelWrite = "bash ./scripts/write-dependency-check-sentinel.sh";
        String trustedUpdateStep = "the trusted update step of security.yml";
        TextOrder.assertBefore(trustedUpdateStep, trustedUpdate, "org.owasp:dependency-check-maven", sentinelWrite,
                "the sentinel must be written after the refresh it certifies, never before it");
        TextOrder.assertBefore(trustedUpdateStep, trustedUpdate, sentinelWrite, "echo \"updated=true\"",
                "a refresh that publishes a cache must have dated it first, so no cache is ever saved without "
                        + "the sentinel that lets a later run judge its age");

        assertTrue(security.contains("path: target/dependency-check-data"),
                "the cached path must be the data directory the sentinel is written into");

        assertTrue(reader.contains("emit_and_exit MISSING") && reader.contains("emit_and_exit MALFORMED")
                        && reader.contains("emit_and_exit SCHEMA_MISMATCH"),
                "a sentinel that is absent, unusable or written against another schema must each be classified, "
                        + "never collapsed into an age");
        assertTrue(reader.contains("echo \"status=$1\""),
                "status must be the first fact emitted, so a caller that reads only the first line still fails "
                        + "closed rather than reading an age that was never established");

        int freshnessRefusals = security.split(Pattern.quote("if [[ \"${status}\" != 'OK' ]]; then"), -1).length - 1;
        assertTrue(freshnessRefusals == 2,
                "both freshness readings -- the pull-request check and the no-key fallback -- must refuse any "
                        + "status but OK, so a missing sentinel is treated as stale rather than as fresh");
    }

    /**
     * A refresh that did not happen reaches a person before the freshness budget refuses every scan.
     *
     * <p>Every signal the scan job publishes is an annotation on a run that stays green, and a green run notifies
     * nobody; the first thing that reached a person was every pull request failing at once. The alert is a job of its
     * own, after the scan and the upload of its evidence, for three reasons the assertions below pin: it is not the
     * scan job (whose name is a required check of the ruleset, so failing it would put a red check of a required name
     * on the head of main), it is not a new {@code exit 1} in the update step (which must stay a fallback whose only
     * refusals are the missing sentinel and the exhausted budget, see
     * {@link #aRefreshThatFailedIsNotARefreshAndIsAlsoNotByItselfARefusal()}), and it never runs on a pull request,
     * where the budget is already the refusal. The ruleset lives outside the repository, so the four required names
     * below are a copy to be re-read with {@code gh api repos/FTurleque/morpheus-engine/rulesets} when it changes.</p>
     */
    @Test
    void aRefreshThatDidNotHappenRaisesItsOwnAlertAfterTheScanAndNeverUnderARequiredName() throws IOException {
        String security = Files.readString(RepositoryRoot.locate().resolve(".github/workflows/security.yml"));
        int alertStart = security.indexOf("\n  refresh-alert:");
        assertTrue(alertStart > 0, "the alert must be a job of its own");
        String scanJob = security.substring(security.indexOf("\n  dependency-check:"), alertStart);
        String alertJob = security.substring(alertStart);

        assertTrue(alertJob.contains("needs: dependency-check"), "the alert must come after the scan job");
        assertTrue(alertJob.contains("if: always() && github.event_name != 'pull_request'"),
                "the alert must run even when the scan failed, and never on a pull request");
        assertTrue(alertJob.contains("MORPHEUS_DEPENDENCY_CHECK_ALERT=REFRESH_OVERDUE"),
                "the alert must carry a code of its own, distinct from STALE_DATABASE");
        assertTrue(alertJob.contains("exit 1"), "the alert job exists to end failed");
        assertFalse(alertJob.contains("continue-on-error"), "an alert that cannot fail alerts nobody");

        Matcher name = Pattern.compile("(?m)^    name: (.+)$").matcher(alertJob);
        assertTrue(name.find(), "the alert job must name itself");
        for (String required : new String[] {"exact-head (ubuntu-latest)", "exact-head (windows-latest)",
                "dependency-check (ubuntu-latest)", "java (ubuntu-latest)"}) {
            assertFalse(name.group(1).trim().equals(required),
                    "the alert must not carry the name of a required check: " + required);
        }

        String update = section(security, "- name: Update Dependency-Check vulnerability database (trusted events)",
                "- name: Save trusted Dependency-Check database");
        assertFalse(update.contains("REFRESH_OVERDUE"), "the alert must not live in the update step");
        assertTrue(scanJob.contains("refresh_age_seconds: ${{ steps.dependency-check-update.outputs.refresh_age_seconds }}")
                        && scanJob.contains("refresh_cause: ${{ steps.dependency-check-update.outputs.refresh_cause }}")
                        && scanJob.contains("refreshed: ${{ steps.dependency-check-update.outputs.updated }}"),
                "the scan job must publish what the alert reads: whether it refreshed, the age, and the cause");
    }

    /**
     * The alert and the warning cannot disagree about when to worry: both use the same two-thirds expression, held
     * in two files (the reporting script never decides, so the alert's predicate has to sit in the workflow).
     */
    @Test
    void theAlertAndTheWarningShareOneThreshold() throws IOException {
        String security = Files.readString(RepositoryRoot.locate().resolve(".github/workflows/security.yml"));
        String report = Files.readString(RepositoryRoot.locate().resolve("scripts/report-dependency-check-cache.sh"));
        String expression = "(( age_seconds * 3 >= max_age_seconds * 2 ))";
        assertTrue(report.contains(expression), "the warning must keep the two-thirds expression");
        assertTrue(security.contains(expression), "the alert must use the very same expression as the warning");
    }

    /**
     * The alert job only sees runs in which both refresh sources failed. A key the NVD refuses and a key that is gone
     * never clear on their own, and the data feeds, the one source left, have just failed too: waiting for the
     * two-thirds threshold only hands a person the last day of the budget, so the alert names them in the first run
     * that sees them. It matches the causes by the very strings the update step publishes, each followed by the
     * data-feed failure, so a cause reworded in one place and not the other fails here rather than silently falling
     * back to the threshold. The third cause, a key path that failed with the key configured, is the one an NVD
     * outage produces, and it alone waits for the threshold.
     */
    @Test
    void aCauseThatCannotClearByItselfRaisesTheAlertInTheFirstRunThatSeesIt() throws IOException {
        String security = Files.readString(RepositoryRoot.locate().resolve(".github/workflows/security.yml"));
        String update = section(security, "- name: Update Dependency-Check vulnerability database (trusted events)",
                "- name: Save trusted Dependency-Check database");
        String alertJob = security.substring(security.indexOf("\n  refresh-alert:"));

        int immediate = alertJob.indexOf("MORPHEUS_DEPENDENCY_CHECK_ALERT=REFRESH_KEY_UNUSABLE");
        int threshold = alertJob.indexOf("(( age_seconds * 3 >= max_age_seconds * 2 ))");
        assertTrue(immediate > 0, "a cause that cannot clear by itself must carry an alert code of its own");
        assertTrue(threshold > immediate, "the immediate alert must be decided before the two-thirds threshold");

        int caseStart = alertJob.indexOf("case \"${REFRESH_CAUSE:-}\" in");
        assertTrue(caseStart > 0 && caseStart < immediate, "the immediate alert must be selected by the published cause");
        String caseLine = alertJob.substring(caseStart, immediate);
        for (String cause : new String[] {"NVD_API_KEY was refused by the NVD", "NVD_API_KEY is not configured"}) {
            assertTrue(update.contains("refresh_skipped_because='" + cause + "'"),
                    () -> "the update step must publish the cause the alert matches: " + cause);
            assertTrue(caseLine.contains("'" + cause + "; '*"),
                    () -> "the immediate alert must match the published cause, followed by the data-feed failure: "
                            + cause);
        }
        String transientCause = "the NVD refresh failed with NVD_API_KEY configured";
        assertTrue(update.contains("refresh_skipped_because='" + transientCause + "'"),
                "the update step must keep naming the cause an NVD outage produces");
        assertFalse(caseLine.contains(transientCause),
                "a refresh that failed with the key configured may be an outage and must wait for the threshold");
        assertTrue(update.contains(
                        "refresh_skipped_because=\"${refresh_skipped_because}; the NVD data feed refresh failed\""),
                "the cause the alert reads must say that the data feeds failed too, since the alert only fires "
                        + "when neither source renewed the database");
    }

    /**
     * Every code the workflow emits is explained where a maintainer lands when it fires. The codes are read from the
     * workflow, so this test holds no list that could go stale.
     */
    @Test
    void everyDependencyCheckCodeTheWorkflowEmitsIsExplainedInTheRecoveryGuide() throws IOException {
        String security = Files.readString(RepositoryRoot.locate().resolve(".github/workflows/security.yml"));
        String guide = Files.readString(RepositoryRoot.locate().resolve("docs/developer/COLD_START_RECOVERY.md"));
        Matcher codes = Pattern.compile("MORPHEUS_DEPENDENCY_CHECK_[A-Z]+=([A-Z_]+)").matcher(security);
        java.util.Set<String> values = new java.util.TreeSet<>();
        while (codes.find()) {
            values.add(codes.group(1));
        }
        assertTrue(values.size() >= 3, () -> "too few codes found in security.yml: " + values);
        java.util.List<String> unexplained = new java.util.ArrayList<>();
        for (String value : values) {
            if (!guide.contains(value)) {
                unexplained.add(value);
            }
        }
        assertTrue(unexplained.isEmpty(),
                () -> "docs/developer/COLD_START_RECOVERY.md does not mention " + unexplained);
    }

    /**
     * The gate has two refresh sources, so no single secret can stop it.
     *
     * <p>The anonymous NVD API refresh is never attempted, by decision
     * ({@link #theWorkflowRefreshesTheDatabaseFromExactlyTheTwoNamedSources()}), which leaves {@code NVD_API_KEY} as
     * the only possible writer of the trusted sentinel through the API: a refused, revoked or removed key would alone
     * stop every scan 72 hours later (AUD-DEP-07, RT-13). The data-feed path of the same analyzer reads the CVE JSON
     * 2.0 feeds the NVD publishes, needs no key, and never reaches the API client.</p>
     *
     * <p>What is pinned: the data-feed refresh runs whenever the key path did not refresh -- whatever the cause --
     * and before the cache fallback; it never reads the key; a success is a refresh like the other, with the
     * sentinel under its own label and {@code updated=true}, and it says that the gate is down to one source; a
     * failure writes nothing.</p>
     */
    @Test
    void theDataFeedRefreshIsTheSecondSourceWheneverTheKeyPathDidNotRefresh() throws IOException {
        // A Windows checkout carries CRLF; the branch boundary below is located by its line structure.
        String security = Files.readString(RepositoryRoot.locate().resolve(".github/workflows/security.yml"))
                .replace("\r\n", "\n");
        assertTrue(security.contains(
                        "NVD_DATAFEED_URL: 'https://nvd.nist.gov/feeds/json/cve/2.0/nvdcve-2.0-{0}.json.gz'"),
                "the second source must be the CVE JSON 2.0 feeds the NVD itself publishes, declared once");

        String trustedUpdate = section(security,
                "- name: Update Dependency-Check vulnerability database (trusted events)",
                "- name: Save trusted Dependency-Check database");
        String guard = "if [[ -n \"${refresh_skipped_because}\" ]]; then";
        int noKey = trustedUpdate.indexOf("refresh_skipped_because='NVD_API_KEY is not configured'");
        int dataFeed = trustedUpdate.indexOf("\"-DnvdDatafeedUrl=${NVD_DATAFEED_URL}\"");
        int fallback = trustedUpdate.lastIndexOf(guard);
        assertTrue(noKey >= 0 && dataFeed > noKey && fallback > dataFeed,
                "the data-feed refresh must come after every way the key path can fail and before the cache "
                        + "fallback");

        String dataFeedBlock = trustedUpdate.substring(trustedUpdate.lastIndexOf(guard, dataFeed), fallback);
        assertTrue(dataFeedBlock.contains("org.owasp:dependency-check-maven:13.1.0:update-only 2>&1 | tee "
                        + "\"${datafeed_log}\"; then"),
                "the data-feed refresh must be a condition on its own log, like the key path");
        assertFalse(dataFeedBlock.contains("nvdApiKey"),
                "the data-feed refresh must never read the key: it exists for the runs where the key cannot work");

        int failed = dataFeedBlock.indexOf("\n            else\n");
        assertTrue(failed > 0, "a failed data-feed refresh must have its own branch");
        String onSuccess = dataFeedBlock.substring(0, failed);
        String onFailure = dataFeedBlock.substring(failed);
        assertTrue(onSuccess.contains("\"${DEPENDENCY_CHECK_SCHEMA_VERSION}\" \"NVD data feed refresh\"")
                        && onSuccess.contains("echo \"updated=true\"")
                        && onSuccess.contains("refresh_skipped_because=''"),
                "a data-feed refresh that succeeded is a refresh: sentinel under its own label, cache published, "
                        + "no fallback");
        assertTrue(onSuccess.contains("MORPHEUS_DEPENDENCY_CHECK_REFRESH=REFRESHED_FROM_DATA_FEED")
                        && onSuccess.contains("${refresh_skipped_because}"),
                "a run renewed from the data feeds alone must say why the key path did not run, because the gate "
                        + "then has one working source");
        assertFalse(onFailure.contains("write-dependency-check-sentinel.sh") || onFailure.contains("updated=true"),
                "a data-feed refresh that failed must neither date the database nor publish a cache");
        assertTrue(onFailure.contains("MORPHEUS_DEPENDENCY_CHECK_REFRESH=REFRESH_FAILED"),
                "a data-feed refresh that failed keeps the failed-refresh reason code");
    }

    /**
     * Intent: the security workflow has no refresh source other than the two named ones, the NVD API with the key and
     * the NVD data feeds. The anonymous API update is ruled out by decision: it queries the same service, so it survives
     * no outage the other two do not. The mechanism is textual because the target is a workflow file.
     *
     * <p>Every Dependency-Check command written in the workflow is read, with all its goals and whatever the spelling of
     * its version. Only a command whose goals are all {@code aggregate}, with {@code -DautoUpdate=false}, is no refresh:
     * without that option a scan refreshes the database too, from the API and without the key. What is not read: a
     * script the workflow calls, the other workflows, and a command whose coordinates and goal are both variables.</p>
     */
    @Test
    void theWorkflowRefreshesTheDatabaseFromExactlyTheTwoNamedSources() throws IOException {
        assertEquals(List.of(), refreshSourceProblems(securityWorkflow()),
                "security.yml must refresh the database once with NVD_API_KEY, once from the NVD data feeds, and from "
                        + "nowhere else (RT-13)");
    }

    /** Plants each way of adding or losing a source in the real workflow, and expects the command to be named. */
    @Test
    void aRefreshSourceAddedToOrRemovedFromTheWorkflowIsRefusedNamingTheCommand() throws IOException {
        String security = securityWorkflow();
        String fallback = "          if [[ -n \"${refresh_skipped_because}\" ]]; then\n            facts=";
        String anonymous = "./mvnw -Pd2-security org.owasp:dependency-check-maven:13.1.0:update-only";

        assertEquals(List.of("neither the key nor the data feeds: " + anonymous),
                refreshSourceProblems(replaceOnce(security, fallback,
                        "          " + anonymous.replace(" org.owasp", " \\\n            org.owasp") + "\n" + fallback)),
                "an anonymous update after the data feeds");
        assertEquals(List.of("neither the key nor the data feeds: ./mvnw dependency-check:update-only"),
                refreshSourceProblems(replaceOnce(security, fallback,
                        "          true && ./mvnw dependency-check:update-only\n" + fallback)),
                "an anonymous update by the plugin prefix, chained to another command");

        String key = "-DnvdApiKeyEnvironmentVariable=NVD_API_KEY ";
        assertEquals(List.of("2 commands refresh with the key, expected 1"),
                refreshSourceProblems(replaceOnce(security, fallback,
                        "          " + anonymous.replace("org.owasp", key + "org.owasp") + "\n" + fallback)),
                "a second update with the key");
        assertEquals(List.of("0 commands refresh from the data feeds, expected 1",
                        "neither the key nor the data feeds: ./mvnw -Pd2-security \"-DdataDirectory=${data_dir}\" "
                                + "org.owasp:dependency-check-maven:13.1.0:update-only 2>&1"),
                refreshSourceProblems(replaceOnce(security,
                        "              \"-DnvdDatafeedUrl=${NVD_DATAFEED_URL}\" \\\n", "")),
                "the data-feed update that lost its address");

        List<String> scan = refreshSourceProblems(security.replaceFirst(" +-DautoUpdate=false \\\\\\n", ""));
        assertEquals(1, scan.size(), scan::toString);
        assertTrue(scan.getFirst().startsWith("neither the key nor the data feeds: ")
                && scan.getFirst().contains("dependency-check-maven:13.1.0:aggregate"), scan::toString);
    }

    /** Plants the spellings that hide a refresh: a version or a goal that is not a literal, and a second goal. */
    @Test
    void aRefreshIsRefusedHoweverItsVersionAndItsGoalsAreWritten() throws IOException {
        String security = securityWorkflow();
        String fallback = "          if [[ -n \"${refresh_skipped_because}\" ]]; then\n            facts=";
        List<String> hidden = List.of(
                "./mvnw org.owasp:dependency-check-maven:${DEPENDENCY_CHECK_PLUGIN_VERSION}:update-only",
                "./mvnw org.owasp:dependency-check-maven:LATEST:update-only",
                "./mvnw -DautoUpdate=false org.owasp:dependency-check-maven:13.1.0:${goal}",
                "./mvnw -DautoUpdate=false dependency-check:aggregate dependency-check:update-only",
                "./mvnw \"${PLUGIN}:update-only\"",
                "./mvnw \"-Dx=a # b\" dependency-check:update-only");

        List<String> accepted = new ArrayList<>();
        for (String command : hidden) {
            List<String> problems = refreshSourceProblems(
                    replaceOnce(security, fallback, "          " + command + "\n" + fallback));
            if (!problems.equals(List.of("neither the key nor the data feeds: " + command))) {
                accepted.add(command + " -> " + problems);
            }
        }
        assertEquals(List.of(), accepted, "each planted command must be the one problem reported");
    }

    private static String securityWorkflow() throws IOException {
        return Files.readString(RepositoryRoot.locate().resolve(".github/workflows/security.yml"))
                .replace("\r\n", "\n");
    }

    private static String replaceOnce(String text, String target, String replacement) {
        assertEquals(1, text.split(Pattern.quote(target), -1).length - 1,
                () -> "security.yml must hold this text once for the violation to be planted: " + target);
        return text.replace(target, replacement);
    }

    private static List<String> refreshSourceProblems(String workflow) {
        String commands = workflow.replaceAll("(?m)^\\s*#.*$|\\s#[^\"'\\n]*$", "").replaceAll("\\\\\\n\\s*", "");
        Pattern coordinates = Pattern.compile("\\S*dependency-check(?:-maven)?:\\S+|\\S*:update-only\\S*");
        int withTheKey = 0;
        int fromTheDataFeeds = 0;
        List<String> neither = new ArrayList<>();
        for (String command : commands.split("\\n|&&|\\|\\|?|;")) {
            List<String> goals = coordinates.matcher(command).results()
                    .map(found -> found.group().replaceAll("[\"']", ""))
                    .map(found -> found.substring(found.lastIndexOf(':') + 1))
                    .toList();
            boolean scansOnly = goals.stream().allMatch("aggregate"::equals) && command.contains("-DautoUpdate=false");
            if (goals.isEmpty() || scansOnly) {
                continue;
            }
            if (command.contains("-DnvdApiKeyEnvironmentVariable=NVD_API_KEY")) {
                withTheKey++;
            } else if (command.contains("\"-DnvdDatafeedUrl=${NVD_DATAFEED_URL}\"")) {
                fromTheDataFeeds++;
            } else {
                neither.add("neither the key nor the data feeds: "
                        + command.strip().replaceFirst("^(?:run: |if )", ""));
            }
        }
        List<String> problems = new ArrayList<>();
        if (withTheKey != 1) {
            problems.add(withTheKey + " commands refresh with the key, expected 1");
        }
        if (fromTheDataFeeds != 1) {
            problems.add(fromTheDataFeeds + " commands refresh from the data feeds, expected 1");
        }
        problems.addAll(neither);
        return problems;
    }

    /**
     * sqlite-jdbc stays identified as the SQLite engine it embeds, whatever the history of the database.
     *
     * <p>A database built from scratch by Dependency-Check 13.0.0 files {@code cpe:/a:sqlite:sqlite} under the native
     * ecosystem, and the CPE analyzer drops a CPE whose ecosystem differs from the dependency's: the driver JAR is then
     * identified as {@code sqlite_jdbc} only, and a CVE of the engine never reaches the CVSS gate (AUD-DEP-27, RT-13).
     * Sqlite evidence on the JAR cannot help: it already has some, from its package names. The hints file gives the
     * vendor, the product and the driver version to the native libraries extracted from the JAR, which are not Java
     * dependencies. Measured on 2026-11-03 against a database rebuilt from the NVD data feeds on 2026-10-28: without
     * the hint the product report carries no {@code sqlite:sqlite} identifier, with it the extracted
     * {@code sqlitejdbc.dll} carries {@code cpe:2.3:a:sqlite:sqlite:3.53.4.0}.</p>
     *
     * <p>What is pinned: the hint matches the libraries extracted from the driver and neither MORPHEUS code nor the
     * driver JAR; it adds the {@code sqlite} vendor and product and a version equal to {@code <sqlite-jdbc.version>}
     * (without a version the analyzer builds no CPE, and a stale one names another engine); both scan profiles load
     * it; every aggregate scan runs one of them and none replaces the file; and the workflow reads the product report
     * after both scans with the check that fails when the identification is gone.</p>
     */
    @Test
    void theSqliteEngineEmbeddedBySqliteJdbcIsIdentifiedWhateverTheHistoryOfTheDatabase() throws Exception {
        Path root = RepositoryRoot.locate();
        String pom = Files.readString(root.resolve("pom.xml"));
        String security = Files.readString(root.resolve(".github/workflows/security.yml")).replace("\r\n", "\n");

        Matcher driverVersion = Pattern.compile("<sqlite-jdbc\\.version>([^<]+)</sqlite-jdbc\\.version>").matcher(pom);
        assertTrue(driverVersion.find(), "the root POM must pin the sqlite-jdbc version");
        String version = driverVersion.group(1).trim();

        Path hintsPath = root.resolve("config/dependency-check-hints.xml");
        assertTrue(Files.isRegularFile(hintsPath), "config/dependency-check-hints.xml must exist");
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document hints = factory.newDocumentBuilder().parse(hintsPath.toFile());

        String extractedWindows = "sqlite-jdbc-" + version + ".jar: sqlitejdbc.dll";
        String extractedLinux = "sqlite-jdbc-" + version + ".jar: libsqlitejdbc.so";
        boolean pinned = false;
        NodeList hintNodes = hints.getElementsByTagNameNS("*", "hint");
        for (int index = 0; index < hintNodes.getLength(); index++) {
            Element hint = (Element) hintNodes.item(index);
            NodeList fileNames = hint.getElementsByTagNameNS("*", "fileName");
            boolean matchesTheExtractedLibraries = false;
            for (int at = 0; at < fileNames.getLength(); at++) {
                Element fileName = (Element) fileNames.item(at);
                assertTrue("true".equals(fileName.getAttribute("regex")),
                        "a fileName given of the hints file is a regular expression");
                Pattern pattern = Pattern.compile(fileName.getAttribute("contains"));
                assertFalse(pattern.matcher("morpheus-store-sqlite-1.2.1.jar").matches()
                                || pattern.matcher("sqlite-jdbc-" + version + ".jar").matches(),
                        "the sqlite hint must reach neither MORPHEUS code nor the driver JAR, whose Java ecosystem "
                                + "makes the analyzer drop the native sqlite CPE anyway");
                matchesTheExtractedLibraries |= pattern.matcher(extractedWindows).matches()
                        && pattern.matcher(extractedLinux).matches();
            }
            if (!matchesTheExtractedLibraries) {
                continue;
            }
            Map<String, String> added = new TreeMap<>();
            NodeList evidence = ((Element) hint.getElementsByTagNameNS("*", "add").item(0))
                    .getElementsByTagNameNS("*", "evidence");
            for (int at = 0; at < evidence.getLength(); at++) {
                Element item = (Element) evidence.item(at);
                added.put(item.getAttribute("type"), item.getAttribute("value"));
            }
            assertTrue("sqlite".equals(added.get("vendor")) && "sqlite".equals(added.get("product")),
                    () -> "the hint must add the sqlite vendor and product to the extracted libraries: " + added);
            assertTrue(version.equals(added.get("version")),
                    () -> "the hint must add the driver version " + version + " (<sqlite-jdbc.version>): without a "
                            + "version the analyzer builds no CPE, and another one names another engine; found "
                            + added.get("version"));
            pinned = true;
        }
        assertTrue(pinned, "config/dependency-check-hints.xml must carry a hint for the native libraries extracted "
                + "from the sqlite-jdbc JAR (" + extractedWindows + ", " + extractedLinux + ")");

        String hintsFile = "<hintsFile>${maven.multiModuleProjectDirectory}/config/dependency-check-hints.xml"
                + "</hintsFile>";
        for (String profile : new String[] {"d2-security", "d2-security-tests"}) {
            int start = pom.indexOf("<id>" + profile + "</id>");
            assertTrue(start >= 0, () -> "the root POM must declare the " + profile + " profile");
            String block = pom.substring(start, pom.indexOf("</profile>", start));
            assertTrue(block.contains(hintsFile), () -> "the " + profile + " profile must load the hints file");
        }

        Matcher steps = Pattern.compile("(?ms)^      - name: ([^\\n]+)\\n(.*?)(?=^      - name: |\\z)")
                .matcher(security);
        int scans = 0;
        while (steps.find()) {
            String name = steps.group(1);
            String step = steps.group(2);
            if (step.contains("dependency-check-maven:13.1.0:aggregate")) {
                scans++;
                assertTrue(step.contains("-Pd2-security"),
                        () -> "the aggregate scan \"" + name + "\" must run a profile that loads the hints file");
            }
        }
        assertTrue(scans >= 2, "security.yml must keep its two aggregate scans");
        assertFalse(security.contains("-DhintsFile") || security.contains("-Dodc.hintsFile"),
                "no invocation may replace the hints file the profiles load");

        String verify = "- name: Verify that sqlite-jdbc is identified as the SQLite engine it embeds";
        String check = section(security, verify, "- name: Upload dependency-check evidence");
        TextOrder.assertBefore("security.yml", security,
                "- name: Run OWASP Dependency-Check scan over build and test dependencies", verify,
                "the identification check reads the product report once both scans have run");
        assertTrue(check.contains("run: python3 scripts/check-dependency-check-sqlite-identification.py "
                        + "target/d2-security/dependency-check-report.json"),
                "the identification check must read the product report");
        assertFalse(check.contains("if:"), "the identification check must run whenever the scans succeeded");

        String script = Files.readString(root.resolve("scripts/check-dependency-check-sqlite-identification.py"));
        assertTrue(script.contains("MORPHEUS_DEPENDENCY_CHECK_FAILURE=SQLITE_ENGINE_NOT_IDENTIFIED")
                        && script.contains("ENGINE_CPE_PREFIX = \"cpe:2.3:a:sqlite:sqlite:\""),
                "the check must name its failure and look for the engine CPE");
    }

    private static String section(String workflow, String from, String to) {
        int start = workflow.indexOf(from);
        int end = workflow.indexOf(to);
        assertTrue(start >= 0 && end > start,
                () -> "security.yml must keep the step \"" + from + "\" before the step \"" + to + "\"");
        return workflow.substring(start, end);
    }
}
