package io.jenkins.plugins.maxoperf;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** The params file of {@code maxoperf ci}: a flat object of strings. */
final class Params {
    static final String DEFAULT_API_BASE = "https://app.maxoperf.com";

    private Params() {}

    /**
     * @param args set parameters by Jenkins name
     * @param globalApiBase the configured one, sent when the step has none
     */
    static Map<String, String> build(String command, Map<String, Object> args, String globalApiBase, int buildNumber) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("schemaVersion", "1.0");
        params.put("command", command);
        args.forEach((name, value) -> {
            String key = ParamKeys.KEYS.get(name);
            if (key != null) {
                params.put(key, String.valueOf(value));
            }
        });
        if (globalApiBase != null) {
            params.putIfAbsent("api-base", globalApiBase);
        }
        if ("run".equals(command)) {
            params.putIfAbsent(
                    "junit",
                    "maxoperf-reports/" + buildNumber + "/junit-"
                            + UUID.randomUUID().toString().substring(0, 8) + ".xml");
        } else {
            params.remove("junit");
        }
        return params;
    }

    /** Trimmed, no trailing slash, empty = the public origin: two spellings of one origin compare equal. */
    static String effectiveApiBase(String apiBase) {
        String base = apiBase == null ? "" : apiBase.trim().replaceAll("/+$", "");
        return base.isEmpty() ? DEFAULT_API_BASE : base;
    }

    // Not net.sf.json: it turns strings that look like JSON or a JS function into non-strings.
    static String toJson(Map<String, String> params) {
        return params.entrySet().stream()
                .map(e -> quote(e.getKey()) + ":" + quote(e.getValue()))
                .collect(Collectors.joining(",", "{", "}"));
    }

    private static String quote(String s) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') {
                out.append('\\').append(c);
            } else if (c < 0x20) {
                out.append(String.format("\\u%04x", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.append('"').toString();
    }
}
