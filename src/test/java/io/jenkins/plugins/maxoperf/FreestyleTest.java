package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import hudson.model.FreeStyleProject;
import hudson.model.ParametersAction;
import hudson.model.ParametersDefinitionProperty;
import hudson.model.Result;
import hudson.model.StringParameterDefinition;
import hudson.model.StringParameterValue;
import net.sf.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class FreestyleTest {
    @Test
    void formRoundTripKeepsEveryField(JenkinsRule j) throws Exception {
        Fakes.configure();
        Fakes.secret("gh", "ghp_token");
        MaxoPerfBuilder builder = new MaxoPerfBuilder("apply");
        builder.setCredentialsId("key");
        builder.setAccountId("acn-1");
        builder.setProjectId("prj-1");
        builder.setWorkspaceId("ws-1");
        builder.setPaths("a.yml\nb.yml");
        builder.setTestIds("tst-1");
        builder.setTags("smoke");
        builder.setNoApply(true);
        builder.setNoAdopt(true);
        builder.setAllowRestart(true);
        builder.setDryRun(true);
        builder.setExitCode(true);
        builder.setTarget("staging");
        builder.setSource("jenkins:x");
        builder.setLockTimeout("10m");
        builder.setPrune("safe");
        builder.setKind("test");
        builder.setResource("Checkout");
        builder.setApiBase("https://mp.example");
        builder.setVars("A=1");
        builder.setConfigOverrides("B=2");
        builder.setWait(false);
        builder.setCancelOnAbort(false);
        builder.setFailOn("never");
        builder.setTimeoutMinutes(30);
        builder.setPrComment(true);
        builder.setGithubCredentialsId("gh");
        builder.setJunitFile("out/j.xml");
        builder.setOnFailure("unstable");
        FreeStyleProject project = j.createFreeStyleProject();
        project.getBuildersList().add(builder);
        project = j.configRoundtrip(project);
        MaxoPerfBuilder saved = project.getBuildersList().get(MaxoPerfBuilder.class);
        j.assertEqualDataBoundBeans(builder, saved);
        assertEquals("apply", saved.getCommand());

        // untouched checkboxes show the CLI default and are not sent
        FreeStyleProject empty = j.createFreeStyleProject();
        empty.getBuildersList().add(new MaxoPerfBuilder("run"));
        empty = j.configRoundtrip(empty);
        MaxoPerfBuilder defaults = empty.getBuildersList().get(MaxoPerfBuilder.class);
        assertNull(defaults.getWait());
        assertNull(defaults.getCancelOnAbort());
        assertNull(defaults.getDryRun());
        assertNull(defaults.getPrComment());
        assertNull(defaults.getTimeoutMinutes());
        assertNull(defaults.getFailOn());
        j.buildAndAssertSuccess(empty);
        JSONObject params = Fakes.records(empty.getLastBuild().getWorkspace())
                .get(0)
                .getJSONObject("params");
        assertEquals(java.util.Set.of("schemaVersion", "command", "junit"), params.keySet());
    }

    @Test
    void buildVariablesExpandInFreestyleOnlyAndNeverInCredentialsOrApiBase(JenkinsRule j) throws Exception {
        Fakes.configure();
        MaxoPerfBuilder builder = new MaxoPerfBuilder("run");
        builder.setPaths("$X/a.yml");
        builder.setConfigOverrides("URL=${X}");
        builder.setAccountId("acn-$X");
        builder.setCredentialsId("key");
        builder.setApiBase("https://${X}.example");
        builder.setKind("$X");
        FreeStyleProject project = j.createFreeStyleProject();
        project.addProperty(new ParametersDefinitionProperty(new StringParameterDefinition("X", "dflt")));
        project.getBuildersList().add(builder);
        j.assertBuildStatusSuccess(project.scheduleBuild2(0, new ParametersAction(new StringParameterValue("X", "val"))));
        JSONObject record =
                Fakes.records(project.getLastBuild().getWorkspace()).get(0);
        JSONObject params = record.getJSONObject("params");
        assertEquals("val/a.yml", params.getString("paths"));
        assertEquals("URL=val", params.getString("config-overrides"));
        assertEquals("acn-val", record.getJSONObject("env").getString("MAXOPERF_ACCOUNT_ID"));
        assertEquals("https://${X}.example", params.getString("api-base"));
        assertEquals("$X", params.getString("kind"));

        builder.setCredentialsId("$X");
        project.getBuildersList().replace(builder);
        var literal = j.assertBuildStatus(
                Result.FAILURE,
                project.scheduleBuild2(0, new ParametersAction(new StringParameterValue("X", "key"))));
        j.assertLogContains("no Secret text credential with id '$X'", literal);

        var pipeline = Fakes.pipeline(j, "node { withEnv(['X=val']) { maxoperfRun(paths: '$X/a.yml') } }");
        j.buildAndAssertSuccess(pipeline);
        assertEquals(
                "$X/a.yml",
                Fakes.records(j.jenkins.getWorkspaceFor(pipeline))
                        .get(0)
                        .getJSONObject("params")
                        .getString("paths"));
    }

    @Test
    void unstableAndFailureVerdicts(JenkinsRule j) throws Exception {
        Fakes.configure();
        MaxoPerfBuilder builder = new MaxoPerfBuilder("run");
        builder.setOnFailure("unstable");
        FreeStyleProject project = j.createFreeStyleProject();
        project.addProperty(new ParametersDefinitionProperty(new StringParameterDefinition("FAKE_EXIT", "1")));
        project.getBuildersList().add(builder);
        j.buildAndAssertStatus(Result.UNSTABLE, project);
        j.assertLogContains("MaxoPerf: criteria not met", project.getLastBuild());
        j.assertBuildStatus(
                Result.FAILURE,
                project.scheduleBuild2(0, new ParametersAction(new StringParameterValue("FAKE_EXIT", "2"))));
    }
}
