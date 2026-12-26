package com.morpheus.mcp;

/**
 * Whether a tool only reads or changes what MORPHEUS keeps, as the {@code intent} column of
 * {@code contracts/public-surfaces.tsv} declares it. It tells the client what to expect; it authorizes nothing.
 */
public enum McpToolIntent {
    READ,
    WRITE
}
