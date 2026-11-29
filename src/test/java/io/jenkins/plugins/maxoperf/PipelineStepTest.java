package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.Launcher;
import hudson.LauncherDecorator;
import hudson.Proc;
import hudson.model.Node;
import hudson.model.Result;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import net.sf.json.JSONObject;
import org.jenkinsci.plugins.workflow.actions.WarningAction;
import org.jenkinsci.plugins.workflow.graph.FlowNode;
import org.jenkinsci.plugins.workflow.graphanalysis.DepthFirstScanner;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.TestExtension;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class PipelineStepTest {
    @Test
    void sixStepsRecordParamsReturnTheResultAndPrintNonRunOutput(JenkinsRule j) throws Exception {
        Fakes.configure();
        WorkflowJob job = Fakes.pipeline(j, """
                node {
                  def r = maxoperfRun(paths: 'a.yml', wait: false)
                  echo "RESULT ${r.status} ${r.passed} ${r.reportUrl} ${r.results[0].name} ${r.exitCode}"
                  maxoperfPush()
                  maxoperfApply(dryRun: true)
                  def plan = maxoperfPlan(exitCode: true)
                  echo "PLAN ${plan.command} ${plan.results.size()}"
                  maxoperfExport(kind: 'test', resource: 'Checkout')
                  maxoperfValidate(paths: 'a.yml')
                }
                """);
        WorkflowRun run = j.buildAndAssertSuccess(job);
        j.assertLogContains(
                "RESULT passed true https://app.maxoperf.com/runs/run-0123456789 Checkout 0", run);
        j.assertLogContains("PLAN plan 0", run);
        j.assertLogContains("fake-plan-document", run);
        j.assertLogContains("fake-cli: validate", run);
        j.assertLogNotContains("fake-cli stdout is ignored", run);

        List<JSONObject> records = Fakes.records(j.jenkins.getWorkspaceFor(job));
        assertEquals(
                List.of("run", "push", "apply", "plan", "export", "validate"),
                records.stream().map(r -> r.getJSONObject("params").getString("command")).toList());
        JSONObject first = records.get(0).getJSONObject("params");
        assertEquals(java.util.Set.of("schemaVersion", "command", "paths", "wait", "junit"), first.keySet());
        assertEquals("1.0", first.getString("schemaVersion"));
        assertEquals("false", first.getString("wait"));
        assertEquals("ci", records.get(0).getString("command"));
        assertEquals("true", records.get(2).getJSONObject("params").getString("dry-run"));
        assertEquals("Checkout", records.get(4).getJSONObject("params").getString("resource"));
        assertTrue(!records.get(1).getJSONObject("params").has("junit"));
    }

    @Test
    void failureAndUnstableVerdicts(JenkinsRule j) throws Exception {
        Fakes.configure();
        WorkflowRun failed = j.buildAndAssertStatus(
                Result.FAILURE,
                Fakes.pipeline(j, "node { withEnv(['FAKE_EXIT=1']) { maxoperfRun() }\n echo 'NEVER' }"));
        j.assertLogContains("MaxoPerf: criteria not met: search (failed)", failed);
        j.assertLogNotContains("NEVER\n", failed);

        WorkflowRun unstable = j.buildAndAssertStatus(Result.UNSTABLE, Fakes.pipeline(j, """
                node {
                  stage('load') {
                    withEnv(['FAKE_EXIT=1']) {
                      def r = maxoperfRun(onFailure: 'unstable')
                      echo "GOT ${r.exitCode}"
                    }
                  }
                  stage('later') { echo 'LATER STAGE' }
                }
                """));
        j.assertLogContains("GOT 1", unstable);
        j.assertLogContains("LATER STAGE", unstable);
        FlowNode warned = new DepthFirstScanner()
                .findFirstMatch(unstable.getExecution(), node -> node.getAction(WarningAction.class) != null);
        assertNotNull(warned);
        assertEquals("maxoperfRun", warned.getDisplayFunctionName());
        assertEquals(Result.UNSTABLE, warned.getAction(WarningAction.class).getResult());

        j.buildAndAssertStatus(
                Result.UNSTABLE,
                Fakes.pipeline(j, "node { withEnv(['FAKE_EXIT=4']) { maxoperfPlan(onFailure: 'unstable') } }"));
        j.buildAndAssertStatus(
                Result.FAILURE,
                Fakes.pipeline(j, "node { withEnv(['FAKE_EXIT=3']) { maxoperfRun(onFailure: 'unstable') } }"));
        j.assertLogContains(
                "onFailure must be",
                j.buildAndAssertStatus(
                        Result.FAILURE, Fakes.pipeline(j, "node { maxoperfRun(onFailure: 'ignore') }")));
    }

    @Test
    void anUnknownArgumentFailsBeforeAnythingRuns(JenkinsRule j) throws Exception {
        Fakes.configure();
        WorkflowJob job = Fakes.pipeline(j, "node { maxoperfRun(testId: 'x') }");
        WorkflowRun run = j.buildAndAssertStatus(Result.FAILURE, job);
        // Jenkins itself refuses it; without that, a typo would run every test
        j.assertLogContains("Unknown parameter(s) found for class type", run);
        j.assertLogContains("MaxoPerfRunStep': testId", run);
        j.assertLogNotContains("added ", run);
        assertEquals(0, Fakes.records(j.jenkins.getWorkspaceFor(job)).size());
    }

    @Test
    void anErrorEndsTheStepInsteadOfLeavingItHanging(JenkinsRule j) throws Exception {
        Fakes.configure();
        WorkflowJob job = Fakes.pipeline(j, "node { withEnv(['THROW_ERROR=1']) { maxoperfRun() } }");
        WorkflowRun run = job.scheduleBuild2(0).waitForStart();
        j.waitForMessage("End of Pipeline", run);
        j.assertBuildStatus(Result.FAILURE, j.waitForCompletion(run));
        j.assertLogContains("fake-linkage-error", run);
    }

    /** Throws an Error out of the CLI launch of a step that has THROW_ERROR set. */
    @TestExtension("anErrorEndsTheStepInsteadOfLeavingItHanging")
    public static final class ThrowingLauncher extends LauncherDecorator {
        @Override
        public Launcher decorate(Launcher launcher, Node node) {
            return new Launcher.DecoratedLauncher(launcher) {
                @Override
                public Proc launch(ProcStarter starter) throws IOException {
                    if (Arrays.asList(starter.envs()).contains("THROW_ERROR=1")) {
                        throw new LinkageError("fake-linkage-error");
                    }
                    return super.launch(starter);
                }
            };
        }
    }
}
