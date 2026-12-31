package com.yejun.rescene;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * v1.2.0 — pure-Java data model for the home-screen schedule widget.
 *
 * <p>Mirrors the website's calendar logic (index.html {@code getOfficialEvents} /
 * {@code getNextOfficialSchedule}):</p>
 * <ul>
 *   <li>defaults = {@code RECURRING_EVENTS[MM-DD]} + {@code FIXED_EVENTS[YYYY-MM-DD]}</li>
 *   <li>admin events from {@code GET /api/load} → {@code config.custom_events}
 *       ({@code hidden_default} hides the defaults of that date, like the site),</li>
 *   <li>events are collected from today (KST) forward and cached as a tiny line snapshot
 *       ({@code YYYY-MM-DD<TAB>text}) in SharedPreferences.</li>
 * </ul>
 * No Android imports, so it runs in plain-JVM unit tests.
 */
public final class WidgetData {

    /** How many upcoming (after-today) rows the widget shows. */
    public static final int UPCOMING_LIMIT = 3;
    /** How far ahead the snapshot looks for events (covers yearly recurring dates). */
    public static final int HORIZON_DAYS = 400;

    private static final String[] WEEKDAYS_KO = {"일", "월", "화", "수", "목", "금", "토"};

    private WidgetData() {}

    public static final class Item {
        public final String dateKey; // YYYY-MM-DD (KST)
        public final String text;    // raw event line, e.g. "🏆 20:50 2026 MBC 방송연예대상 (…)"
        public Item(String dateKey, String text) {
            this.dateKey = dateKey == null ? "" : dateKey;
            this.text = text == null ? "" : text;
        }
    }

    /** One row of the admin-managed official schedule ({@code custom_events} in /api/load). */
    public static final class CustomEvent {
        public final String dateKey;
        public final String title;
        public final String time;
        public final String tag;
        public final boolean hiddenDefault;

        public CustomEvent(String dateKey, String title, String time, String tag, boolean hiddenDefault) {
            this.dateKey = dateKey == null ? "" : dateKey;
            this.title = title == null ? "" : title;
            this.time = time == null ? "" : time;
            this.tag = tag == null ? "" : tag;
            this.hiddenDefault = hiddenDefault;
        }

        /** Same text the site's {@code customEventText()} builds: "icon time title". */
        public String text() {
            String icon = tag.trim();
            if (icon.isEmpty()) icon = "📌";
            String tm = time.trim();
            String body = tm.isEmpty() ? (icon + " " + title) : (icon + " " + tm + " " + title);
            return body.trim();
        }
    }

    public static final class Row {
        public final String dday;  // "D-3"
        public final String date;  // "01/02 (토)"
        public final String title; // short label
        public Row(String dday, String date, String title) {
            this.dday = dday;
            this.date = date;
            this.title = title;
        }
    }

    public static final class Model {
        public String dateLabel = "";     // "12.31 (목)"
        public String updatedLabel = "";  // "18:42 기준"
        public boolean hasToday = false;
        public String todayText = "";     // today's events, or the empty-state message
        public final List<Row> rows = new ArrayList<>();
    }

    // ------------------------------------------------------------ custom events

    /** Reads {@code config.custom_events} from GET /api/load JSON. Never returns null. */
    public static List<CustomEvent> parseCustomEvents(String loadJson) {
        List<CustomEvent> out = new ArrayList<>();
        if (loadJson == null || loadJson.isEmpty()) return out;
        Map<String, Object> root;
        try {
            root = MiniJson.parseObject(loadJson);
        } catch (Throwable t) {
            return out;
        }
        if (root == null) return out;
        Object cfg = root.get("config");
        if (!(cfg instanceof Map)) return out;
        Object raw = ((Map<?, ?>) cfg).get("custom_events");
        if (!(raw instanceof List)) return out;
        for (Object o : (List<?>) raw) {
            if (!(o instanceof Map)) continue;
            Map<?, ?> m = (Map<?, ?>) o;
            String dk = str(m.get("date_key")).trim();
            if (!isDateKey(dk)) continue;
            String title = str(m.get("title")).trim();
            if (title.isEmpty()) continue;
            String time = str(m.get("time")).trim();
            String tag = str(m.get("tag")).trim();
            Object hd = m.get("hidden_default");
            boolean hidden = Boolean.TRUE.equals(hd) || "true".equalsIgnoreCase(str(hd).trim())
                    || "1".equals(str(hd).trim());
            out.add(new CustomEvent(dk, title, time, tag, hidden));
        }
        return out;
    }

