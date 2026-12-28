package com.sampmobile.launcher.gamedata;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal JSON reader/writer. Android's org.json is only a stub in JVM unit tests,
 * so the manifest and install record use this instead.
 */
final class Json {
    private final String s;
    private int i;
    private int depth;

    private Json(String s) {
        this.s = s;
    }

    static Object parse(String text) {
        Json p = new Json(text);
        Object value = p.value();
        p.space();
        if (p.i != p.s.length()) throw p.fail();
        return value;
    }

    private IllegalArgumentException fail() {
        return new IllegalArgumentException("Invalid JSON at " + i);
    }

    private void space() {
        while (i < s.length() && " \t\r\n\uFEFF".indexOf(s.charAt(i)) >= 0) i++;
    }

    private char next() {
        if (i >= s.length()) throw fail();
        return s.charAt(i++);
    }

    private boolean eat(char c) {
        space();
        if (i < s.length() && s.charAt(i) == c) {
            i++;
            return true;
        }
        return false;
    }

    private Object value() {
        space();
        if (i >= s.length() || ++depth > 16) throw fail();
        Object result;
        char c = s.charAt(i);
        if (c == '{') {
            i++;
            Map<String, Object> map = new LinkedHashMap<>();
            if (!eat('}')) {
                do {
                    space();
                    if (next() != '"') throw fail();
                    String key = string();
                    if (!eat(':')) throw fail();
                    map.put(key, value());
                } while (eat(','));
                if (!eat('}')) throw fail();
            }
            result = map;
        } else if (c == '[') {
            i++;
            List<Object> list = new ArrayList<>();
            if (!eat(']')) {
                do {
                    list.add(value());
                } while (eat(','));
                if (!eat(']')) throw fail();
            }
            result = list;
        } else if (c == '"') {
            i++;
            result = string();
        } else if (s.startsWith("true", i)) {
            i += 4;
            result = Boolean.TRUE;
        } else if (s.startsWith("false", i)) {
            i += 5;
            result = Boolean.FALSE;
        } else if (s.startsWith("null", i)) {
            i += 4;
            result = null;
        } else {
            int start = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            String number = s.substring(start, i);
            result = number.matches("-?\\d{1,18}") ? (Object) Long.parseLong(number) : (Object) Double.parseDouble(number);
        }
        depth--;
        return result;
    }

    private String string() {
        StringBuilder b = new StringBuilder();
        while (true) {
            char c = next();
            if (c == '"') return b.toString();
            if (c != '\\') {
                b.append(c);
                continue;
            }
            char e = next();
            switch (e) {
                case 'n': b.append('\n'); break;
                case 't': b.append('\t'); break;
                case 'r': b.append('\r'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'u':
                    if (i + 4 > s.length()) throw fail();
                    b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                    i += 4;
                    break;
                default: b.append(e);
            }
        }
    }

    static String quote(String value) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }
}
