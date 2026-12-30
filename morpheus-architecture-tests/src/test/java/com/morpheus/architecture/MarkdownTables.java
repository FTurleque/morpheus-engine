package com.morpheus.architecture;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The pipe tables of a Markdown page, each with its line and its header, for the gates that compare what a table states
 * to its source. A table is a run of lines that start with a pipe; its first line is its header, so a row that a blank
 * line cuts from its table is a table of its own, given back with no row. An escaped pipe belongs to its cell and is
 * given back as a pipe.
 */
final class MarkdownTables {
    private static final Pattern DELIMITER_ROW = Pattern.compile("\\|[\\s|:-]+");
    private static final Pattern CELL_BOUNDARY = Pattern.compile("(?<!\\\\)\\|");

    /** A table; {@code line} is that of its header, counted from one. */
    record Table(int line, List<String> header, List<Row> rows) {
    }

    /** A row below a header; {@code line} is counted from one. */
    record Row(int line, List<String> cells) {
    }

    private MarkdownTables() {
    }

    static List<Table> tables(String content) {
        List<Table> tables = new ArrayList<>();
        Table open = null;
        int number = 0;
        for (String raw : content.split("\\R", -1)) {
            number++;
            String line = raw.strip();
            if (!line.startsWith("|")) {
                open = null;
            } else if (open == null) {
                open = new Table(number, cells(line), new ArrayList<>());
                tables.add(open);
            } else if (!DELIMITER_ROW.matcher(line).matches()) {
                open.rows().add(new Row(number, cells(line)));
            }
        }
        return tables;
    }

    private static List<String> cells(String line) {
        List<String> cells = new ArrayList<>();
        for (String cell : CELL_BOUNDARY.split(line.substring(1))) {
            cells.add(cell.strip().replace("\\|", "|"));
        }
        return List.copyOf(cells);
    }
}