    private static String str(Object o) {
        return o instanceof String ? (String) o : "";
    }

    // -------------------------------------------------------------- collection

    /**
     * Events from {@code todayKey} forward (site order per date: recurring, fixed, admin),
     * capped at {@code maxItems} entries. Mirrors the site's
     * {@code getOfficialEvents()} + {@code getNextOfficialSchedule()}.
     */
    public static List<Item> buildUpcoming(ResceneData.EventsData data,
                                           List<CustomEvent> customs,
                                           String todayKey,
                                           int maxItems) {
        List<Item> out = new ArrayList<>();
        if (data == null || !isDateKey(todayKey) || maxItems <= 0) return out;

        Map<String, List<CustomEvent>> byDate = new LinkedHashMap<>();
        if (customs != null) {
            for (CustomEvent c : customs) {
                if (c == null || !isDateKey(c.dateKey)) continue;
                List<CustomEvent> l = byDate.get(c.dateKey);
                if (l == null) {
                    l = new ArrayList<>();
                    byDate.put(c.dateKey, l);
                }
                l.add(c);
            }
        }

        long baseMs = dateKeyToUtcMs(todayKey);
        for (int i = 0; i <= HORIZON_DAYS && out.size() < maxItems; i++) {
            String dk = utcMsToDateKey(baseMs + i * 86400000L);
            List<CustomEvent> cs = byDate.get(dk);
            boolean hideDefault = false;
            if (cs != null) {
                for (CustomEvent c : cs) if (c.hiddenDefault) hideDefault = true;
            }
            List<String> events = new ArrayList<>();
            if (!hideDefault) {
                List<String> rec = data.recurring.get(dk.substring(5));
                if (rec != null) events.addAll(rec);
                List<String> fx = data.fixed.get(dk);
                if (fx != null) events.addAll(fx);
            }
            if (cs != null) {
                for (CustomEvent c : cs) {
                    String t = c.text();
                    if (!t.isEmpty()) events.add(t);
                }
            }
            for (String ev : events) {
                if (out.size() >= maxItems) break;
                if (ev == null) continue;
                String t = ev.trim();
                if (t.isEmpty()) continue;
                out.add(new Item(dk, t));
            }
        }
        return out;
    }

    // ---------------------------------------------------------- cache snapshot

