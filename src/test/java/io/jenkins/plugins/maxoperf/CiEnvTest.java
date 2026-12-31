package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.model.FreeStyleProject;
import net.sf.json.JSONObject;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class CiEnvTest {
    @Test
    void stepEnvironmentAndWorkingDirectoryReachTheCli(JenkinsRule j) throws Exception {
        Fakes.configure();
        WorkflowJob job = Fakes.pipeline(j, """
                node {
                  stage('Load') {
                    dir('sub') {
                      withEnv(['GIT_COMMIT=abc123', 'GIT_BRANCH=origin/main', 'CHANGE_ID=7', 'MARKER=from-withEnv']) {
                        maxoperfRun()
                      }
                    }
                  }
                }
                """);
        j.buildAndAssertSuccess(job);
        var sub = j.jenkins.getWorkspaceFor(job).child("sub");
        JSONObject record = Fakes.records(sub).get(0);
        JSONObject env = record.getJSONObject("env");
        assertEquals(sub.getRemote(), record.getString("cwd"));
        assertEquals("abc123", env.getString("GIT_COMMIT"));
        assertEquals("origin/main", env.getString("GIT_BRANCH"));
        assertEquals("7", env.getString("CHANGE_ID"));
        assertEquals("from-withEnv", env.getString("MARKER"));
        assertEquals("Load", env.getString("STAGE_NAME"));
        assertEquals(job.getFullName(), env.getString("JOB_NAME"));
        assertTrue(env.getString("BUILD_TAG").startsWith("jenkins-"), env.toString());
        assertTrue(env.getString("BUILD_URL").endsWith("/1/"), env.toString());

        FreeStyleProject project = j.createFreeStyleProject();
        project.getBuildersList().add(new MaxoPerfBuilder("run", null));
        j.buildAndAssertSuccess(project);
        JSONObject freestyle =
                Fakes.records(project.getLastBuild().getWorkspace()).get(0);
        assertEquals(project.getLastBuild().getWorkspace().getRemote(), freestyle.getString("cwd"));
        assertTrue(freestyle.getJSONObject("env").has("BUILD_URL"));
        assertEquals(project.getFullName(), freestyle.getJSONObject("env").getString("JOB_NAME"));
    }
}
