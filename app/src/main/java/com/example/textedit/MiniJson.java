package com.example.textedit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bộ đọc JSON nhỏ bằng Java thuần (org.json của Android không có khi kiểm thử trên máy tính).
 * Kết quả: Map (đối tượng), List (mảng), String, Long hoặc Double (số), Boolean, null.
 */
final class MiniJson {
    private MiniJson() { }

    static final int MAX_DEPTH = 64;

    static final class JsonException extends Exception {
        JsonException(String m) {
            super(m);
        }
    }

    static Object parse(String s) throws JsonException {
        if (s == null) throw new JsonException("null");
        P p = new P(s);
        p.ws();
        Object v = p.value(0);
        p.ws();
        if (p.i != s.length()) throw new JsonException("extra data at " + p.i);
        return v;
    }

    private static final class P {
        final String s;
        int i;

        P(String s) {
            this.s = s;
        }

        void ws() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\uFEFF') i++;
                else break;
            }
        }

        Object value(int depth) throws JsonException {
            if (depth > MAX_DEPTH) throw new JsonException("too deep");
            if (i >= s.length()) throw new JsonException("unexpected end");
            char c = s.charAt(i);
            if (c == '{') return object(depth);
            if (c == '[') return array(depth);
            if (c == '"') return string();
            if (c == 't') return lit("true", Boolean.TRUE);
            if (c == 'f') return lit("false", Boolean.FALSE);
            if (c == 'n') return lit("null", null);
            if (c == '-' || (c >= '0' && c <= '9')) return number();
            throw new JsonException("unexpected '" + c + "' at " + i);
        }

        Object lit(String word, Object v) throws JsonException {
            if (!s.startsWith(word, i)) throw new JsonException("bad literal at " + i);
            i += word.length();
            return v;
        }

        Object number() throws JsonException {
            int st = i;
            if (s.charAt(i) == '-') i++;
            boolean dbl = false;
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c >= '0' && c <= '9') i++;
                else if (c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                    dbl = true;
                    i++;
                } else break;
            }
            String t = s.substring(st, i);
            try {
                if (!dbl) return Long.valueOf(Long.parseLong(t));
                return Double.valueOf(Double.parseDouble(t));
            } catch (NumberFormatException e) {
                throw new JsonException("bad number '" + t + "'");
            }
        }

        String string() throws JsonException {
            i++; // dấu " mở
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (i >= s.length()) throw new JsonException("unterminated string");
                char c = s.charAt(i++);
                if (c == '"') return sb.toString();
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                if (i >= s.length()) throw new JsonException("bad escape");
                char e = s.charAt(i++);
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
                        if (i + 4 > s.length()) throw new JsonException("bad \\u escape");
                        try {
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        } catch (NumberFormatException ex) {
                            throw new JsonException("bad \\u escape");
                        }
                        i += 4;
                        break;
                    default:
                        throw new JsonException("bad escape \\" + e);
                }
            }
        }

        Object array(int depth) throws JsonException {
            i++;
            List<Object> out = new ArrayList<>();
            ws();
            if (i < s.length() && s.charAt(i) == ']') {
                i++;
                return out;
            }
            while (true) {
                ws();
                out.add(value(depth + 1));
                ws();
                if (i >= s.length()) throw new JsonException("unterminated array");
                char c = s.charAt(i++);
                if (c == ']') return out;
                if (c != ',') throw new JsonException("expected , or ] at " + (i - 1));
            }
        }

        Object object(int depth) throws JsonException {
            i++;
            Map<String, Object> out = new LinkedHashMap<>();
            ws();
            if (i < s.length() && s.charAt(i) == '}') {
                i++;
                return out;
            }
            while (true) {
                ws();
                if (i >= s.length() || s.charAt(i) != '"') throw new JsonException("expected key at " + i);
                String k = string();
                ws();
                if (i >= s.length() || s.charAt(i) != ':') throw new JsonException("expected : at " + i);
                i++;
                ws();
                out.put(k, value(depth + 1));
                ws();
                if (i >= s.length()) throw new JsonException("unterminated object");
                char c = s.charAt(i++);
                if (c == '}') return out;
                if (c != ',') throw new JsonException("expected , or } at " + (i - 1));
            }
        }
    }

    // ---------- truy cập an toàn (sai kiểu thì trả giá trị mặc định, không ném lỗi) ----------

    @SuppressWarnings("unchecked")
    static Map<String, Object> obj(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<String, Object>();
    }

    @SuppressWarnings("unchecked")
    static List<Object> arr(Object o) {
        return o instanceof List ? (List<Object>) o : new ArrayList<Object>();
    }

    static Object get(Object o, String key) {
        return o instanceof Map ? ((Map<?, ?>) o).get(key) : null;
    }

    /** Chuỗi, hoặc "" nếu không phải chuỗi. */
    static String str(Object o) {
        return o instanceof String ? (String) o : "";
    }

    static boolean bool(Object o) {
        return o instanceof Boolean && (Boolean) o;
    }

    static long num(Object o, long def) {
        if (o instanceof Long) return (Long) o;
        if (o instanceof Double) return (long) ((Double) o).doubleValue();
        return def;
    }

    // ---------- ghi ----------

    /** Bao chuỗi thành literal JSON (có dấu ngoặc kép), escape ký tự điều khiển. */
    static String quote(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 2);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (c < 32 || c == '\u2028' || c == '\u2029') {
                        String h = Integer.toHexString(c);
                        sb.append("\\u");
                        for (int k = h.length(); k < 4; k++) sb.append('0');
                        sb.append(h);
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }
}
