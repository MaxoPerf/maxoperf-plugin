package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import hudson.FilePath;
import hudson.model.FreeStyleProject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import net.sf.json.JSONObject;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class SecurityTest {
    private static final String GITHUB_TOKEN = "ghp_TEST_SECRET_TOKEN";
    private static final String HOSTILE = "a b;$(touch pwned)`touch pwned`|&\"'>pwned.yml";

    private static void assertNoSecret(Path directory) throws IOException {
        try (Stream<Path> files = Files.walk(directory)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String text = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
                assertFalse(text.contains(Fakes.API_KEY), "API key in " + file);
                assertFalse(text.contains(GITHUB_TOKEN), "GitHub token in " + file);
            }
        }
    }

    @Test
    void secretsAreEnvironmentOnlyAndValuesArriveLiterally(JenkinsRule j) throws Exception {
        Fakes.configure();
        Fakes.secret("gh", GITHUB_TOKEN);
        WorkflowJob job = Fakes.pipeline(
                j,
                "node { maxoperfRun(paths: params.HOSTILE ?: '''" + HOSTILE.replace("'", "\\'")
                        + "''', vars: 'A=$HOME', prComment: true, githubCredentialsId: 'gh') }");
        WorkflowRun run = j.buildAndAssertSuccess(job);
        FilePath workspace = j.jenkins.getWorkspaceFor(job);
        JSONObject record = Fakes.records(workspace).get(0);
        assertEquals(HOSTILE, record.getJSONObject("params").getString("paths"));
        assertEquals("A=$HOME", record.getJSONObject("params").getString("vars"));
        assertFalse(workspace.child("pwned").exists());
        assertFalse(workspace.child("pwned.yml").exists());
        assertEquals(Fakes.API_KEY, record.getJSONObject("env").getString("MAXOPERF_API_KEY"));
        assertEquals(GITHUB_TOKEN, record.getJSONObject("env").getString("MAXOPERF_GITHUB_TOKEN"));
        String params = record.getJSONObject("params").toString();
        assertFalse(params.contains(Fakes.API_KEY) || params.contains(GITHUB_TOKEN), params);
        assertNoSecret(run.getRootDir().toPath());

        // a failing step and a Freestyle job: exception text, build.xml and config.xml
        FreeStyleProject project = j.createFreeStyleProject();
        MaxoPerfBuilder builder = new MaxoPerfBuilder("run", null);
        builder.getParams().setPrComment(true);
        builder.getParams().setGithubCredentialsId("gh");
        project.getBuildersList().add(builder);
        j.buildAndAssertSuccess(project);
        assertNoSecret(project.getRootDir().toPath());
        WorkflowRun failed = j.buildAndAssertStatus(
                hudson.model.Result.FAILURE,
                Fakes.pipeline(j, "node { withEnv(['FAKE_NO_RESULT=1']) { maxoperfRun() } }"));
        assertNoSecret(failed.getRootDir().toPath());
    }
}
