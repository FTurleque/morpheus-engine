package com.morpheus.application.read;

import com.morpheus.application.files.SafeWorkspaceFileResolver;
import com.morpheus.application.files.WorkspaceFileTooLargeException;
import com.morpheus.application.files.WorkspaceRelativePathText;
import com.morpheus.application.files.WorkspaceUtf8Document;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.provider.ProviderId;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Shared fail-closed work budget for provider-owned specification ingestion. */
public record ProviderIngestionBudget(
        long maxDocumentBytes,
        int maxFiles,
        long maxAggregateBytes,
        int maxLines,
        int maxBlocks,
        int maxEntities,
        int maxEvidenceBytes) {

    /**
     * The bounds every provider reads under.
     *
     * <p>The evidence bound is qualified on measured corpora. Measured on 2026-12-26 on three real OpenSpec workspaces,
     * read in full with every cited line counted once per file and their archived changes included, the largest cites
     * 5 201 825 bytes, most of them from 258 archived changes: 41 % of the bound. The declared margin is half of the
     * bound: a corpus that cites more than half of it lies beyond what was qualified, and a read beyond the bound is
     * refused. The other bounds are not qualified this way: the same corpus holds 72 % of the bound on lines.</p>
     *
     * <p>A provider that reads an archive opens a second session with these bounds for it, so that the measured total
     * is split over two sessions and an archive that grows takes no room from the current content.</p>
     */
    public static final ProviderIngestionBudget DEFAULT = new ProviderIngestionBudget(
            1L * 1024 * 1024,
            2_000,
            32L * 1024 * 1024,
            100_000,
            100_000,
            100_000,
            12 * 1024 * 1024);

    /** The name of the session that counts the current content, as a warning says it. */
    public static final String CURRENT_SESSION = "current";

    public ProviderIngestionBudget {
        requirePositive(maxDocumentBytes, "maxDocumentBytes");
        requirePositive(maxFiles, "maxFiles");
        requirePositive(maxAggregateBytes, "maxAggregateBytes");
        requirePositive(maxLines, "maxLines");
        requirePositive(maxBlocks, "maxBlocks");
        requirePositive(maxEntities, "maxEntities");
        requirePositive(maxEvidenceBytes, "maxEvidenceBytes");
        if (maxDocumentBytes > maxAggregateBytes) {
            throw new IllegalArgumentException("maxDocumentBytes must not exceed maxAggregateBytes");
        }
    }

    public void requireDocumentBytes(long bytes, String source) {
        requireWithin(bytes, maxDocumentBytes, Scope.DOCUMENT, "document bytes", source);
    }

    public void requireFiles(long files, String source) {
        requireWithin(files, maxFiles, Scope.WHOLE_READ, "file count", source);
    }

    public void requireAggregateBytes(long bytes, String source) {
        requireWithin(bytes, maxAggregateBytes, Scope.WHOLE_READ, "aggregate bytes", source);
    }

    public void requireLines(long lines, String source) {
        requireWithin(lines, maxLines, Scope.WHOLE_READ, "line count", source);
    }

    public void requireEntities(long entities, String source) {
        requireWithin(entities, maxEntities, Scope.WHOLE_READ, "entity count", source);
    }

    public void requireBlocks(long blocks, String source) {
        requireWithin(blocks, maxBlocks, Scope.WHOLE_READ, "block count", source);
    }

    public void requireEvidenceBytes(long bytes, String source) {
        requireWithin(bytes, maxEvidenceBytes, Scope.WHOLE_READ, "evidence bytes", source);
    }

    public Session open(SafeWorkspaceFileResolver files) {
        return new Session(this, files);
    }

    /**
     * One ingestion attempt. Counters advance only after every check for the current item succeeds, but for the file and
     * the bytes of a document: once read whole within the byte bounds they are counted, even when its lines or its
     * evidence are then refused, so that a reader that goes on after an exceeded bound cannot read past the aggregate
     * bytes. A document that is not UTF-8, or that changes while it is read, counts for nothing.
     *
     * <p>The {@code source} parameter of every method is the text of a refusal, not a locator: it says where the
     * budget was exceeded, as the operator will find it, and it is written by {@code WorkspaceRelativePathText} when
     * it names a file, or is a group label such as {@code openspec/current}, or a constant a reader chooses. A value
     * derived from a {@code SourceLocator} would rewrite a backslash, which is legal in a Linux file name, and name
     * another file.</p>
     *
     * <p>Every quantity a session counts is a total of the whole read, so its refusal names {@code source} as where the
     * read stopped, not as what exceeded the budget; only the size of one document is that document's own.</p>
     */
    public static final class Session {
        private final ProviderIngestionBudget budget;
        private final SafeWorkspaceFileResolver files;
        private String lastDocument;
        private BitSet citedLinesOfLastDocument = new BitSet();
        private long fileCount;
        private long aggregateBytes;
        private long lineCount;
        private long blockCount;
        private long entityCount;
        private long evidenceBytes;

        private Session(ProviderIngestionBudget budget, SafeWorkspaceFileResolver files) {
            this.budget = Objects.requireNonNull(budget, "budget");
            this.files = Objects.requireNonNull(files, "files");
        }

        public String readDocument(Path relativePath) throws IOException {
            return read(relativePath, budget.maxDocumentBytes, false);
        }

        public String readEvidence(Path relativePath) throws IOException {
            return read(relativePath, Math.min(budget.maxDocumentBytes, budget.maxEvidenceBytes), true);
        }

        private String read(Path relativePath, long itemMaximum, boolean evidence) throws IOException {
            String source = WorkspaceRelativePathText.of(relativePath);
            lastDocument = source;
            citedLinesOfLastDocument = new BitSet();
            budget.requireFiles(Math.addExact(fileCount, 1), source);
            long aggregateRemaining = budget.maxAggregateBytes - aggregateBytes;
            if (aggregateRemaining < 1) {
                throw unmeasured(Scope.WHOLE_READ, "aggregate bytes", source, budget.maxAggregateBytes);
            }
            long evidenceRemaining = evidence ? budget.maxEvidenceBytes - evidenceBytes : Long.MAX_VALUE;
            if (evidence && evidenceRemaining < 1) {
                throw unmeasured(Scope.WHOLE_READ, "evidence bytes", source, budget.maxEvidenceBytes);
            }
            long effectiveItemMaximum = Math.min(itemMaximum, evidenceRemaining);
            int readMaximum = (int) Math.min(Integer.MAX_VALUE, Math.min(effectiveItemMaximum, aggregateRemaining));
            WorkspaceUtf8Document document;
            try {
                document = files.readUtf8Document(relativePath, readMaximum);
            } catch (WorkspaceFileTooLargeException failure) {
                // The read stopped at its bound: the size of the document is unknown, so the refusal says "more than".
                if (aggregateRemaining <= effectiveItemMaximum) {
                    throw unmeasured(Scope.WHOLE_READ, "aggregate bytes", source, budget.maxAggregateBytes);
                }
                if (evidence && evidenceRemaining <= itemMaximum) {
                    throw unmeasured(Scope.WHOLE_READ, "evidence bytes", source, budget.maxEvidenceBytes);
                }
                throw unmeasured(Scope.DOCUMENT, "document bytes", source, budget.maxDocumentBytes);
            }
            long bytes = document.utf8Bytes();
            long lines = document.lines();
            // The bounded read already enforces the three byte budgets; they are checked again on the size the decoding
            // measured, so that a budget never rests on the read bound alone. The line budget only this read checks.
            budget.requireDocumentBytes(bytes, source);
            budget.requireAggregateBytes(Math.addExact(aggregateBytes, bytes), source);
            fileCount++;
            aggregateBytes += bytes;
            requireAdmissibleAlone(lines, lineCount, budget.maxLines, "line count", source);
            budget.requireLines(Math.addExact(lineCount, lines), source);
            if (evidence) {
                budget.requireEvidenceBytes(Math.addExact(evidenceBytes, bytes), source);
            }
            lineCount += lines;
            if (evidence) evidenceBytes += bytes;
            return document.text();
        }

        public void addBlocks(long count, String source) {
            if (count < 0) throw new IllegalArgumentException("block count must not be negative");
            requireAdmissibleAlone(count, blockCount, budget.maxBlocks, "block count", source);
            budget.requireBlocks(Math.addExact(blockCount, count), source);
            blockCount += count;
        }

        public void addEntities(long count, String source) {
            if (count < 0) throw new IllegalArgumentException("entity count must not be negative");
            requireAdmissibleAlone(count, entityCount, budget.maxEntities, "entity count", source);
            budget.requireEntities(Math.addExact(entityCount, count), source);
            entityCount += count;
        }

        /**
         * Counts the lines {@code firstLine} to {@code lastLine} (one-based, inclusive) of {@code lines}, the lines of the
         * document this session last began to read, each line once: a line an earlier citation of that document already
         * counted costs nothing, so a passage cited by a specification, its requirement and its scenario is counted once.
         * A line costs its UTF-8 bytes and one for its end. A refusal names the document as it names any document, and
         * counts nothing. The caller does not restate the file: a reader cites a file right after reading it, and the
         * name it would pass is the one this session already wrote for its own refusals.
         */
        public void addEvidenceLines(List<String> lines, int firstLine, int lastLine) {
            Objects.requireNonNull(lines, "lines");
            if (lastDocument == null) {
                throw new IllegalStateException("evidence lines are cited from a document this session has read");
            }
            if (firstLine < 1 || lastLine < firstLine || lastLine > lines.size()) {
                throw new IllegalArgumentException("cited lines " + firstLine + " to " + lastLine
                        + " are not lines of a document of " + lines.size() + " lines");
            }
            long bytes = 0;
            for (int index = citedLinesOfLastDocument.nextClearBit(firstLine - 1);
                    index < lastLine;
                    index = citedLinesOfLastDocument.nextClearBit(index + 1)) {
                bytes += utf8Bytes(lines.get(index)) + 1;
            }
            long nextEvidenceBytes = Math.addExact(evidenceBytes, bytes);
            budget.requireEvidenceBytes(nextEvidenceBytes, lastDocument);
            citedLinesOfLastDocument.set(firstLine - 1, lastLine);
            evidenceBytes = nextEvidenceBytes;
        }

        public void addEvidenceFragment(String fragment, String source) {
            long bytes = utf8Bytes(Objects.requireNonNull(fragment, "fragment"));
            long nextEvidenceBytes = Math.addExact(evidenceBytes, bytes);
            budget.requireEvidenceBytes(nextEvidenceBytes, source);
            evidenceBytes = nextEvidenceBytes;
        }

        /** Checks a discovered batch before it is fully collected; does not reserve or mutate the session. */
        public void requireAdditionalFiles(long count, String source) {
            if (count < 0) throw new IllegalArgumentException("file count must not be negative");
            budget.requireFiles(Math.addExact(fileCount, count), source);
        }

        public long remainingFiles() {
            return budget.maxFiles - fileCount;
        }

        /**
         * One warning for each cumulative bound of which this session, called {@code name}, used more than half, in the
         * order the bounds are declared. It announces a refusal, or a truncated archive, before it happens; it is no
         * failure and changes no category status.
         */
        public List<Diagnostic> halfUsedWarnings(ProviderId provider, String name) {
            Objects.requireNonNull(provider, "provider");
            Objects.requireNonNull(name, "name");
            List<Diagnostic> warnings = new ArrayList<>();
            warnWhenHalfUsed(warnings, provider, name, "file count", fileCount, budget.maxFiles);
            warnWhenHalfUsed(warnings, provider, name, "aggregate bytes", aggregateBytes, budget.maxAggregateBytes);
            warnWhenHalfUsed(warnings, provider, name, "line count", lineCount, budget.maxLines);
            warnWhenHalfUsed(warnings, provider, name, "block count", blockCount, budget.maxBlocks);
            warnWhenHalfUsed(warnings, provider, name, "entity count", entityCount, budget.maxEntities);
            warnWhenHalfUsed(warnings, provider, name, "evidence bytes", evidenceBytes, budget.maxEvidenceBytes);
            return List.copyOf(warnings);
        }

        private static void warnWhenHalfUsed(
                List<Diagnostic> warnings, ProviderId provider, String name, String metric, long total, long maximum) {
            if (total > maximum - total) {
                warnings.add(Diagnostic.warning(
                        DiagnosticCode.INGESTION_BUDGET_HALF_USED,
                        "The " + name + " session of the read used more than half of its budget: " + metric + " "
                                + total + " of " + maximum,
                        Map.of("provider", provider.value(), "group", name)));
            }
        }

        public long fileCount() { return fileCount; }
        public long aggregateBytes() { return aggregateBytes; }
        public long lineCount() { return lineCount; }
        public long blockCount() { return blockCount; }
        public long entityCount() { return entityCount; }
        public long evidenceBytes() { return evidenceBytes; }
    }

    /**
     * Whose quantity a refusal reports. The size of one document names that document as the cause; a total of the
     * whole read names the file being read only as where the read stopped, since every file read before it counted.
     */
    private enum Scope { DOCUMENT, WHOLE_READ }

    private static void requireWithin(long value, long maximum, Scope scope, String metric, String source) {
        if (value < 0) throw new IllegalArgumentException(metric + " must not be negative");
        if (value > maximum) {
            throw refusal(scope, metric, source, value + " > " + maximum);
        }
    }

    /**
     * Refuses an item over a cumulative maximum by itself, which no order of reading would admit. The message states
     * the total, as for any refusal of the whole read; the amount is the item's own.
     */
    private static void requireAdmissibleAlone(long item, long counted, long maximum, String metric, String source) {
        if (item > maximum) {
            String total = Math.addExact(counted, item) + " > " + maximum;
            throw new ProviderIngestionLimitException(
                    refusal(Scope.WHOLE_READ, metric, source, total).getMessage(), metric, item + " > " + maximum, true);
        }
    }

    private static ProviderIngestionLimitException unmeasured(
            Scope scope, String metric, String source, long maximum) {
        return refusal(scope, metric, source, "more than " + maximum);
    }

    private static ProviderIngestionLimitException refusal(
            Scope scope, String metric, String source, String amount) {
        String place = safeSource(source);
        String message = switch (scope) {
            case DOCUMENT -> "provider ingestion " + metric + " exceeds budget for " + place + ": " + amount;
            case WHOLE_READ -> "provider ingestion " + metric + " for the whole read exceeds the budget: " + amount
                    + ", reached while reading " + place;
        };
        return new ProviderIngestionLimitException(message, metric, amount, scope == Scope.DOCUMENT);
    }

    static long utf8Bytes(String value) {
        long bytes = 0;
        for (int offset = 0; offset < value.length(); offset++) {
            char current = value.charAt(offset);
            if (current <= 0x7f) bytes++;
            else if (current <= 0x7ff) bytes += 2;
            else if (Character.isHighSurrogate(current)
                    && offset + 1 < value.length()
                    && Character.isLowSurrogate(value.charAt(offset + 1))) {
                bytes += 4;
                offset++;
            } else if (Character.isSurrogate(current)) bytes++;
            else bytes += 3;
        }
        return bytes;
    }

    private static String safeSource(String source) {
        return source == null || source.isBlank() ? "<unknown>" : source.trim();
    }

    private static void requirePositive(long value, String name) {
        if (value < 1) throw new IllegalArgumentException(name + " must be >= 1");
    }
}
