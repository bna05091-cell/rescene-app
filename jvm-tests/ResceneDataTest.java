import com.yejun.rescene.HttpFetcher;
import com.yejun.rescene.MiniJson;
import com.yejun.rescene.OfflineLogic;
import com.yejun.rescene.OfflinePageStore;
import com.yejun.rescene.PlaybackLogic;
import com.yejun.rescene.ReleaseLogic;
import com.yejun.rescene.ResceneData;
import com.yejun.rescene.WidgetData;
import com.yejun.rescene.WidgetLogic;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * Plain-JVM unit tests for the pure-Java logic (no JUnit / Android dependencies).
 * Run: ./jvm-tests/run-tests.sh
 */
public class ResceneDataTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(boolean cond, String name) {
        if (cond) {
            passed++;
            System.out.println("  PASS  " + name);
        } else {
            failed++;
            System.out.println("  FAIL  " + name);
        }
    }

    private static void eq(Object expected, Object actual, String name) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (ok) {
            passed++;
            System.out.println("  PASS  " + name);
        } else {
            failed++;
            System.out.println("  FAIL  " + name + "\n        expected: " + expected + "\n        actual:   " + actual);
        }
    }

    public static void main(String[] args) throws Exception {
        String indexPath = args.length > 0 ? args[0] : "/workspace/rescene-web-deploy/index.html";
        String html = new String(Files.readAllBytes(Paths.get(indexPath)), StandardCharsets.UTF_8);

        System.out.println("[1] FIXED_EVENTS / RECURRING_EVENTS parsing from live homepage HTML");
        ResceneData.EventsData data = ResceneData.parseEvents(html);
        check(data != null, "parseEvents returns data");
        check(data != null && data.fixed.size() > 40, "FIXED_EVENTS has >40 dates (" + (data == null ? 0 : data.fixed.size()) + ")");
        check(data != null && data.recurring.size() == 6, "RECURRING_EVENTS has 6 entries (" + (data == null ? 0 : data.recurring.size()) + ")");

        List<String> dec29 = ResceneData.eventsOn(html, "2026-12-29");
        eq(3, dec29.size(), "2026-12-29 has 3 fixed events");
        eq("📺 10:00 MBC 가요대제전 단독 사전녹화 (500명+예비 20명 원복 확정)", dec29.get(0), "first 12-29 event text exact");
        eq("🛍 CU 리센느 삼각김밥 6종 출시", dec29.get(2), "last 12-29 event text exact");
        eq("3건 · 10:00 MBC 가요대제전 단독 사전녹화 외 2건",
                ResceneData.formatScheduleContent(dec29), "formatScheduleContent real 12-29");

        List<String> dec28 = ResceneData.eventsOn(html, "2026-12-28");
        eq(0, dec28.size(), "2026-12-28 has no official events");

        List<String> nov29 = ResceneData.eventsOn(html, "2026-11-29");
        eq(2, nov29.size(), "2026-11-29 combines recurring + fixed");
        eq("🎂 미나미 생일 (2006년생)", nov29.get(0), "recurring event comes first (site order)");
        eq("📺 KBS2 〈1박 2일〉 출연 (전원)", nov29.get(1), "fixed event second");

        List<String> mar26 = ResceneData.eventsOn(html, "2026-03-26");
        eq(1, mar26.size(), "2026-03-26 recurring debut anniversary");
        eq("🎉 리센느 데뷔 기념일 (2024.03.26)", mar26.get(0), "recurring debut text");

        System.out.println("[2] Notification formatting (steering example)");
        List<String> two = java.util.Arrays.asList(
                "🏆 20:50 2026 MBC 방송연예대상 (미나미 MC · 원이 시상자)",
                "📺 19:00 UP 코노 시즌 2 MC");
        eq("2건 · 20:50 2026 MBC 방송연예대상 외 1건",
                ResceneData.formatScheduleContent(two), "steering example content string");
        eq("20:50 2026 MBC 방송연예대상",
                ResceneData.shortLabel("🏆 20:50 2026 MBC 방송연예대상 (미나미 MC · 원이 시상자)"),
                "shortLabel strips emoji + trailing paren");
        eq("• 🏆 20:50 2026 MBC 방송연예대상 (미나미 MC · 원이 시상자)\n• 📺 19:00 UP 코노 시즌 2 MC",
                ResceneData.formatScheduleBigText(two), "bigText lists all events");
        eq("미니 4집 《PULSE》 · 타이틀 〈With〉 발매",
                ResceneData.shortLabel("💿 미니 4집 《PULSE》 · 타이틀 〈With〉 발매"), "shortLabel keeps inner brackets");
        check(ResceneData.shortLabel("📺 아주 긴 일정 제목이 계속 이어져서 마흔 글자가 넘어가는 경우 테스트 문장입니다").endsWith("…"),
                "shortLabel truncates long text with ellipsis");

        System.out.println("[3] Snapshot & new-event diff");
        String snap1 = ResceneData.encodeEventSnapshot(data);
        String snap2 = ResceneData.encodeEventSnapshot(data);
        eq(snap1, snap2, "snapshot is deterministic");
        eq(0, ResceneData.diffEvents(snap1, data).size(), "no diff against itself");

        String added = html.replace("\"2026-12-28\": [", "\"2026-12-28\": [\"📢 테스트 새 일정\", \"📺 15:00 테스트 방송\"], \"2099-01-01\": [");
        // Simpler: directly inject a brand-new date entry right after FIXED_EVENTS = {
        String added2 = html.replace("const FIXED_EVENTS = {", "const FIXED_EVENTS = {\n    \"2027-03-01\": [\"📢 새 일정 테스트\", \"🎤 19:00 테스트 콘서트 (서울)\"],");
        ResceneData.EventsData cur2 = ResceneData.parseEvents(added2);
        List<String> diff = ResceneData.diffEvents(snap1, cur2);
        eq(2, diff.size(), "two new events detected");
        eq("2027-03-01\t📢 새 일정 테스트", diff.get(0), "diff line keeps date + text");
        eq("03/01 · 새 일정 테스트 외 1건", ResceneData.formatDiffEventsContent(diff), "diff content summary");
        String snapNew = ResceneData.encodeEventSnapshot(cur2);
        eq(0, ResceneData.diffEvents(snapNew, cur2).size(), "diff empty after new snapshot saved");
        check(ResceneData.diffEvents(snapNew, data).isEmpty(), "removed event is not reported as new");

        System.out.println("[4] /api/load notices parsing (escaped JSON like Flask jsonify)");
        String loadJson = "{\"chats\":[{\"id\":1,\"text\":\"\\ucc44\\ud305\"}],\"photos\":[],"
                + "\"notices\":["
                + "{\"created_at\":1797949829385,\"id\":\"n_1797949829374_e52d73\",\"text\":\"\\uc5f0\\uc2b5 \\uacf5\\uc9c0 \\uc0c8 \\uae00\",\"time_label\":\"\\ubc29\\uae08\"},"
                + "{\"created_at\":1797850000000,\"id\":\"n_1700000000000_abc123\",\"text\":\"\\uc774\\uc804 \\uacf5\\uc9c0\",\"time_label\":\"\\uc5b4\\uc81c\"}]}";
        List<ResceneData.Notice> notices = ResceneData.parseNotices(loadJson);
        check(notices != null && notices.size() == 2, "parseNotices returns 2 notices");
        eq("연습 공지 새 글", notices.get(0).text, "unicode escapes decoded");
        eq("n_1797949829374_e52d73", notices.get(0).id, "live-format string notice id parsed");
        eq("n_1797949829374_e52d73,n_1700000000000_abc123", ResceneData.encodeNoticeIds(notices), "encodeNoticeIds csv");
        List<ResceneData.Notice> newOnes = ResceneData.diffNotices("n_1700000000000_abc123", notices);
        eq(1, newOnes.size(), "diffNotices finds only the new notice");
        eq("연습 공지 새 글", newOnes.get(0).text, "new notice text");
        eq(0, ResceneData.diffNotices("n_1797949829374_e52d73,n_1700000000000_abc123", notices).size(), "no new notice after snapshot");
        List<ResceneData.Notice> firstRun = ResceneData.diffNotices(null, notices);
        eq(0, firstRun.size(), "baseline (null) never alerts on existing notices");
        List<ResceneData.Notice> numericIds = ResceneData.parseNotices("{\"notices\":[{\"id\":12,\"text\":\"a\"},{\"id\":11,\"text\":\"b\"}]}");
        eq("12,11", ResceneData.encodeNoticeIds(numericIds), "numeric notice ids tolerated");

        System.out.println("[5] MiniJson");
        Object parsed = MiniJson.parse("{\"a\":[1,2.5,true,false,null,\"x\\\"y\\u0041\"],\"b\":{\"k\":\"v\"}}");
        check(parsed instanceof Map, "parses nested object");
        Map<?, ?> m = (Map<?, ?>) parsed;
        List<?> arr = (List<?>) m.get("a");
        eq(1L, arr.get(0), "integer parsed as Long");
        eq(2.5, arr.get(1), "decimal parsed as Double");
        eq(Boolean.TRUE, arr.get(2), "true");
        eq(Boolean.FALSE, arr.get(3), "false");
        eq(null, arr.get(4), "null");
        eq("x\"yA", arr.get(5), "string escapes + \\u");
        eq(null, MiniJson.parse("{broken"), "malformed JSON returns null");

        System.out.println("[6] GitHub release parsing + semver compare");
        String releaseJson = "{\"tag_name\":\"v1.0.1\",\"html_url\":\"https://github.com/bna05091-cell/rescene-app/releases/tag/v1.0.1\","
                + "\"body\":\"## 변경 사항\\n- 알림 개선\\n- 버그 수정\","
                + "\"assets\":[{\"name\":\"notes.txt\",\"browser_download_url\":\"https://example.com/notes.txt\"},"
                + "{\"name\":\"RESCENE-App-v1.0.1.apk\",\"browser_download_url\":\"https://github.com/bna05091-cell/rescene-app/releases/download/v1.0.1/RESCENE-App-v1.0.1.apk\"}]}";
        ReleaseLogic.ReleaseInfo info = ReleaseLogic.parseLatestRelease(releaseJson);
        check(info != null, "release parsed");
        eq("1.0.1", info.version, "v prefix removed from tag_name");
        eq("v1.0.1", info.tagName, "raw tag preserved");
        eq("https://github.com/bna05091-cell/rescene-app/releases/download/v1.0.1/RESCENE-App-v1.0.1.apk", info.apkUrl, "apk asset url selected");
        check(info.body.contains("알림 개선"), "release body parsed");

        ReleaseLogic.ReleaseInfo noApk = ReleaseLogic.parseLatestRelease(
                "{\"tag_name\":\"2.0.0\",\"html_url\":\"https://github.com/x/y/releases/tag/2.0.0\",\"assets\":[]}");
        check(noApk != null && noApk.apkUrl == null && noApk.htmlUrl != null, "no .apk asset -> apkUrl null, htmlUrl kept");
        eq(null, ReleaseLogic.parseLatestRelease("{\"assets\":[]}"), "missing tag_name -> null");
        eq(null, ReleaseLogic.parseLatestRelease("Not Found"), "404 body -> null");

        check(ReleaseLogic.isNewerVersion("1.0.0", "1.0.1"), "1.0.0 < 1.0.1");
        check(!ReleaseLogic.isNewerVersion("v1.0.0", "1.0.0"), "v1.0.0 == 1.0.0 (not newer)");
        check(ReleaseLogic.isNewerVersion("1.0.9", "1.0.10"), "1.0.9 < 1.0.10 (numeric, not string)");
        check(!ReleaseLogic.isNewerVersion("1.0.10", "1.0.9"), "1.0.10 > 1.0.9");
        check(ReleaseLogic.isNewerVersion("1.0.0", "v1.1.0"), "v prefix accepted on latest");
        check(ReleaseLogic.isNewerVersion("1.0.0", "2.0"), "missing segment treated as 0");
        check(ReleaseLogic.isNewerVersion("1.2.3", "1.2.3.1"), "4th segment newer");
        check(ReleaseLogic.isNewerVersion("1.0.0", "1.0.1-beta"), "prerelease suffix of higher version");
        check(!ReleaseLogic.isNewerVersion("1.0.0", "1.0.0-beta"), "same numeric with prerelease not newer");
        check(!ReleaseLogic.isNewerVersion("1.0.0", ""), "empty latest invalid");
        check(!ReleaseLogic.isNewerVersion("1.0.0", "abc"), "non-numeric latest invalid");
        check(!ReleaseLogic.isNewerVersion("1.0.0", "1.0.x"), "bad segment invalid");
        check(!ReleaseLogic.isNewerVersion("", "1.0.1"), "empty current invalid");
        check(!ReleaseLogic.isNewerVersion("1.0.0", "1.0.0"), "equal is not newer");

        String longBody = new String(new char[600]).replace('\0', 'A');
        String sum = ReleaseLogic.summarizeBody(longBody, 400);
        check(sum.length() <= 400 && sum.endsWith("…"), "summarizeBody caps at 400 chars with ellipsis");
        eq("짧은 노트", ReleaseLogic.summarizeBody("  짧은 노트  ", 400), "summarizeBody trims short body");
        eq("", ReleaseLogic.summarizeBody(null, 400), "summarizeBody null -> empty");

        System.out.println("[7] KST date key");
        eq("2026-12-29", ResceneData.dateKeyKst(Instant.parse("2026-12-28T15:00:00Z").toEpochMilli()), "15:00Z = next day 00:00 KST");
        eq("2026-12-28", ResceneData.dateKeyKst(Instant.parse("2026-12-28T14:59:59Z").toEpochMilli()), "14:59:59Z = 23:59:59 KST same day");

        System.out.println("[8] HttpFetcher gzip decoding + UA/timeouts (v1.1.0)");
        StringBuilder plainBuilder = new StringBuilder();
        for (int i = 0; i < 80; i++) plainBuilder.append("RESCENE gzip 테스트 — 540KB HTML 대신 120KB. ");
        byte[] plain = plainBuilder.toString().getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream gzBuf = new ByteArrayOutputStream();
        GZIPOutputStream gz = new GZIPOutputStream(gzBuf);
        gz.write(plain);
        gz.finish();
        gz.close();
        byte[] gzBytes = gzBuf.toByteArray();
        check(gzBytes.length < plain.length, "gzip output smaller than plain");
        InputStream dec = HttpFetcher.maybeGunzip(new ByteArrayInputStream(gzBytes), "gzip");
        eq(new String(plain, StandardCharsets.UTF_8),
                new String(HttpFetcher.readAll(dec, 0), StandardCharsets.UTF_8), "Content-Encoding: gzip decoded");
        dec.close();
        InputStream pass = HttpFetcher.maybeGunzip(new ByteArrayInputStream(plain), null);
        eq(new String(plain, StandardCharsets.UTF_8),
                new String(HttpFetcher.readAll(pass, 0), StandardCharsets.UTF_8), "null Content-Encoding passes through");
        InputStream upper = HttpFetcher.maybeGunzip(new ByteArrayInputStream(gzBytes), "GZIP");
        eq(new String(plain, StandardCharsets.UTF_8),
                new String(HttpFetcher.readAll(upper, 0), StandardCharsets.UTF_8), "Content-Encoding is case-insensitive");
        InputStream combo = HttpFetcher.maybeGunzip(new ByteArrayInputStream(gzBytes), "gzip, br");
        eq(new String(plain, StandardCharsets.UTF_8),
                new String(HttpFetcher.readAll(combo, 0), StandardCharsets.UTF_8), "multi-value Content-Encoding containing gzip");
        boolean tooLarge = false;
        try {
            HttpFetcher.readAll(new ByteArrayInputStream(new byte[100]), 10);
        } catch (java.io.IOException e) {
            tooLarge = true;
        }
        check(tooLarge, "readAll rejects responses over maxBytes");
        check(HttpFetcher.UA.contains("RESCENE-App/1.2.3"), "User-Agent reports RESCENE-App/1.2.3");
        eq(10000, HttpFetcher.DEFAULT_TIMEOUT_MS, "default timeout is 10s");

        System.out.println("[9] PlaybackLogic — MediaSession helpers (v1.1.0)");
        eq(0L, PlaybackLogic.clampPosition(-5L, 1000L), "negative position clamped to 0");
        eq(1000L, PlaybackLogic.clampPosition(5000L, 1000L), "position clamped to duration");
        eq(2500L, PlaybackLogic.clampPosition(2500L, 0L), "unknown duration keeps position");
        eq(0L, PlaybackLogic.clampPosition(-1L, -1L), "negative position + unknown duration -> 0");
        eq(1.0f, PlaybackLogic.speedFor(true), "playing speed is 1.0");
        eq(0.0f, PlaybackLogic.speedFor(false), "paused speed is 0.0");
        eq("PLAYING", PlaybackLogic.stateName(true), "state name PLAYING");
        eq("PAUSED", PlaybackLogic.stateName(false), "state name PAUSED");
        eq("seek:1234", PlaybackLogic.seekCommand(1234L), "seek command format");
        eq(1234L, PlaybackLogic.parseSeekCommand("seek:1234"), "seek command round trip");
        eq(-1L, PlaybackLogic.parseSeekCommand("pause"), "non-seek command -> -1");
        eq(-1L, PlaybackLogic.parseSeekCommand("seek:abc"), "invalid seek -> -1");
        eq(0L, PlaybackLogic.parseSeekCommand("seek:-50"), "negative seek clamped to 0");
        eq("12.345", PlaybackLogic.seekSeconds(12345L), "seek seconds: 3 decimals with a dot");
        eq("0.000", PlaybackLogic.seekSeconds(-1L), "negative seek seconds -> 0.000");
        eq(PlaybackLogic.metadataKey("With", "《PULSE》", 30000, "a"),
                PlaybackLogic.metadataKey("With", "《PULSE》", 30000, "a"), "metadata key stable");
        check(!PlaybackLogic.metadataKey("With", "", 30000, "a")
                        .equals(PlaybackLogic.metadataKey("With", "", 30000, "b")),
                "metadata key changes with art");
        check(PlaybackLogic.stateKey(true, "With", "PULSE", 30000, 1000)
                        .equals(PlaybackLogic.stateKey(true, "With", "PULSE", 30000, 9000)),
                "playing state key ignores position (dedupe)");
        check(!PlaybackLogic.stateKey(false, "With", "PULSE", 30000, 1000)
                        .equals(PlaybackLogic.stateKey(false, "With", "PULSE", 30000, 2000)),
                "paused state key includes position");

        System.out.println("[10] WidgetData — home-screen widget / offline snapshot (v1.2.0)");
        List<WidgetData.Item> snapItems = WidgetData.buildUpcoming(data, null, "2026-12-31", 16);
        check(snapItems.size() == 16, "buildUpcoming returns maxItems (" + snapItems.size() + ")");
        eq("2026-12-31", snapItems.get(0).dateKey, "snapshot starts today (KST)");
        boolean sorted = true;
        for (int i = 1; i < snapItems.size(); i++) {
            if (snapItems.get(i).dateKey.compareTo(snapItems.get(i - 1).dateKey) < 0) sorted = false;
        }
        check(sorted, "snapshot is sorted by date");
        eq("2027-01-01", snapItems.get(3).dateKey, "4th item is the next day after 3 today events");

        // Annual recurring dates are synthesized for future years within the horizon
        List<WidgetData.Item> far = WidgetData.buildUpcoming(data, null, "2027-03-01", 60);
        boolean hasDebut = false;
        for (WidgetData.Item it : far) {
            if ("2027-03-26".equals(it.dateKey) && it.text.contains("데뷔 기념일")) hasDebut = true;
        }
        check(hasDebut, "recurring anniversary generated for next year (2027-03-26)");

        // Admin custom_events from /api/load JSON (hidden_default hides that day's defaults)
        String wLoadJson = "{\"config\":{\"custom_events\":["
                + "{\"date_key\":\"2027-01-01\",\"title\":\"테스트 일정\",\"time\":\"18:00\",\"tag\":\"⭐\",\"hidden_default\":true}"
                + "]}}";
        List<WidgetData.CustomEvent> customs = WidgetData.parseCustomEvents(wLoadJson);
        eq(1, customs.size(), "parseCustomEvents reads config.custom_events");
        eq("⭐ 18:00 테스트 일정", customs.get(0).text(), "custom event text mirrors the site");
        List<WidgetData.Item> customUp = WidgetData.buildUpcoming(data, customs, "2027-01-01", 5);
        eq("2027-01-01", customUp.get(0).dateKey, "custom day present");
        eq("⭐ 18:00 테스트 일정", customUp.get(0).text, "hidden_default hides default events, admin event remains");
        eq("2027-01-02", customUp.get(1).dateKey, "next default day still follows");

        // Snapshot encode/decode round trip
        String enc = WidgetData.encodeSnapshot(snapItems);
        List<WidgetData.Item> wDec = WidgetData.decodeSnapshot(enc);
        eq(snapItems.size(), wDec.size(), "snapshot encode/decode round trip count");
        eq(snapItems.get(0).text, wDec.get(0).text, "snapshot round trip text");
        eq(0, WidgetData.decodeSnapshot("garbage\n\t\n2026-1-1\tx").size(), "decoder ignores malformed lines");

        // Widget view model (now = 2026-12-31 12:00 KST)
        long nowMs = java.time.Instant.parse("2026-12-31T03:00:00Z").toEpochMilli();
        WidgetData.Model model = WidgetData.buildModel(snapItems, nowMs - 3600_000L, nowMs);
        eq("12.31 (목)", model.dateLabel, "header date label with weekday");
        eq("11:00 기준", model.updatedLabel, "updated label same KST day (HH:mm 기준)");
        check(model.hasToday, "hasToday true on 2026-12-31");
        check(model.todayText.startsWith("19:00 UP 코노 시즌 2 MC\n") && model.todayText.endsWith(" 외 1건"),
                "today text = 2 lines + 외 N건 (" + model.todayText.replace("\n", " / ") + ")");
        eq(3, model.rows.size(), "upcoming rows capped at 3");
        eq("D-1", model.rows.get(0).dday, "next-day row D-1");
        eq("01/01 (금)", model.rows.get(0).date, "row date label MM/DD (요일)");

        // Empty today + stale snapshot rollover (items all in the past)
        WidgetData.Model empty = WidgetData.buildModel(new java.util.ArrayList<WidgetData.Item>(), 0L, nowMs);
        eq("오늘은 예정된 공식 일정이 없어요", empty.todayText, "empty-today message");
        eq(0, empty.rows.size(), "no upcoming rows when snapshot is empty");
        eq("", empty.updatedLabel, "never-updated label is empty");
        WidgetData.Model rollover = WidgetData.buildModel(snapItems, nowMs, nowMs + 2 * 86400000L);
        eq("D-1", rollover.rows.get(0).dday, "stale cache recomputes D-day from dateKey (01/02 -> D-1 on 01/01)");
        eq("12/31 12:00 기준", WidgetData.updatedLabel(nowMs, nowMs + 2 * 86400000L), "older update shows M/d HH:mm 기준");

        System.out.println();
        System.out.println("[11] Offline snapshot — saved HTML store + banner/retry rules (v1.2.1)");
        String host = "ji1313.pythonanywhere.com";
        check(OfflineLogic.isCacheablePageUrl("https://ji1313.pythonanywhere.com/", host), "root URL is cacheable");
        check(OfflineLogic.isCacheablePageUrl("https://ji1313.pythonanywhere.com/arcade/", host), "arcade page is cacheable");
        check(OfflineLogic.isCacheablePageUrl("https://www.ji1313.pythonanywhere.com/", host), "www host is cacheable");
        check(!OfflineLogic.isCacheablePageUrl("http://ji1313.pythonanywhere.com/", host), "http URL is not cached");
        check(!OfflineLogic.isCacheablePageUrl("https://example.com/", host), "other host is not cached");
        check(!OfflineLogic.isCacheablePageUrl("https://ji1313.pythonanywhere.com/api/load", host), "api endpoint is not cached");
        check(!OfflineLogic.isCacheablePageUrl("https://ji1313.pythonanywhere.com/hero-bg.jpg", host), "image asset is not cached");
        check(!OfflineLogic.isCacheablePageUrl("https://ji1313.pythonanywhere.com/bgm.mp3", host), "audio asset is not cached");
        check(OfflineLogic.looksLikeHtmlDocument(html), "live homepage HTML passes looksLikeHtmlDocument");
        check(!OfflineLogic.looksLikeHtmlDocument("{\"ok\":true}"), "tiny JSON is not an HTML document");
        check(!OfflineLogic.looksLikeHtmlDocument(null), "null is not an HTML document");
        check(!OfflineLogic.looksLikeHtmlDocument("x".repeat(5000)), "long plain text without <html is not an HTML document");
        check(OfflineLogic.shouldRefreshSnapshot(false, null, 0L, "https://ji1313.pythonanywhere.com/", 1000L, 600000L),
                "missing snapshot → refresh");
        check(!OfflineLogic.shouldRefreshSnapshot(true, "https://ji1313.pythonanywhere.com/", 1000L,
                "https://ji1313.pythonanywhere.com/", 1000L + 599999L, 600000L), "fresh snapshot for same URL → no refresh");
        check(OfflineLogic.shouldRefreshSnapshot(true, "https://ji1313.pythonanywhere.com/", 1000L,
                "https://ji1313.pythonanywhere.com/", 1000L + 600000L, 600000L), "stale snapshot → refresh");
        check(OfflineLogic.shouldRefreshSnapshot(true, "https://ji1313.pythonanywhere.com/", 1000L,
                "https://ji1313.pythonanywhere.com/arcade/", 2000L, 600000L), "different URL → refresh");
        check(!OfflineLogic.canServeSnapshot(false, "https://ji1313.pythonanywhere.com/", false), "no snapshot → cannot serve");
        check(!OfflineLogic.canServeSnapshot(true, "https://ji1313.pythonanywhere.com/", true), "already retried → cannot serve again");
        check(OfflineLogic.canServeSnapshot(true, "https://ji1313.pythonanywhere.com/", false), "snapshot + not retried → serve");
        check(OfflineLogic.shouldShowOfflineBanner(false, false, false, false, false, false), "banner on when network offline");
        check(OfflineLogic.shouldShowOfflineBanner(true, true, false, false, false, false), "banner on from a failed load even if ConnectivityManager says online");
        check(!OfflineLogic.shouldShowOfflineBanner(true, false, false, false, false, false), "banner off when online and healthy");
        check(!OfflineLogic.shouldShowOfflineBanner(false, true, true, false, true, false), "banner hidden under splash");
        check(!OfflineLogic.shouldShowOfflineBanner(false, true, true, false, false, true), "banner hidden in fullscreen video");
        check(OfflineLogic.shouldShowOfflineBanner(true, false, true, false, false, false), "banner on while snapshot page is shown");

        // File store round trip in a temp directory (filesDir on device)
        File tmpDir = Files.createTempDirectory("rescene-offline").toFile();
        check(!OfflinePageStore.hasSavedPage(tmpDir), "empty dir has no snapshot");
        check(OfflinePageStore.readBytes(tmpDir) == null, "readBytes null without snapshot");
        check(!OfflinePageStore.save(tmpDir, "too small"), "tiny body is rejected");
        check(OfflinePageStore.save(tmpDir, html), "live homepage HTML is saved");
        check(OfflinePageStore.hasSavedPage(tmpDir), "snapshot exists after save");
        eq(html, OfflinePageStore.read(tmpDir), "snapshot round trip is byte-exact");
        String html2 = html.replace("</title>", "</title><!-- v2 -->");
        check(OfflinePageStore.save(tmpDir, html2), "snapshot is replaced atomically");
        eq(html2, OfflinePageStore.read(tmpDir), "replaced snapshot read back");
        File[] leftovers = tmpDir.listFiles((d, n) -> n.endsWith(".tmp"));
        check(leftovers == null || leftovers.length == 0, "no temp file left behind");
        for (File f : tmpDir.listFiles()) f.delete();
        tmpDir.delete();

        System.out.println();
        System.out.println("[12] Chromium error-page guards + loadDataWithBaseURL snapshot injection (v1.2.2)");
        // URL scheme of Chromium's own error page
        check(OfflineLogic.isChromiumErrorUrl("chrome-error://chromewebdata/"), "chrome-error:// URL is an error page");
        check(OfflineLogic.isChromiumErrorUrl("chrome://chromewebdata"), "chrome://chromewebdata URL is an error page");
        check(!OfflineLogic.isChromiumErrorUrl("https://ji1313.pythonanywhere.com/"), "live site URL is not an error page");
        check(!OfflineLogic.isChromiumErrorUrl(null), "null URL is not an error page");
        // Title of Chromium's error page (Korean + English)
        check(OfflineLogic.isChromiumErrorTitle("웹페이지를 사용할 수 없음"), "Korean error title detected");
        check(OfflineLogic.isChromiumErrorTitle("웹 페이지를 사용할 수 없음"), "Korean error title (spaced) detected");
        check(OfflineLogic.isChromiumErrorTitle("Webpage not available"), "English error title detected");
        check(OfflineLogic.isChromiumErrorTitle("This site can’t be reached"), "Chrome 'can’t be reached' title detected");
        check(OfflineLogic.isChromiumErrorTitle("ERR_INTERNET_DISCONNECTED"), "ERR_ title detected");
        check(!OfflineLogic.isChromiumErrorTitle("RESCENE · PULSE — 리센느 팬 아카이브"), "live site title is not an error title");
        check(!OfflineLogic.isChromiumErrorTitle(""), "empty title is not an error title");
        check(!OfflineLogic.isChromiumErrorTitle(null), "null title is not an error title");
        // Body text of Chromium's error page
        check(OfflineLogic.looksLikeChromiumErrorBody("웹페이지를 사용할 수 없음\n다음 이유로 https://ji1313.pythonanywhere.com/의 웹페이지를 로드할 수 없습니다.\nnet::ERR_INTERNET_DISCONNECTED"),
                "Chromium error page body detected (ERR_)");
        check(OfflineLogic.looksLikeChromiumErrorBody("Webpage not available net::ERR_NAME_NOT_RESOLVED"), "English error body detected");
        check(!OfflineLogic.looksLikeChromiumErrorBody("오늘의 리센느 일정 12/31 뮤직뱅크"), "normal short page text is not an error body");
        check(!OfflineLogic.looksLikeChromiumErrorBody(html), "real 823KB homepage HTML body is not flagged by the short-body rule");
        check(!OfflineLogic.looksLikeChromiumErrorBody("ERR_" + "가".repeat(5000)), "long page that merely mentions ERR_ is not flagged");
        check(!OfflineLogic.looksLikeChromiumErrorBody(null), "null body is not an error body");
        // The snapshot is injected with loadDataWithBaseURL(savedUrl, html, "text/html", "UTF-8", savedUrl):
        // the string read back must be the full HTML with its inline script + site title intact.
        File injDir = Files.createTempDirectory("rescene-inject").toFile();
        String snapshotUrl = "https://ji1313.pythonanywhere.com/";
        check(OfflinePageStore.save(injDir, html), "snapshot saved for loadDataWithBaseURL injection");
        String injected = OfflinePageStore.read(injDir);
        check(injected != null && injected.equals(html), "injected snapshot string equals the saved HTML");
        check(injected != null && injected.contains("<title>RESCENE"), "snapshot keeps the site title for the title guard");
        check(injected != null && injected.contains("<!DOCTYPE html") || (injected != null && injected.contains("<!doctype html")),
                "snapshot keeps its doctype");
        check(OfflineLogic.isCacheablePageUrl(snapshotUrl, host), "base/history URL is the real site origin");
        check(!OfflineLogic.isChromiumErrorTitle("RESCENE · PULSE — 리센느 팬 아카이브"), "snapshot page title passes the error-title guard");
        check(!OfflineLogic.looksLikeChromiumErrorBody(injected), "snapshot page body passes the error-body guard");
        for (File f : injDir.listFiles()) f.delete();
        injDir.delete();

        System.out.println();
        System.out.println("[13] WidgetLogic — widget offline tag is device connectivity only (v1.2.3)");
        // Core regression: a failed fetch while the phone is ONLINE must never become "오프라인".
        eq(WidgetLogic.RESULT_FAILED_ONLINE, WidgetLogic.classifyRefresh(false, true),
                "fetch failed + device online -> RESULT_FAILED_ONLINE (not offline)");
        eq(WidgetLogic.RESULT_OFFLINE, WidgetLogic.classifyRefresh(false, false),
                "fetch failed + device offline -> RESULT_OFFLINE");
        eq(WidgetLogic.RESULT_OK, WidgetLogic.classifyRefresh(true, true),
                "fetch ok + device online -> RESULT_OK");
        eq(WidgetLogic.RESULT_OK, WidgetLogic.classifyRefresh(true, false),
                "fetch ok even if connectivity raced -> RESULT_OK");
        check(!WidgetLogic.shouldShowOfflineTag(true), "online device never shows the 오프라인 tag");
        check(WidgetLogic.shouldShowOfflineTag(false), "offline device shows the 오프라인 tag");
        check(!WidgetLogic.shouldPersistOffline(WidgetLogic.RESULT_OK), "success clears the offline flag");
        check(!WidgetLogic.shouldPersistOffline(WidgetLogic.RESULT_FAILED_ONLINE),
                "failed request while online clears the offline flag (stale flag never sticks)");
        check(WidgetLogic.shouldPersistOffline(WidgetLogic.RESULT_OFFLINE),
                "genuine offline failure persists the offline flag");
        check(WidgetLogic.isTransientFailure(WidgetLogic.RESULT_FAILED_ONLINE), "online failure is transient");
        check(!WidgetLogic.isTransientFailure(WidgetLogic.RESULT_OFFLINE), "offline failure is not transient");
        check(!WidgetLogic.isTransientFailure(WidgetLogic.RESULT_OK), "success is not a failure");
        // One fast retry only (slow timeouts are not retried; offline is not retried).
        check(WidgetLogic.shouldRetryFetch(true, 0, 800L), "fast failure while online retries once");
        check(WidgetLogic.shouldRetryFetch(true, 0, 4999L), "just under 5s still retries");
        check(!WidgetLogic.shouldRetryFetch(true, 0, 5000L), "full timeout is not retried");
        check(!WidgetLogic.shouldRetryFetch(true, 1, 100L), "only one retry (attempt 1 stops)");
        check(!WidgetLogic.shouldRetryFetch(false, 0, 100L), "offline does not retry");
        check(!WidgetLogic.shouldRetryFetch(true, 0, -1L), "negative elapsed does not retry");
        // Toast wording: "오프라인" only when truly offline.
        eq("일정을 새로고침했어요", WidgetLogic.refreshToast(WidgetLogic.RESULT_OK), "ok toast");
        check(WidgetLogic.refreshToast(WidgetLogic.RESULT_OFFLINE).contains("오프라인"),
                "offline toast says 오프라인");
        check(!WidgetLogic.refreshToast(WidgetLogic.RESULT_FAILED_ONLINE).contains("오프라인"),
                "online failure toast never says 오프라인");
        check(WidgetLogic.refreshToast(WidgetLogic.RESULT_FAILED_ONLINE).contains("저장된 일정"),
                "online failure toast says the saved schedule is shown");
        check(WidgetLogic.refreshToast(WidgetLogic.RESULT_OFFLINE).contains("저장된 일정"),
                "offline toast says the saved schedule is shown");
        // App resume / network regain rules
        long wNow = 1_000_000_000_000L;
        check(!WidgetLogic.shouldRefreshOnResume(false, true, 0L, wNow, 180000L),
                "resume while offline does not fetch");
        check(WidgetLogic.shouldRefreshOnResume(true, true, wNow - 30000L, wNow, 180000L),
                "resume online with a leftover offline flag refreshes despite the 3-min gate");
        check(!WidgetLogic.shouldRefreshOnResume(true, false, wNow - 30000L, wNow, 180000L),
                "resume online, fresh attempt -> no refetch");
        check(WidgetLogic.shouldRefreshOnResume(true, false, wNow - 180000L, wNow, 180000L),
                "resume online after the interval -> refetch");
        check(WidgetLogic.shouldRefreshOnResume(true, false, 0L, wNow, 180000L),
                "never attempted -> refetch on resume");
        check(WidgetLogic.shouldRefreshOnResume(true, false, wNow + 5000L, wNow, 180000L),
                "clock moved backwards -> refetch rather than lock out");
        check(WidgetLogic.shouldRefreshOnNetworkAvailable(0L, wNow, 60000L),
                "first network-available trigger refreshes");
        check(!WidgetLogic.shouldRefreshOnNetworkAvailable(wNow - 30000L, wNow, 60000L),
                "network-available trigger throttled within 60s");
        check(WidgetLogic.shouldRefreshOnNetworkAvailable(wNow - 60000L, wNow, 60000L),
                "network-available trigger allowed after 60s");
        // Live HTML: the real homepage parses → online refresh is OK and the tag is hidden.
        boolean liveParses = ResceneData.parseEvents(html) != null;
        eq(WidgetLogic.RESULT_OK, WidgetLogic.classifyRefresh(liveParses, true),
                "live homepage HTML with online device -> RESULT_OK");
        check(!WidgetLogic.shouldShowOfflineTag(true), "online device with live HTML has no 오프라인 tag");

        System.out.println();
        System.out.println("RESULT: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
