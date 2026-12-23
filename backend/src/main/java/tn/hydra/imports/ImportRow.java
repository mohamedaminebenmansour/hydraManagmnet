package tn.hydra.imports;

import java.util.Map;

/** One line of the file and what will happen to it (docs/modules/platform/import-excel.md IX3). line: its number in Excel. note: the reason, or what the line looks like. */
public record ImportRow(int line, Map<String, String> values, State state, String note) {

    public enum State { NEW, EXISTS, SIMILAR, ERROR }

    String get(String key) { return values.getOrDefault(key, ""); }

    ImportRow with(State s, String why) { return new ImportRow(line, values, s, why); }
}
