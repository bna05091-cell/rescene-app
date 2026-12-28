package com.yejun.rescene;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.TreeSet;

/**
 * Pure Java parsing/formatting helpers for the RESCENE fan archive website.
 *
 * The site (https://ji1313.pythonanywhere.com/) embeds its official schedule as JS
 * object literals in index.html:
 *   const RECURRING_EVENTS = { "03-26": ["..."], ... };
 *   const FIXED_EVENTS     = { "2026-12-29": ["...", "..."], ... };
 * and exposes public notices at GET /api/load ({"chats":..., "photos":..., "notices":[...]}).
 *
 * Everything here is free of Android imports so it can be unit-tested on a plain JVM.
 */
public final class ResceneData {

    public static final String KST = "Asia/Seoul";

    private ResceneData() {}

    public static final class EventsData {
        public final LinkedHashMap<String, List<String>> fixed = new LinkedHashMap<>();
        public final LinkedHashMap<String, List<String>> recurring = new LinkedHashMap<>();
    }

    public static final class Notice {
        /** Live server ids look like "n_1797949829374_e52d73" (string) but numeric ids are tolerated. */
        public final String id;
        public final String text;
        public final String timeLabel;

        public Notice(String id, String text, String timeLabel) {
            this.id = id == null ? "" : id;
            this.text = text == null ? "" : text;
            this.timeLabel = timeLabel == null ? "" : timeLabel;
        }
    }

    // ------------------------------------------------------------------ dates

