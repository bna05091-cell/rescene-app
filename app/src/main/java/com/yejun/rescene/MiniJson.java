package com.yejun.rescene;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tiny dependency-free JSON parser (objects, arrays, strings incl. \\uXXXX escapes,
 * numbers, booleans, null). Pure Java so it can run both in the app and in JVM tests.
 */
public final class MiniJson {

    private final String src;
    private int pos;

    private MiniJson(String src) {
        this.src = src;
    }

    /** Parses JSON text into LinkedHashMap / ArrayList / String / Long / Double / Boolean / null. */
    public static Object parse(String json) {
        if (json == null) return null;
        try {
            MiniJson p = new MiniJson(json);
            p.skipWs();
            Object v = p.readValue();
            p.skipWs();
            return v;
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String json) {
        Object o = parse(json);
        return o instanceof Map ? (Map<String, Object>) o : null;
    }

    private void skipWs() {
        while (pos < src.length()) {
            char c = src.charAt(pos);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\uFEFF') pos++;
            else break;
        }
    }

    private Object readValue() {
        if (pos >= src.length()) throw new IllegalStateException("unexpected end");
        char c = src.charAt(pos);
        if (c == '{') return readObject();
        if (c == '[') return readArray();
        if (c == '"') return readString();
        if (src.startsWith("true", pos)) { pos += 4; return Boolean.TRUE; }
        if (src.startsWith("false", pos)) { pos += 5; return Boolean.FALSE; }
        if (src.startsWith("null", pos)) { pos += 4; return null; }
        return readNumber();
    }

    private Map<String, Object> readObject() {
        Map<String, Object> map = new LinkedHashMap<>();
        pos++; // {
        skipWs();
        if (pos < src.length() && src.charAt(pos) == '}') { pos++; return map; }
        while (true) {
            skipWs();
            if (pos >= src.length() || src.charAt(pos) != '"') throw new IllegalStateException("key");
            String key = readString();
            skipWs();
            if (pos >= src.length() || src.charAt(pos) != ':') throw new IllegalStateException("colon");
            pos++;
            skipWs();
            map.put(key, readValue());
            skipWs();
            if (pos >= src.length()) throw new IllegalStateException("eof");
            char c = src.charAt(pos++);
            if (c == '}') return map;
            if (c != ',') throw new IllegalStateException("comma");
        }
    }

    private List<Object> readArray() {
        List<Object> list = new ArrayList<>();
        pos++; // [
        skipWs();
        if (pos < src.length() && src.charAt(pos) == ']') { pos++; return list; }
        while (true) {
            skipWs();
            list.add(readValue());
            skipWs();
            if (pos >= src.length()) throw new IllegalStateException("eof");
            char c = src.charAt(pos++);
            if (c == ']') return list;
            if (c != ',') throw new IllegalStateException("comma");
        }
    }

    private String readString() {
        StringBuilder sb = new StringBuilder();
        pos++; // opening quote
        while (pos < src.length()) {
            char c = src.charAt(pos++);
            if (c == '"') return sb.toString();
            if (c != '\\') { sb.append(c); continue; }
            if (pos >= src.length()) break;
            char e = src.charAt(pos++);
            switch (e) {
                case '"': sb.append('"'); break;
                case '\\': sb.append('\\'); break;
                case '/': sb.append('/'); break;
                case 'b': sb.append('\b'); break;
                case 'f': sb.append('\f'); break;
                case 'n': sb.append('\n'); break;
                case 'r': sb.append('\r'); break;
                case 't': sb.append('\t'); break;
                case 'u':
                    if (pos + 4 <= src.length()) {
                        try {
                            int code = Integer.parseInt(src.substring(pos, pos + 4), 16);
                            sb.append((char) code);
                            pos += 4;
                        } catch (Exception ex) {
                            sb.append('?');
                        }
                    }
                    break;
                default:
                    sb.append(e);
            }
        }
        return sb.toString();
    }

    private Object readNumber() {
        int start = pos;
        while (pos < src.length()) {
            char c = src.charAt(pos);
            if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') pos++;
            else break;
        }
        if (start == pos) throw new IllegalStateException("value");
        String token = src.substring(start, pos);
        try {
            if (token.indexOf('.') < 0 && token.indexOf('e') < 0 && token.indexOf('E') < 0) {
                return Long.parseLong(token);
            }
            return Double.parseDouble(token);
        } catch (Exception e) {
            return Double.parseDouble(token);
        }
    }
}
