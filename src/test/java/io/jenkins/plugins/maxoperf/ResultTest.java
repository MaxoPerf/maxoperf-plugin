package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.AbortException;
import hudson.FilePath;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ResultTest {
    private static Map<String, Object> fixture(String name) throws Exception {
        return CliResult.parse(Files.readString(Path.of("src/test/resources/fake-cli/fixtures", name + ".json")));
    }

    @Test
    void parsesIntoPlainSerializableValues() throws Exception {
        Map<String, Object> result = fixture("failed");
        // a JSON document inside a string stays a string
        assertEquals("{\"schemaVersion\":\"1.1\",\"command\":\"run\"}", result.get("output"));
        assertEquals(1, result.get("exitCode"));
        assertEquals(false, result.get("passed"));
        List<?> results = (List<?>) result.get("results");
        Map<?, ?> second = (Map<?, ?>) results.get(1);
        assertTrue(second.containsKey("name"));
        assertNull(second.get("name"));
        new java.io.ObjectOutputStream(java.io.OutputStream.nullOutputStream()).writeObject(result);
    }

    @Test
    void rowsLinkOnlyHttpReports() throws Exception {
        List<?> failed = (List<?>) fixture("failed").get("results");
        MaxoPerfBuildAction.Row script = new MaxoPerfBuildAction.Row((Map<?, ?>) failed.get(0));
        assertNull(script.getLink());
        assertEquals("failed", script.getVerdict());
        assertEquals("912", script.getCriteria().get(0).getObserved());
        MaxoPerfBuildAction.Row broken = new MaxoPerfBuildAction.Row((Map<?, ?>) failed.get(1));
        assertEquals(".maxoperf/tests/broken.yml", broken.getName());
        assertEquals("not run", broken.getVerdict());
        assertEquals("invalid resource file", broken.getError());
        assertNull(broken.getLink());
        List<?> passed = (List<?>) fixture("passed").get("results");
        assertEquals(
                "https://app.maxoperf.com/runs/run-0123456789",
                new MaxoPerfBuildAction.Row((Map<?, ?>) passed.get(0)).getLink());
    }

    @Test
    void missingOrUnusableResultFileFails() throws Exception {
        File none = new File("target/no-such-result.json");
        AbortException missing = assertThrows(
                AbortException.class, () -> CliResult.read(new FilePath(none), 137, "last words"));
        assertTrue(missing.getMessage().contains("no result file (exit 137): last words"), missing.getMessage());
        assertThrows(AbortException.class, () -> CliResult.parse("not json"));
        assertThrows(AbortException.class, () -> CliResult.parse("{\"schemaVersion\":\"2.0\"}"));
        assertEquals("1.7", CliResult.parse("{\"schemaVersion\":\"1.7\"}").get("schemaVersion"));
    }
}
