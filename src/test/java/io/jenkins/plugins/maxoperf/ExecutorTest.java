package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.FilePath;
import hudson.model.Result;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.sf.json.JSONObject;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class ExecutorTest {
    private static Path fakeNode(String body) throws Exception {
        Path directory = Files.createTempDirectory("fake-node");
        Path node = Files.writeString(directory.resolve("node"), "#!/bin/sh\n" + body + "\n");
        assertTrue(node.toFile().setExecutable(true));
        return directory;
    }

    private static WorkflowRun fails(JenkinsRule j, String script) throws Exception {
        return j.buildAndAssertStatus(Result.FAILURE, Fakes.pipeline(j, script));
    }

    @Test
    void nodeIsResolvedOnTheStepPath(JenkinsRule j) throws Exception {
        Fakes.configure();
        j.assertLogContains(
                "MaxoPerf: Node.js 20+ is required on the agent (found: none)",
                fails(j, "node { withEnv(['PATH=/nonexistent']) { maxoperfRun() } }"));
        j.assertLogContains(
                "MaxoPerf: Node.js 20+ is required on the agent (found: v18.0.0)",
                fails(j, "node { withEnv(['PATH+FAKE=" + fakeNode("echo v18.0.0") + "']) { maxoperfRun() } }"));

        String real = java.util.Arrays.stream(System.getenv("PATH").split(File.pathSeparator))
                .map(dir -> new File(dir, "node"))
                .filter(File::canExecute)
                .findFirst()
                .orElseThrow()
                .getPath();
        Path shim = fakeNode("echo \"$1\" >> \"$(dirname \"$0\")/used\"\nexec " + real + " \"$@\"");
        j.buildAndAssertSuccess(
                Fakes.pipeline(j, "node { withEnv(['PATH+FAKE=" + shim + "']) { maxoperfRun() } }"));
        assertTrue(Files.readString(shim.resolve("used")).contains("maxoperf.js"));
    }

    @Test
    void junitPathIsPerBuildAndPrCommentNeedsACredential(JenkinsRule j) throws Exception {
        Fakes.configure();
        WorkflowJob job = Fakes.pipeline(j, "node { maxoperfRun() }");
        j.buildAndAssertSuccess(job);
        j.buildAndAssertSuccess(job);
        List<JSONObject> records = Fakes.records(j.jenkins.getWorkspaceFor(job));
        String first = records.get(0).getJSONObject("params").getString("junit");
        String second = records.get(1).getJSONObject("params").getString("junit");
        assertTrue(first.matches("maxoperf-reports/1/junit-[0-9a-f]{8}\\.xml"), first);
        assertTrue(second.matches("maxoperf-reports/2/junit-[0-9a-f]{8}\\.xml"), second);

        WorkflowJob named = Fakes.pipeline(j, "node { maxoperfRun(junitFile: 'out/j.xml') }");
        j.buildAndAssertSuccess(named);
        assertEquals(
                "out/j.xml",
                Fakes.records(j.jenkins.getWorkspaceFor(named))
                        .get(0)
                        .getJSONObject("params")
                        .getString("junit"));

        WorkflowJob comment = Fakes.pipeline(j, "node { maxoperfRun(prComment: true) }");
        WorkflowRun refused = j.buildAndAssertStatus(Result.FAILURE, comment);
        j.assertLogContains("MaxoPerf: prComment needs githubCredentialsId", refused);
        j.assertLogNotContains("added ", refused);
        assertEquals(0, Fakes.records(j.jenkins.getWorkspaceFor(comment)).size());
    }

    @Test
    void whateverStopsTheCliFailsLoudly(JenkinsRule j) throws Exception {
        MaxoPerfGlobalConfiguration global = Fakes.configure();
        WorkflowRun crashed = fails(
                j, "node { withEnv(['FAKE_NO_RESULT=1']) { maxoperfRun(onFailure: 'unstable') } }");
        j.assertLogContains("MaxoPerf: the CLI wrote no result file (exit 1)", crashed);
        j.assertLogContains("fake-cli: boom, crashed before the result", crashed);

        global.setCliPackage("a && b");
        j.assertLogContains("MaxoPerf: invalid cliPackage", fails(j, "node { maxoperfRun() }"));
        global.setCliPackage("/no/such/package.tgz");
        j.assertLogContains("MaxoPerf: could not install /no/such/package.tgz", fails(j, "node { maxoperfRun() }"));
    }

    @Test
    void parallelStepsUsePrivateDirectoriesAndKeepNeighbourFiles(JenkinsRule j) throws Exception {
        Fakes.configure();
        WorkflowJob job = Fakes.pipeline(j, """
                node {
                  withEnv(['FAKE_SLEEP_MS=2000']) {
                    parallel a: { maxoperfRun() }, b: { maxoperfRun() }
                  }
                }
                """);
        FilePath workspace = j.jenkins.getWorkspaceFor(job);
        FilePath shared = workspace.sibling(workspace.getName() + "@tmp");
        shared.child("neighbour.txt").write("keep me", "UTF-8");
        shared.child("durable-1234/script.sh").write("keep me too", "UTF-8");
        WorkflowRun run = j.buildAndAssertSuccess(job);

        List<JSONObject> records = Fakes.records(workspace);
        assertEquals(2, records.size());
        FilePath one = new FilePath(new File(records.get(0).getString("paramsPath")).getParentFile());
        FilePath two = new FilePath(new File(records.get(1).getString("paramsPath")).getParentFile());
        assertNotEquals(one.getRemote(), two.getRemote());
        assertEquals(shared.getRemote(), one.getParent().getRemote());
        assertFalse(one.exists());
        assertFalse(two.exists());
        assertTrue(shared.child("neighbour.txt").exists());
        assertTrue(shared.child("durable-1234/script.sh").exists());
        assertEquals(2, run.getAction(MaxoPerfBuildAction.class).getRows().size());
    }

    @Test
    void aFailedCleanupIsAWarningNotTheOutcome(JenkinsRule j) throws Exception {
        Fakes.configure();
        WorkflowJob job = Fakes.pipeline(j, "node { withEnv(['FAKE_LOCK_DIR=delete']) { maxoperfRun() } }");
        WorkflowRun run = j.buildAndAssertSuccess(job);
        j.assertLogContains("MaxoPerf: warning, could not delete ", run);
        // let the test harness remove it
        File params = new File(Fakes.records(j.jenkins.getWorkspaceFor(job)).get(0).getString("paramsPath"));
        new FilePath(new File(params.getParentFile(), "locked")).chmod(0700);
    }

    private static String onSystemPath(String name) {
        return java.util.Arrays.stream(System.getenv("PATH").split(File.pathSeparator))
                .map(dir -> new File(dir, name))
                .filter(File::canExecute)
                .findFirst()
                .orElseThrow()
                .getPath();
    }

    @Test
    void secretsTheJobExportsItselfNeverReachNpmOrTheNodeProbe(JenkinsRule j) throws Exception {
        Fakes.configure();
        Path shims = fakeNode("[ \"$1\" = --version ] && env > \"$(dirname \"$0\")/node-env\"\nexec "
                + onSystemPath("node") + " \"$@\"");
        Path npm = Files.writeString(
                shims.resolve("npm"),
                "#!/bin/sh\nenv > \"$(dirname \"$0\")/npm-env\"\nexec " + onSystemPath("npm") + " \"$@\"\n");
        assertTrue(npm.toFile().setExecutable(true));
        j.buildAndAssertSuccess(Fakes.pipeline(j, """
                node {
                  withEnv(['PATH+SHIM=%s', 'MAXOPERF_API_KEY=job-api-secret', 'MAXOPERF_GITHUB_TOKEN=job-gh-secret',
                           'MARKER=seen']) {
                    maxoperfRun()
                  }
                }
                """.formatted(shims)));
        for (String probe : new String[] {"node-env", "npm-env"}) {
            String env = Files.readString(shims.resolve(probe));
            assertTrue(env.contains("MARKER=seen"), probe);
            assertFalse(env.contains("job-api-secret") || env.contains(Fakes.API_KEY), probe);
            assertFalse(env.contains("job-gh-secret"), probe);
        }
    }

    @Test
    void aRelativePathEntryIsNeverExecuted(JenkinsRule j) throws Exception {
        Fakes.configure();
        WorkflowJob job = Fakes.pipeline(j, "node { withEnv(['PATH+EVIL=target/mpf-relative/bin']) { maxoperfRun() } }");
        Path marker = Files.createTempDirectory("relative").resolve("executed");
        String script = "#!/bin/sh\necho run >> " + marker + "\necho v22.0.0\n";
        // in the workspace (the CLI's working directory) and relative to the agent JVM's, which the lookup would see
        FilePath inJvmDirectory = new FilePath(new File("target/mpf-relative").getAbsoluteFile());
        for (FilePath root : new FilePath[] {
            j.jenkins.getWorkspaceFor(job).child("target/mpf-relative"), inJvmDirectory
        }) {
            root.child("bin/node").write(script, "UTF-8");
            root.child("bin/node").chmod(0755);
        }
        try {
            j.buildAndAssertSuccess(job);
            assertFalse(Files.exists(marker));
        } finally {
            inJvmDirectory.deleteRecursive();
        }
    }
}
