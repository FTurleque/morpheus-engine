package com.morpheus.provider.openspec;

import com.morpheus.application.foundation.StableKey;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.requirement.RequirementWriting;
import com.morpheus.domain.requirement.RequirementWritingKind;
import com.morpheus.domain.source.SourceLocator;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.morpheus.provider.openspec.OpenSpecSourceText.UPSTREAM_WHITESPACE;

/**
 * Reads which requirements an archived change declares to have written: the titles of its delta files, by section, and
 * the pairs of a renaming section. Statements and scenarios are not read, so that no form of theirs refuses an archive.
 * What cannot be attributed to a nature and a title is left aside and named by a warning. A file that cannot be opened
 * or decoded is thrown as the attributed refusal of that file.
 */
final class OpenSpecArchivedRequirementReader {
    private static final String GROUP = "openspec/archived-requirements";
    // The blanks of an untrusted line are taken possessively, so that reading it stays linear in its length.
    private static final String BLANKS = UPSTREAM_WHITESPACE + "*+";
    private static final String LIST_MARK = "[-*+]" + BLANKS;
    private static final String TITLED_REQUIREMENT = "(`?)###" + BLANKS + "Requirement:(.+)$";
    private static final String RENAMING_MARK = "^" + BLANKS + "(?:" + LIST_MARK + ")?+";
    private static final Pattern RENAMING_LINE = Pattern.compile(RENAMING_MARK + "(?:FROM|TO):");
    private static final Pattern RENAMING_TITLE =
            Pattern.compile(RENAMING_MARK + "(FROM|TO):" + BLANKS + TITLED_REQUIREMENT);
    private static final Pattern REMOVAL_ITEM = Pattern.compile("^" + BLANKS + LIST_MARK + TITLED_REQUIREMENT);
    /** What may stand before the word in a line that tries to declare a requirement: indentation and Markdown marks. */
    private static final Pattern DECLARATION_MARKS =
            Pattern.compile("^(?:" + UPSTREAM_WHITESPACE + "|[-*+#`>_\\[\\]0-9.)])*+");
    private static final Pattern INLINE_CODE = Pattern.compile("`[^`]*+`");
    private static final String DECLARED_WORD = "requirement:";

    /** The writings of one change, and one warning per declaration left aside. */
    record Writings(List<RequirementWriting> writings, List<Diagnostic> leftAside) {
        Writings {
            writings = List.copyOf(writings);
            leftAside = List.copyOf(leftAside);
        }
    }

    Writings read(
            Path workspaceRoot,
            OpenSpecChangeRoot changeRoot,
            ChangeId changeId,
            EntityIdentityResolver identities,
            ProviderIngestionBudget.Session budget) {
        ChangeWritings change = new ChangeWritings(changeRoot.key(), changeId, identities);
        Path specsRoot = changeRoot.directory().resolve("specs");
        for (Path file : OpenSpecWorkspaceListing.specificationFiles(workspaceRoot, specsRoot, budget, GROUP)) {
            OpenSpecSourceAttribution.attribute(workspaceRoot, file, () -> {
                List<String> lines = OpenSpecSourceText.readAllLines(workspaceRoot, file, budget);
                readDeltaFile(change, lines, specsRoot.relativize(file.getParent()).toString().replace('\\', '/'),
                        SourceLocator.file(workspaceRoot.relativize(file).toString()));
            });
        }
        budget.addBlocks(change.writings.size(), GROUP);
        budget.addEntities(change.writings.size(), GROUP);
        return new Writings(change.writings, change.leftAside);
    }

    private void readDeltaFile(ChangeWritings change, List<String> lines, String specificationKey, SourceLocator source) {
        OpenSpecCodeFences fences = OpenSpecCodeFences.of(lines);
        DeltaFile file = new DeltaFile(change, specificationKey, source);
        for (int index = 0; index < lines.size(); index++) {
            if (!fences.isFenced(index)) {
                file.read(lines.get(index), index);
            }
        }
        file.endRenaming();
        if (fences.hasUnclosedFence()) {
            change.leaveAside(DiagnosticCode.UNCLOSED_CODE_FENCE,
                    "An archived delta file opens a code fence that is never closed; what follows was not read",
                    fences.unclosedOpening(), source);
        }
    }

