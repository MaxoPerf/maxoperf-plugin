package io.jenkins.plugins.maxoperf;

import hudson.AbortException;
import hudson.FilePath;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.sf.json.JSONArray;
import net.sf.json.JSONException;
import net.sf.json.JSONNull;
import net.sf.json.JSONObject;

/** The result file of {@code maxoperf ci} as plain serializable maps and lists (the step return value). */
final class CliResult {
    private CliResult() {}

    static Map<String, Object> read(FilePath file, int exitCode, String stderrTail)
            throws IOException, InterruptedException {
        if (!file.exists()) {
            throw new AbortException(
                    "MaxoPerf: the CLI wrote no result file (exit " + exitCode + "): " + stderrTail);
        }
        return parse(file.readToString());
    }

    static Map<String, Object> parse(String json) throws AbortException {
        Map<String, Object> result;
        try {
            result = map(JSONObject.fromObject(json));
        } catch (JSONException e) {
            throw new AbortException("MaxoPerf: the CLI result file is not valid JSON");
        }
        if (!String.valueOf(result.get("schemaVersion")).startsWith("1.")) {
            throw new AbortException("MaxoPerf: unsupported result schemaVersion " + result.get("schemaVersion")
                    + "; update the MaxoPerf plugin or cliPackage");
        }
        return result;
    }

    private static Map<String, Object> map(JSONObject object) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Object key : object.keySet()) {
            out.put((String) key, plain(object.get((String) key)));
        }
        return out;
    }

    private static Object plain(Object value) {
        if (value instanceof JSONNull) {
            return null;
        }
        if (value instanceof JSONObject object) {
            return object.isNullObject() ? null : map(object);
        }
        if (value instanceof JSONArray array) {
            List<Object> out = new ArrayList<>();
            for (Object item : array) {
                out.add(plain(item));
            }
            return out;
        }
        return value;
    }
}
