package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.sf.json.JSONObject;
import org.jenkinsci.plugins.workflow.cps.Snippetizer;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

/** Declarative checks argument names before it runs a step; scripted Pipeline does not. */
@WithJenkins
class DeclarativeTest {
    @Test
    void parametersAreNamedDirectlyOnTheStep(JenkinsRule j) throws Exception {
        assertEquals("a.yml", run(j, "maxoperfRun(paths: 'a.yml', wait: false, timeoutMinutes: 5)").getString("paths"));
        assertEquals("a.yml", run(j, "maxoperfPlan paths: 'a.yml'").getString("paths"));
        assertEquals("a.yml", run(j, "maxoperfRun(params: [paths: 'a.yml'])").getString("paths"));
    }

    @Test
    void theSnippetOfAnUntouchedFormRuns(JenkinsRule j) throws Exception {
        String snippet = Snippetizer.object2Groovy(new MaxoPerfStep.MaxoPerfRunStep(null));
        assertEquals(java.util.Set.of("schemaVersion", "command", "junit"), run(j, snippet).keySet());
        assertEquals(
                java.util.Set.of("schemaVersion", "command", "junit"), run(j, "script { maxoperfRun() }").keySet());
    }

    private static JSONObject run(JenkinsRule j, String step) throws Exception {
        Fakes.configure();
        WorkflowJob job = Fakes.pipeline(
                j, "pipeline { agent any\n stages { stage('x') { steps {\n" + step + "\n} } } }");
        j.buildAndAssertSuccess(job);
        return Fakes.records(j.jenkins.getWorkspaceFor(job)).get(0).getJSONObject("params");
    }
}
