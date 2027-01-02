package com.morpheus.application.files;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;

/**
 * Canonical filesystem boundary for provider reads rooted in a MORPHEUS workspace.
 *
 * <p>The resolver rejects absolute/traversal paths, symbolic components, non-regular files and
 * any real path that escapes the canonical workspace root.</p>
 */
public final class SafeWorkspaceFileResolver {
    private static final int DEFAULT_MAX_UTF8_BYTES = 1024 * 1024;
    private static final byte[] BYTE_ORDER_MARK = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final int DECODED_CHUNK_CHARS = 8192;

    private final Path lexicalRoot;
    private final Path realRoot;
    private final ReadObserver readObserver;

    private SafeWorkspaceFileResolver(Path workspaceRoot, ReadObserver readObserver) throws IOException {
        this.lexicalRoot = Objects.requireNonNull(workspaceRoot, "workspaceRoot").toAbsolutePath().normalize();
        this.readObserver = Objects.requireNonNull(readObserver, "readObserver");
        if (Files.isSymbolicLink(lexicalRoot) || !Files.isDirectory(lexicalRoot, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("workspace root must be a real directory: " + lexicalRoot);
        }
        this.realRoot = lexicalRoot.toRealPath();
    }

    /** Whether {@code path} leads to a directory now, a link to one included. It says nothing of what may be read there. */
    public static boolean isExistingDirectory(Path path) {
        return Files.isDirectory(Objects.requireNonNull(path, "path"));
    }

    public static SafeWorkspaceFileResolver rootedAt(Path workspaceRoot) throws IOException {
        return new SafeWorkspaceFileResolver(workspaceRoot, ReadObserver.NONE);
    }

    static SafeWorkspaceFileResolver rootedAt(Path workspaceRoot, ReadObserver readObserver) throws IOException {
        return new SafeWorkspaceFileResolver(workspaceRoot, readObserver);
    }

    public Path requireDirectory(Path relativePath) throws IOException {
        Path lexical = lexical(relativePath);
        rejectSymbolicComponents(lexical);
        if (!Files.isDirectory(lexical, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException(
                    "workspace directory does not exist: " + WorkspaceRelativePathText.of(relativePath));
        }
        return requireContainedRealPath(lexical, relativePath);
    }

    public Path requireRegularFile(Path relativePath) throws IOException {
        Path lexical = lexical(relativePath);
        rejectSymbolicComponents(lexical);
        if (!Files.isRegularFile(lexical, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException(
                    "workspace file does not exist or is not regular: " + WorkspaceRelativePathText.of(relativePath));
        }
        return requireContainedRealPath(lexical, relativePath);
    }

    public String readUtf8(Path relativePath) throws IOException {
        return readUtf8(relativePath, DEFAULT_MAX_UTF8_BYTES);
    }

    /** Reads a confined strict UTF-8 file while refusing more than {@code maxBytes} before buffering the excess. */
    public String readUtf8(Path relativePath, int maxBytes) throws IOException {
        return readUtf8Document(relativePath, maxBytes).text();
    }

    /**
     * Reads a confined strict UTF-8 file like {@link #readUtf8(Path, int)} and measures its encoded size and line
     * count while decoding it, so that a caller who budgets them does not traverse the text again.
     */
    public WorkspaceUtf8Document readUtf8Document(Path relativePath, int maxBytes) throws IOException {
        return decodeStrictUtf8(readBytes(relativePath, maxBytes), relativePath);
    }

    /**
     * Reads a confined binary file with the same race-resistant identity and content validation used for UTF-8 reads.
     */
    public byte[] readBytes(Path relativePath, int maxBytes) throws IOException {
        if (maxBytes < 1) {
            throw new IllegalArgumentException("maxBytes must be positive");
        }
        Path file = requireRegularFile(relativePath);
        BasicFileAttributes before = Files.readAttributes(
                file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (before.size() > maxBytes) {
            throw inputLimitExceeded(relativePath, maxBytes);
        }
        byte[] content;
        try (var channel = Files.newByteChannel(
                file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
             var output = new ByteArrayOutputStream()) {
            if (channel.size() != before.size()) {
                throw changedDuringRead(relativePath);
            }
            ByteBuffer buffer = ByteBuffer.allocate(8192);
            int total = 0;
            int read;
            while ((read = channel.read(buffer)) != -1) {
                if (read == 0) {
                    continue;
                }
                if (total > maxBytes - read) {
                    throw inputLimitExceeded(relativePath, maxBytes);
                }
                if (read > before.size() - total) {
                    throw changedDuringRead(relativePath);
                }
                output.write(buffer.array(), 0, read);
                total += read;
                buffer.clear();
            }
            if (total != before.size() || channel.size() != before.size()) {
                throw changedDuringRead(relativePath);
            }
            content = output.toByteArray();
        }

        readObserver.beforeFinalValidation(file);
        Path after = requireRegularFile(relativePath);
        BasicFileAttributes afterAttributes = Files.readAttributes(
                after, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!after.equals(file)
                || !sameIdentity(before, afterAttributes)
                || !contentStillMatches(after, afterAttributes, content)) {
            throw changedDuringRead(relativePath);
        }
        return content;
    }

    private boolean contentStillMatches(
            Path file,
            BasicFileAttributes expectedAttributes,
            byte[] expectedContent) throws IOException {
        int offset = 0;
        try (var channel = Files.newByteChannel(
                file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            BasicFileAttributes verificationBefore = Files.readAttributes(
                    file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!sameIdentity(expectedAttributes, verificationBefore)
                    || channel.size() != expectedContent.length) {
                return false;
            }
            ByteBuffer buffer = ByteBuffer.allocate(8192);
            int read;
            while ((read = channel.read(buffer)) != -1) {
                if (read == 0) {
                    continue;
                }
                if (offset > expectedContent.length - read) {
                    return false;
                }
                for (int index = 0; index < read; index++) {
                    if (buffer.array()[index] != expectedContent[offset + index]) {
                        return false;
                    }
                }
                offset += read;
                buffer.clear();
            }
            if (offset != expectedContent.length || channel.size() != expectedContent.length) {
                return false;
            }
        }
        BasicFileAttributes verificationAfter = Files.readAttributes(
                file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        return sameIdentity(expectedAttributes, verificationAfter);
    }

    /**
     * Decodes strict UTF-8 and drops one leading byte order mark, which editors on Windows write and which is an
     * encoding signature, not content. A second one, or one inside the text, is content and is kept. Lines are
     * counted on each decoded chunk as it is appended, with the terminators {@link String#lines()} recognizes.
     */
    private WorkspaceUtf8Document decodeStrictUtf8(byte[] content, Path relativePath) {
        int start = startsWithByteOrderMark(content) ? BYTE_ORDER_MARK.length : 0;
        int length = content.length - start;
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        ByteBuffer input = ByteBuffer.wrap(content, start, length);
        CharBuffer chunk = CharBuffer.allocate(DECODED_CHUNK_CHARS);
        StringBuilder text = new StringBuilder(length);
        LineCounter lines = new LineCounter();
        try {
            CoderResult result;
            do {
                result = decoder.decode(input, chunk, true);
                if (result.isError()) {
                    result.throwException();
                }
                lines.drain(chunk, text);
            } while (result.isOverflow());
            do {
                result = decoder.flush(chunk);
                lines.drain(chunk, text);
            } while (result.isOverflow());
        } catch (CharacterCodingException failure) {
            throw new IllegalArgumentException(
                    "workspace file is not valid UTF-8: " + WorkspaceRelativePathText.of(relativePath), failure);
        }
        return new WorkspaceUtf8Document(text.toString(), length, lines.count());
    }

    private static boolean startsWithByteOrderMark(byte[] content) {
        return content.length >= BYTE_ORDER_MARK.length
                && content[0] == BYTE_ORDER_MARK[0]
                && content[1] == BYTE_ORDER_MARK[1]
                && content[2] == BYTE_ORDER_MARK[2];
    }

    /** Counts lines as {@link String#lines()} does: a line feed, a carriage return or both in that order end one. */
    private static final class LineCounter {
        private long terminators;
        private boolean afterCarriageReturn;
        private boolean empty = true;
        private boolean endsWithTerminator;

        void drain(CharBuffer chunk, StringBuilder text) {
            chunk.flip();
            char[] decoded = chunk.array();
            int end = chunk.limit();
            for (int index = 0; index < end; index++) {
                char current = decoded[index];
                if (current == '\n') {
                    if (!afterCarriageReturn) {
                        terminators++;
                    }
                    afterCarriageReturn = false;
                    endsWithTerminator = true;
                } else if (current == '\r') {
                    terminators++;
                    afterCarriageReturn = true;
                    endsWithTerminator = true;
                } else {
                    afterCarriageReturn = false;
                    endsWithTerminator = false;
                }
            }
            if (end > 0) {
                empty = false;
            }
            text.append(decoded, 0, end);
            chunk.clear();
        }

        long count() {
            return empty || endsWithTerminator ? terminators : terminators + 1;
        }
    }

    private WorkspaceFileTooLargeException inputLimitExceeded(Path relativePath, int maxBytes) {
        return new WorkspaceFileTooLargeException(relativePath, maxBytes);
    }

    private IllegalArgumentException changedDuringRead(Path relativePath) {
        return new IllegalArgumentException("workspace file changed identity or metadata (including content) during read: "
                + WorkspaceRelativePathText.of(relativePath));
    }

    public Path lexicalRoot() {
        return lexicalRoot;
    }

    public Path realRoot() {
        return realRoot;
    }

    private Path lexical(Path relativePath) {
        Objects.requireNonNull(relativePath, "relativePath");
        if (relativePath.isAbsolute()) {
            throw new IllegalArgumentException("workspace-relative path must not be absolute: " + relativePath);
        }
        for (Path component : relativePath) {
            if (component.toString().equals("..")) {
                throw new IllegalArgumentException("workspace traversal is not allowed: " + relativePath);
            }
        }
        Path lexical = lexicalRoot.resolve(relativePath).normalize();
        if (!lexical.startsWith(lexicalRoot)) {
            throw new IllegalArgumentException("path escapes workspace: " + relativePath);
        }
        return lexical;
    }

    /**
     * Resolving every component costs, on Windows, the square of the depth. An accepted path is therefore proven by
     * one attribute query per component and one resolution of the whole of it; anything else is handed to the walk
     * that resolves component by component, which alone decides the refusal and words it.
     */
    private void rejectSymbolicComponents(Path candidate) throws IOException {
        Path relative = lexicalRoot.relativize(candidate);
        if (!isReachedThroughNoLink(relative)) {
            walkComponentByComponent(relative);
        }
    }

    private boolean isReachedThroughNoLink(Path relative) {
        Path current = lexicalRoot;
        try {
            for (Path component : relative) {
                current = current.resolve(component);
                BasicFileAttributes attributes = Files.readAttributes(
                        current, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                // Windows reports a junction as a directory that is also "other", as it does a directory of a
                // synchronized folder, which leads nowhere else.
                if (attributes.isSymbolicLink()
                        || attributes.isDirectory() && attributes.isOther() && !resolvesToItself(current)) {
                    return false;
                }
            }
            // A link above the workspace root, or a reparse point that is not a directory, shows only here.
            return resolvesToItself(current);
        } catch (IOException unresolved) {
            return false;
        }
    }

    private static boolean resolvesToItself(Path path) throws IOException {
        return path.toRealPath(LinkOption.NOFOLLOW_LINKS).equals(path.toRealPath());
    }

    private void walkComponentByComponent(Path relative) throws IOException {
        Path current = lexicalRoot;
        for (Path component : relative) {
            current = current.resolve(component);
            Path noFollow = current.toRealPath(LinkOption.NOFOLLOW_LINKS);
            Path followed = current.toRealPath();
            if (Files.isSymbolicLink(current) || !noFollow.equals(followed)) {
                throw new IllegalArgumentException(
                        "symbolic workspace path is not allowed: " + WorkspaceRelativePathText.of(relative));
            }
        }
    }

    private Path requireContainedRealPath(Path lexical, Path relativePath) throws IOException {
        Path real = lexical.toRealPath();
        if (!real.startsWith(realRoot)) {
            throw new IllegalArgumentException(
                    "canonical path escapes workspace: " + WorkspaceRelativePathText.of(relativePath));
        }
        return real;
    }

    private boolean sameIdentity(BasicFileAttributes before, BasicFileAttributes after) {
        if (!before.isRegularFile() || before.isSymbolicLink()
                || !after.isRegularFile() || after.isSymbolicLink()) {
            return false;
        }
        if (before.size() != after.size()
                || !before.lastModifiedTime().equals(after.lastModifiedTime())
                || !before.creationTime().equals(after.creationTime())) {
            return false;
        }
        Object beforeKey = before.fileKey();
        Object afterKey = after.fileKey();
        if (beforeKey == null && afterKey == null) {
            return true;
        }
        return Objects.equals(beforeKey, afterKey);
    }

    @FunctionalInterface
    interface ReadObserver {
        ReadObserver NONE = file -> { };

        void beforeFinalValidation(Path file) throws IOException;
    }
}
