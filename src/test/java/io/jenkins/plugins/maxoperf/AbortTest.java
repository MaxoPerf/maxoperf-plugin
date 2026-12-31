package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;

import hudson.model.FreeStyleBuild;
import hudson.model.FreeStyleProject;
import hudson.model.ParametersDefinitionProperty;
import hudson.model.Result;
import hudson.model.Run;
import hudson.model.StringParameterDefinition;
import hudson.slaves.DumbSlave;
import java.util.concurrent.TimeUnit;
import net.sf.json.JSONObject;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class AbortTest {
    private static JSONObject abortPipeline(JenkinsRule j, String step, boolean cancels) throws Exception {
        WorkflowJob job = Fakes.pipeline(j, "node { withEnv(['FAKE_WAIT_ABORT=1']) { " + step + " } }");
        WorkflowRun run = job.scheduleBuild2(0).waitForStart();
        j.waitForMessage("fake-cli: waiting", run);
        run.doStop();
        j.assertBuildStatus(Result.ABORTED, j.waitForCompletion(run));
        if (cancels) {
            j.assertLogContains("fake-cli: cancelled", run);
            j.assertLogNotContains("did not stop", run);
        } else {
            j.assertLogNotContains("MaxoPerf: aborting", run);
        }
        return Fakes.records(j.jenkins.getWorkspaceFor(job)).get(0);
    }

    @Test
    void pipelineAbortLetsTheCliCancelBeforeItDies(JenkinsRule j) throws Exception {
        Fakes.configure();
        JSONObject record = abortPipeline(j, "maxoperfRun()", true);
        assertEquals(true, record.getBoolean("abortSeen"));
        // it finished its cancelling: not killed with the node block
        assertEquals(true, record.optBoolean("exitedCleanly"));
    }

    @Test
    void noAbortFileWithoutCancelOnAbortWaitOrForOtherCommands(JenkinsRule j) throws Exception {
        Fakes.configure();
        for (String step : new String[] {"maxoperfRun(cancelOnAbort: false)", "maxoperfRun(wait: false)", "maxoperfApply()"}) {
            JSONObject record = abortPipeline(j, step, false);
            assertEquals(false, record.getBoolean("abortSeen"), step);
        }
    }

    @Test
    void freestyleAbort(JenkinsRule j) throws Exception {
        Fakes.configure();
        for (boolean cancels : new boolean[] {true, false}) {
            MaxoPerfBuilder builder = new MaxoPerfBuilder("run", null);
            builder.getParams().setCancelOnAbort(cancels ? null : false);
            FreeStyleProject project = j.createFreeStyleProject();
            project.addProperty(new ParametersDefinitionProperty(new StringParameterDefinition("FAKE_WAIT_ABORT", "1")));
            project.getBuildersList().add(builder);
            FreeStyleBuild build = project.scheduleBuild2(0).waitForStart();
            j.waitForMessage("fake-cli: waiting", build);
            build.getExecutor().interrupt();
            j.assertBuildStatus(Result.ABORTED, j.waitForCompletion(build));
            JSONObject record = Fakes.records(build.getWorkspace()).get(0);
            assertEquals(cancels, record.getBoolean("abortSeen"));
            assertEquals(cancels, record.optBoolean("exitedCleanly"));
        }
    }

    private static void awaitAborting(JenkinsRule j, Run<?, ?> run) throws Exception {
        j.waitForMessage("MaxoPerf: aborting", run);
    }

    @Test
    void aSecondAbortDoesNotKillTheCliMidCancel(JenkinsRule j) throws Exception {
        Fakes.configure();
        WorkflowJob job = Fakes.pipeline(j, "node { withEnv(['FAKE_WAIT_ABORT=1']) { maxoperfRun() } }");
        WorkflowRun run = job.scheduleBuild2(0).waitForStart();
        j.waitForMessage("fake-cli: waiting", run);
        run.doStop();
        awaitAborting(j, run);
        run.doStop();
        j.assertBuildStatus(Result.ABORTED, j.waitForCompletion(run));
        j.assertLogContains("fake-cli: cancelled", run);
        j.assertLogNotContains("did not stop", run);
        assertEquals(true, Fakes.records(j.jenkins.getWorkspaceFor(job)).get(0).optBoolean("exitedCleanly"));

        FreeStyleProject project = j.createFreeStyleProject();
        project.addProperty(new ParametersDefinitionProperty(new StringParameterDefinition("FAKE_WAIT_ABORT", "1")));
        project.getBuildersList().add(new MaxoPerfBuilder("run", null));
        FreeStyleBuild build = project.scheduleBuild2(0).waitForStart();
        j.waitForMessage("fake-cli: waiting", build);
        build.getExecutor().interrupt();
        awaitAborting(j, build);
        build.getExecutor().interrupt();
        j.assertBuildStatus(Result.ABORTED, j.waitForCompletion(build));
        j.assertLogContains("fake-cli: cancelled", build);
        j.assertLogNotContains("did not stop", build);
        assertEquals(true, Fakes.records(build.getWorkspace()).get(0).optBoolean("exitedCleanly"));
    }

    @Test
    void abortOnARemoteAgentKeepsTheCliLastLines(JenkinsRule j) throws Exception {
        Fakes.configure();
        DumbSlave agent = j.createOnlineSlave();
        WorkflowJob job = Fakes.pipeline(
                j, "node('" + agent.getNodeName() + "') { withEnv(['FAKE_WAIT_ABORT=1']) { maxoperfRun() } }");
        WorkflowRun run = job.scheduleBuild2(0).waitForStart();
        j.waitForMessage("fake-cli: waiting", run);
        run.doStop();
        j.assertBuildStatus(Result.ABORTED, j.waitForCompletion(run));
        j.assertLogContains("fake-cli: cancelled", run);
        j.assertLogNotContains("did not stop", run);
    }

    /** A CLI that ignores the abort file is killed at the deadline; so is one that could not be asked. */
    @Test
    void aCliThatDoesNotCancelIsKilledAndSaysSo(JenkinsRule j) throws Exception {
        Fakes.configure();
        long wait = MaxoPerfExecutor.abortWaitSeconds;
        MaxoPerfExecutor.abortWaitSeconds = 2;
        try {
            killed(j, "'FAKE_SLEEP_MS=120000'", "MaxoPerf: the CLI did not stop in 2 s");
            // the abort file cannot be written: a warning, and the build still ends as aborted
            killed(j, "'FAKE_WAIT_ABORT=1', 'FAKE_LOCK_DIR=abort'", "MaxoPerf: warning, could not cancel");
        } finally {
            MaxoPerfExecutor.abortWaitSeconds = wait;
        }
    }

    private static void killed(JenkinsRule j, String env, String message) throws Exception {
        WorkflowJob job = Fakes.pipeline(j, "node { withEnv([" + env + "]) { maxoperfRun() } }");
        WorkflowRun run = job.scheduleBuild2(0).waitForStart();
        j.waitForMessage("fake-cli: run", run);
        run.doStop();
        j.assertBuildStatus(Result.ABORTED, j.waitForCompletion(run));
        j.assertLogContains(message, run);
        long pid = Fakes.records(j.jenkins.getWorkspaceFor(job)).get(0).getLong("pid");
        ProcessHandle.of(pid).ifPresent(process -> process.onExit().orTimeout(20, TimeUnit.SECONDS).join());
    }
}