    /** What one change has written so far; {@code ordinal} counts its writings across its files. */
    private static final class ChangeWritings {
        private final String changeKey;
        private final ChangeId changeId;
        private final EntityIdentityResolver identities;
        private final List<RequirementWriting> writings = new ArrayList<>();
        private final List<Diagnostic> leftAside = new ArrayList<>();
        private final Set<List<Object>> declared = new HashSet<>();

        private ChangeWritings(String changeKey, ChangeId changeId, EntityIdentityResolver identities) {
            this.changeKey = changeKey;
            this.changeId = changeId;
            this.identities = Objects.requireNonNull(identities, "identities");
        }

        private void leaveAside(DiagnosticCode code, String message, int lineIndex, SourceLocator source) {
            leftAside.add(new Diagnostic(
                    code,
                    DiagnosticSeverity.WARNING,
                    message,
                    Map.of(
                            "provider", OpenSpecSpecificationProvider.ID.value(),
                            "change", changeKey,
                            "line", Integer.toString(lineIndex + 1)),
                    Optional.of(source.value())));
        }
    }

    /** The section in force in one delta file, and the former title a renaming still waits to pair. */
    private static final class DeltaFile {
        private final ChangeWritings change;
        private final String specificationKey;
        private final SourceLocator source;
        private RequirementWritingKind kind;
        private String former;
        private int formerLine;

        private DeltaFile(ChangeWritings change, String specificationKey, SourceLocator source) {
            this.change = change;
            this.specificationKey = specificationKey;
            this.source = source;
        }

        private void read(String line, int index) {
            Matcher section = OpenSpecRequirementDeltaReader.DELTA_SECTION.matcher(line);
            if (section.matches()) {
                enter(RequirementWritingKind.valueOf(section.group(1).toUpperCase(Locale.ROOT)));
            } else if (OpenSpecRequirementDeltaReader.RENAMED_SECTION.matcher(line).matches()) {
                enter(RequirementWritingKind.RENAMED);
            } else if (OpenSpecSourceText.isSectionHeading(line)) {
                leaveUnreadDeclarationAside(line, index);
                enter(null);
            } else {
                readDeclaration(line, index);
            }
        }

        private void readDeclaration(String line, int index) {
            Matcher heading = OpenSpecRequirementDeltaReader.REQUIREMENT_HEADING.matcher(line);
            Matcher removal = REMOVAL_ITEM.matcher(line);
            if (heading.matches()) {
                readHeading(OpenSpecSourceText.strip(heading.group(1)), index);
            } else if (kind == RequirementWritingKind.REMOVED && removal.matches()) {
                listedTitle(removal.group(1), removal.group(2)).ifPresentOrElse(
                        title -> readHeading(title, index),
                        () -> leaveAside("An archived requirement item has text after its title", index));
            } else if (kind == RequirementWritingKind.RENAMED && RENAMING_LINE.matcher(line).lookingAt()) {
                readRenaming(line, index);
            } else {
                leaveUnreadDeclarationAside(line, index);
            }
        }

        /**
         * A line of a delta section that names a requirement and was not read. In an addition or modification section,
         * whose statements may quote a heading, a mention in inline code within a sentence declares nothing; a line that
         * opens on the word, whatever its marks, does.
         */
        private void leaveUnreadDeclarationAside(String line, int index) {
            String lower = line.toLowerCase(Locale.ROOT);
            if (kind == null || !lower.contains(DECLARED_WORD)) {
                return;
            }
            Matcher marks = DECLARATION_MARKS.matcher(lower);
            boolean opensOnTheWord = marks.lookingAt() && lower.startsWith(DECLARED_WORD, marks.end());
            boolean quoting = kind == RequirementWritingKind.ADDED || kind == RequirementWritingKind.MODIFIED;
            if (!quoting || opensOnTheWord || INLINE_CODE.matcher(lower).replaceAll("").contains(DECLARED_WORD)) {
                leaveAside("An archived line names a requirement in a form that is not read", index);
            }
        }