    /** One item per line: {@code YYYY-MM-DD<TAB>text}. */
    public static String encodeSnapshot(List<Item> items) {
        StringBuilder sb = new StringBuilder();
        if (items == null) return "";
        for (Item it : items) {
            if (it == null || !isDateKey(it.dateKey)) continue;
            String t = it.text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
            if (t.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(it.dateKey).append('\t').append(t);
        }
        return sb.toString();
    }

    public static List<Item> decodeSnapshot(String snapshot) {
        List<Item> out = new ArrayList<>();
        if (snapshot == null || snapshot.isEmpty()) return out;
        String[] lines = snapshot.split("\n");
        for (String line : lines) {
            if (line == null) continue;
            int tab = line.indexOf('\t');
            if (tab != 10) continue;
            String dk = line.substring(0, tab);
            if (!isDateKey(dk)) continue;
            String t = line.substring(tab + 1).trim();
            if (t.isEmpty()) continue;
            out.add(new Item(dk, t));
        }
        return out;
    }

    // ------------------------------------------------------------- view model

    public static Model buildModel(List<Item> items, long updatedAtMs, long nowMs) {
        Model m = new Model();
        String todayKey = ResceneData.dateKeyKst(nowMs);
        m.dateLabel = dateLabel(todayKey);
        m.updatedLabel = updatedLabel(updatedAtMs, nowMs);

        List<Item> todays = new ArrayList<>();
        if (items != null) {
            for (Item it : items) {
                if (it != null && todayKey.equals(it.dateKey)) todays.add(it);
            }
        }
        m.hasToday = !todays.isEmpty();
        m.todayText = m.hasToday ? formatToday(todays) : "오늘은 예정된 공식 일정이 없어요";

        if (items != null) {
            for (Item it : items) {
                if (m.rows.size() >= UPCOMING_LIMIT) break;
                if (it == null || it.dateKey.compareTo(todayKey) <= 0) continue;
                long days = daysBetween(todayKey, it.dateKey);
                if (days <= 0) continue;
                String title = ResceneData.shortLabel(it.text);
                if (title.isEmpty()) title = ResceneData.truncate(it.text, 40);
                m.rows.add(new Row("D-" + days, rowDateLabel(it.dateKey), title));
            }
        }
        return m;
    }

    /** "12.31 (목)" */
    public static String dateLabel(String dateKey) {
        if (!isDateKey(dateKey)) return "";
        int dow = weekdayIndex(dateKey);
        return dateKey.substring(5, 7) + "." + dateKey.substring(8, 10) + " (" + WEEKDAYS_KO[dow] + ")";
    }

    /** "01/02 (토)" */
    public static String rowDateLabel(String dateKey) {
        if (!isDateKey(dateKey)) return "";
        int dow = weekdayIndex(dateKey);
        return dateKey.substring(5, 7) + "/" + dateKey.substring(8, 10) + " (" + WEEKDAYS_KO[dow] + ")";
    }

    /** Today's events as at most two lines: "first\nsecond 외 N건". */
    public static String formatToday(List<Item> todays) {
        if (todays == null || todays.isEmpty()) return "오늘은 예정된 공식 일정이 없어요";
        List<String> labels = new ArrayList<>();
        for (Item it : todays) {
            String s = ResceneData.shortLabel(it.text);
            if (s.isEmpty()) s = ResceneData.truncate(it.text, 40);
            labels.add(s);
        }
        if (labels.size() == 1) return labels.get(0);
        if (labels.size() == 2) return labels.get(0) + "\n" + labels.get(1);
        return labels.get(0) + "\n" + labels.get(1) + " 외 " + (labels.size() - 2) + "건";
    }

    /** "18:42 기준" when updated today (KST), "12.30 18:42 기준" otherwise, "" when never. */
    public static String updatedLabel(long updatedAtMs, long nowMs) {
        if (updatedAtMs <= 0L) return "";
        TimeZone kst = TimeZone.getTimeZone(ResceneData.KST);
        String today = ResceneData.dateKeyKst(nowMs);
        String day = ResceneData.dateKeyKst(updatedAtMs);
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.KOREA);
        hm.setTimeZone(kst);
        String t = hm.format(new Date(updatedAtMs));
        if (today.equals(day)) return t + " 기준";
        SimpleDateFormat md = new SimpleDateFormat("M/d HH:mm", Locale.KOREA);
        md.setTimeZone(kst);
        return md.format(new Date(updatedAtMs)) + " 기준";
    }

    // ------------------------------------------------------------- date utils

    public static boolean isDateKey(String s) {
        if (s == null || s.length() != 10) return false;
        if (s.charAt(4) != '-' || s.charAt(7) != '-') return false;
        for (int i = 0; i < 10; i++) {
            if (i == 4 || i == 7) continue;
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        int mo = Integer.parseInt(s.substring(5, 7));
        int d = Integer.parseInt(s.substring(8, 10));
        return mo >= 1 && mo <= 12 && d >= 1 && d <= 31;
    }

    /** YYYY-MM-DD → epoch ms at 00:00 UTC (date-key arithmetic only). */
    public static long dateKeyToUtcMs(String dateKey) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US);
        c.clear();
        c.set(Integer.parseInt(dateKey.substring(0, 4)),
                Integer.parseInt(dateKey.substring(5, 7)) - 1,
                Integer.parseInt(dateKey.substring(8, 10)));
        return c.getTimeInMillis();
    }

    public static String utcMsToDateKey(long utcMs) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(utcMs));
    }

    public static long daysBetween(String fromKey, String toKey) {
        if (!isDateKey(fromKey) || !isDateKey(toKey)) return -1;
        long diff = dateKeyToUtcMs(toKey) - dateKeyToUtcMs(fromKey);
        return Math.round(diff / 86400000.0);
    }

    private static int weekdayIndex(String dateKey) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US);
        c.setTimeInMillis(dateKeyToUtcMs(dateKey));
        int dow = c.get(Calendar.DAY_OF_WEEK) - 1; // Calendar.SUNDAY = 1 → 0
        return (dow + 7) % 7;
    }
}