    public static String dateKeyKst(long epochMs) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA);
        f.setTimeZone(TimeZone.getTimeZone(KST));
        return f.format(new Date(epochMs));
    }

    public static String todayKstKey() {
        return dateKeyKst(System.currentTimeMillis());
    }

    // ------------------------------------------------------- schedule parsing

    /** Parses RECURRING_EVENTS + FIXED_EVENTS from the homepage HTML. Returns null when absent. */
    public static EventsData parseEvents(String html) {
        if (html == null) return null;
        String fixedLit = findObjectLiteral(html, "FIXED_EVENTS");
        if (fixedLit == null) return null;
        LinkedHashMap<String, List<String>> fixed = parseJsStringMap(fixedLit);
        if (fixed == null) return null;
        EventsData data = new EventsData();
        data.fixed.putAll(fixed);
        String recLit = findObjectLiteral(html, "RECURRING_EVENTS");
        if (recLit != null) {
            LinkedHashMap<String, List<String>> rec = parseJsStringMap(recLit);
            if (rec != null) data.recurring.putAll(rec);
        }
        return data;
    }

    /** Today's (or any date's) official events in site order: recurring first, then fixed. */
    public static List<String> eventsOn(String html, String dateKey) {
        EventsData data = parseEvents(html);
        List<String> out = new ArrayList<>();
        if (data == null || dateKey == null || dateKey.length() < 10) return out;
        String mmdd = dateKey.substring(5);
        List<String> rec = data.recurring.get(mmdd);
        if (rec != null) out.addAll(rec);
        List<String> fixed = data.fixed.get(dateKey);
        if (fixed != null) out.addAll(fixed);
        return out;
    }

    /** Finds `name = { ... }` in JS source and returns the balanced object literal. */
    static String findObjectLiteral(String src, String name) {
        int from = 0;
        while (true) {
            int idx = src.indexOf(name, from);
            if (idx < 0) return null;
            from = idx + name.length();
            int brace = src.indexOf('{', from);
            if (brace < 0) return null;
            if (brace - from > 40) continue; // not a direct object-literal declaration
            String between = src.substring(from, brace).trim();
            if (!between.equals("=")) continue;
            int end = matchBrace(src, brace);
            if (end > brace) return src.substring(brace, end + 1);
        }
    }

    private static int matchBrace(String s, int open) {
        int depth = 0;
        char quote = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quote != 0) {
                if (c == '\\') { i++; continue; }
                if (c == quote) quote = 0;
                continue;
            }
            if (c == '"' || c == '\'' || c == '`') { quote = c; continue; }
            if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    /** Parses a JS object literal whose values are arrays of strings, e.g. { "key": ["a", "b"] }. */
    static LinkedHashMap<String, List<String>> parseJsStringMap(String literal) {
        if (literal == null) return null;
        LinkedHashMap<String, List<String>> map = new LinkedHashMap<>();
        int i = 0;
        int n = literal.length();
        while (i < n && literal.charAt(i) != '{') i++;
        if (i >= n) return null;
        i++; // {
        while (i < n) {
            i = skipWs(literal, i);
            if (i >= n) return null;
            char c = literal.charAt(i);
            if (c == '}') return map;
            if (c != '"' && c != '\'') return null;
            int[] next = new int[1];
            String key = readJsString(literal, i, next);
            if (key == null) return null;
            i = skipWs(literal, next[0]);
            if (i >= n || literal.charAt(i) != ':') return null;
            i = skipWs(literal, i + 1);
            if (i >= n || literal.charAt(i) != '[') return null;
            i++;
            List<String> values = new ArrayList<>();
            while (i < n) {
                i = skipWs(literal, i);
                if (i >= n) return null;
                if (literal.charAt(i) == ']') { i++; break; }
                char q = literal.charAt(i);
                if (q != '"' && q != '\'') return null;
                String val = readJsString(literal, i, next);
                if (val == null) return null;
                values.add(val);
                i = skipWs(literal, next[0]);
                if (i < n && literal.charAt(i) == ',') { i++; continue; }
                if (i < n && literal.charAt(i) == ']') { i++; break; }
                return null;
            }
            map.put(key, values);
            i = skipWs(literal, i);
            if (i < n && literal.charAt(i) == ',') { i++; continue; }
            if (i < n && literal.charAt(i) == '}') return map;
            return null;
        }
        return map;
    }

    private static int skipWs(String s, int i) {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') i++;
            else break;
        }
        return i;
    }

    private static String readJsString(String s, int start, int[] nextOut) {
        char quote = s.charAt(start);
        StringBuilder sb = new StringBuilder();
        int i = start + 1;
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == quote) {
                nextOut[0] = i;
                return sb.toString();
            }
            if (c != '\\') { sb.append(c); continue; }
            if (i >= s.length()) return null;
            char e = s.charAt(i++);
            switch (e) {
                case 'n': sb.append('\n'); break;
                case 'r': sb.append('\r'); break;
                case 't': sb.append('\t'); break;
                case 'b': sb.append('\b'); break;
                case 'f': sb.append('\f'); break;
                case 'u':
                    if (i + 4 <= s.length()) {
                        try {
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                        } catch (Exception ex) {
                            sb.append('?');
                        }
                    }
                    break;
                default: sb.append(e);
            }
        }
        return null;
    }

    // ------------------------------------------------------ snapshot / diffs

    /** Stable snapshot of every event: sorted lines "F|YYYY-MM-DD<TAB>text" / "R|MM-DD<TAB>text". */
    public static String encodeEventSnapshot(EventsData data) {
        TreeSet<String> lines = new TreeSet<>();
        if (data != null) {
            for (Map.Entry<String, List<String>> e : data.fixed.entrySet()) {
                for (String ev : e.getValue()) lines.add("F|" + e.getKey() + "\t" + ev);
            }
            for (Map.Entry<String, List<String>> e : data.recurring.entrySet()) {
                for (String ev : e.getValue()) lines.add("R|" + e.getKey() + "\t" + ev);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String l : lines) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(l.replace('\n', ' '));
        }
        return sb.toString();
    }

    /**
     * Returns events present in {@code cur} that were not in {@code oldSnapshot}.
     * Each result line is "dateKey<TAB>full text" (recurring entries use "매년 MM-DD" as dateKey).
     */
    public static List<String> diffEvents(String oldSnapshot, EventsData cur) {
        List<String> out = new ArrayList<>();
        if (cur == null || oldSnapshot == null) return out; // no baseline yet: save only, never alert
        Set<String> old = new HashSet<>();
        if (!oldSnapshot.isEmpty()) {
            old.addAll(Arrays.asList(oldSnapshot.split("\n")));
        }
        for (Map.Entry<String, List<String>> e : cur.fixed.entrySet()) {
            String date = e.getKey();
            for (String ev : e.getValue()) {
                if (!old.contains("F|" + date + "\t" + ev)) out.add(date + "\t" + ev);
            }
        }
        for (Map.Entry<String, List<String>> e : cur.recurring.entrySet()) {
            String mmdd = e.getKey();
            for (String ev : e.getValue()) {
                if (!old.contains("R|" + mmdd + "\t" + ev)) out.add("매년 " + mmdd + "\t" + ev);
            }
        }
        return out;
    }

    // -------------------------------------------------------- notices (/api/load)

    public static List<Notice> parseNotices(String loadJson) {
        Map<String, Object> root = MiniJson.parseObject(loadJson);
        if (root == null) return null;
        Object raw = root.get("notices");
        if (!(raw instanceof List)) return null;
        List<Notice> out = new ArrayList<>();
        for (Object item : (List<?>) raw) {
            if (!(item instanceof Map)) continue;
            Map<?, ?> m = (Map<?, ?>) item;
            String id = "";
            Object idv = m.get("id");
            if (idv instanceof Number) id = String.valueOf(((Number) idv).longValue());
            else if (idv instanceof String) id = ((String) idv).trim();
            String text = m.get("text") instanceof String ? (String) m.get("text") : "";
            String tl = m.get("time_label") instanceof String ? (String) m.get("time_label") : "";
            out.add(new Notice(id, text, tl));
        }
        return out;
    }

    public static String encodeNoticeIds(List<Notice> notices) {
        if (notices == null) return "";
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        for (Notice n : notices) if (n.id != null && !n.id.isEmpty()) ids.add(n.id.replace(",", ""));
        StringBuilder sb = new StringBuilder();
        for (String id : ids) {
            if (sb.length() > 0) sb.append(',');
            sb.append(id);
        }
        return sb.toString();
    }

    /** Notices whose ids were not present in {@code oldIdsCsv} (order preserved: newest first). */
    public static List<Notice> diffNotices(String oldIdsCsv, List<Notice> cur) {
        List<Notice> out = new ArrayList<>();
        if (cur == null || oldIdsCsv == null) return out; // no baseline yet: save only, never alert
        Set<String> old = new HashSet<>();
        if (!oldIdsCsv.isEmpty()) {
            for (String s : oldIdsCsv.split(",")) old.add(s.trim());
        }
        Set<String> seen = new HashSet<>();
        for (Notice n : cur) {
            String id = n.id;
            if (id == null || id.isEmpty()) continue;
            if (!old.contains(id) && seen.add(id)) out.add(n);
        }
        return out;
    }

    // ------------------------------------------------------------ formatting

    /** "🏆 20:50 2026 MBC 방송연예대상 (미나미 MC · 원이 시상자)" -> "20:50 2026 MBC 방송연예대상" */
    public static String shortLabel(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        int i = 0;
        while (i < s.length()) {
            int cp = s.codePointAt(i);
            if (Character.isLetterOrDigit(cp)) break;
            i += Character.charCount(cp);
        }
        s = stripTrailingParen(s.substring(i).trim());
        s = s.replaceAll("\\s+", " ").trim();
        if (s.length() > 38) s = s.substring(0, 37).trim() + "…";
        return s;
    }

    private static String stripTrailingParen(String s) {
        while (true) {
            String t = s.trim();
            if (!(t.endsWith(")") || t.endsWith("）"))) return t;
            int depth = 0;
            int open = -1;
            for (int i = t.length() - 1; i >= 0; i--) {
                char c = t.charAt(i);
                if (c == ')' || c == '）') depth++;
                else if (c == '(' || c == '（') {
                    depth--;
                    if (depth == 0) { open = i; break; }
                }
            }
            if (open <= 0) return t;
            s = t.substring(0, open);
        }
    }

    /** Notification content line, e.g. "2건 · 20:50 2026 MBC 방송연예대상 외 1건". */
    public static String formatScheduleContent(List<String> events) {
        if (events == null || events.isEmpty()) return "";
        String first = shortLabel(events.get(0));
        if (events.size() == 1) return first;
        return events.size() + "건 · " + first + " 외 " + (events.size() - 1) + "건";
    }

    public static String formatScheduleBigText(List<String> events) {
        StringBuilder sb = new StringBuilder();
        if (events == null) return "";
        for (String ev : events) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("• ").append(ev);
        }
        return sb.toString();
    }

    public static String dateLabel(String dateKey) {
        if (dateKey == null) return "";
        if (dateKey.length() == 10 && dateKey.charAt(4) == '-' && dateKey.charAt(7) == '-') {
            return dateKey.substring(5, 7) + "/" + dateKey.substring(8, 10);
        }
        return dateKey;
    }

    /** diffEvents() lines -> compact notification content. */
    public static String formatDiffEventsContent(List<String> diffLines) {
        if (diffLines == null || diffLines.isEmpty()) return "";
        String[] first = splitDiffLine(diffLines.get(0));
        String head = dateLabel(first[0]) + " · " + shortLabel(first[1]);
        if (diffLines.size() == 1) return head;
        return head + " 외 " + (diffLines.size() - 1) + "건";
    }

    public static String formatDiffEventsBigText(List<String> diffLines) {
        StringBuilder sb = new StringBuilder();
        if (diffLines == null) return "";
        for (String line : diffLines) {
            String[] p = splitDiffLine(line);
            if (sb.length() > 0) sb.append('\n');
            sb.append("• ").append(dateLabel(p[0])).append(" · ").append(p[1]);
        }
        return sb.toString();
    }

    private static String[] splitDiffLine(String line) {
        int tab = line.indexOf('\t');
        if (tab < 0) return new String[]{"", line};
        return new String[]{line.substring(0, tab), line.substring(tab + 1)};
    }

    public static String truncate(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() <= max) return t;
        return t.substring(0, Math.max(0, max - 1)).trim() + "…";
    }
}