        /**
         * The title a list item gives, or empty when other text follows the inline code that holds it. A backtick that
         * closes inline code of the title itself stays in the title.
         */
        private static Optional<String> listedTitle(String openingMark, String captured) {
            String title = OpenSpecSourceText.strip(captured);
            boolean opened = !openingMark.isEmpty();
            if (!title.endsWith("`")) {
                return opened && title.contains("`") ? Optional.empty() : Optional.of(title);
            }
            String withoutLast = OpenSpecSourceText.strip(title.substring(0, title.length() - 1));
            if (opened) {
                return holdsOnlyWholeCode(withoutLast) ? Optional.of(withoutLast) : Optional.empty();
            }
            return Optional.of(holdsOnlyWholeCode(title) ? title : withoutLast);
        }

        /** Whether the backticks pair into code spans, none of which is empty or starts or ends on a blank. */
        private static boolean holdsOnlyWholeCode(String text) {
            String[] parts = text.split("`", -1);
            if (parts.length % 2 == 0) {
                return false;
            }
            for (int index = 1; index < parts.length; index += 2) {
                if (parts[index].isEmpty() || !parts[index].equals(OpenSpecSourceText.strip(parts[index]))) {
                    return false;
                }
            }
            return true;
        }

        private void enter(RequirementWritingKind entered) {
            endRenaming();
            kind = entered;
        }

        private void readHeading(String title, int index) {
            if (kind == null || kind == RequirementWritingKind.RENAMED) {
                leaveAside("An archived requirement is outside any section that says what was written to it", index);
                return;
            }
            identity(title, index).ifPresent(id -> add(kind, id, Optional.empty(), Optional.empty(), title));
        }

        private void readRenaming(String line, int index) {
            Matcher renaming = RENAMING_TITLE.matcher(line);
            if (!renaming.matches()) {
                leaveAside("An archived renaming line does not name a requirement", index);
                return;
            }
            boolean from = renaming.group(1).equals("FROM");
            Optional<String> listed = listedTitle(renaming.group(2), renaming.group(3));
            if (listed.isEmpty()) {
                leaveUnpairedRenamingAside(from, index);
                return;
            }
            String title = listed.orElseThrow();
            if (from) {
                endRenaming();
                former = title;
                formerLine = index;
                return;
            }
            if (former == null) {
                leaveAside("An archived renaming gives a new title without a former one", index);
                return;
            }
            String previousTitle = former;
            former = null;
            Optional<RequirementId> previous = identity(previousTitle, formerLine);
            Optional<RequirementId> renamed = identity(title, index);
            if (previous.isEmpty() || renamed.isEmpty()) {
                return;
            }
            if (previous.equals(renamed)) {
                leaveAside("An archived renaming keeps the key of the title, so it renames no requirement", index);
                return;
            }
            add(RequirementWritingKind.RENAMED, renamed.orElseThrow(), previous, Optional.of(previousTitle), title);
        }

        /** A renaming side that cannot be read takes its pair with it: the other side is not paired with another line. */
        private void leaveUnpairedRenamingAside(boolean from, int index) {
            if (from) {
                endRenaming();
            }
            former = null;
            leaveAside("An archived renaming line has text after its title", index);
        }

        private void endRenaming() {
            if (former != null) {
                former = null;
                leaveAside("An archived renaming gives a former title without a new one", formerLine);
            }
        }

        /** The identity a requirement of that title has, current or not: the same key as the current reader gives it. */
        private Optional<RequirementId> identity(String title, int index) {
            String titleKey;
            try {
                titleKey = StableKey.fromTitle(title);
            } catch (IllegalArgumentException unusable) {
                leaveAside("An archived requirement title gives no key", index);
                return Optional.empty();
            }
            if (specificationKey.isEmpty()) {
                leaveAside("An archived delta file is not under a specification directory", index);
                return Optional.empty();
            }
            return Optional.of(new RequirementId(change.identities.resolve(
                    OpenSpecSpecificationProvider.ID,
                    "requirement",
                    OpenSpecRequirementDeltaReader.requirementExternalId(specificationKey, titleKey))));
        }

        private void add(
                RequirementWritingKind written,
                RequirementId requirementId,
                Optional<RequirementId> previousId,
                Optional<String> previousTitle,
                String title) {
            if (change.declared.add(List.of(written, requirementId, previousId))) {
                change.writings.add(new RequirementWriting(change.changeId, change.writings.size(), written,
                        requirementId, previousId, previousTitle, title, source));
            }
        }

        private void leaveAside(String message, int index) {
            change.leaveAside(DiagnosticCode.PARTIAL_INGESTION, message, index, source);
        }
    }
}
