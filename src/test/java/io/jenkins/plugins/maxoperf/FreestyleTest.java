package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.model.FreeStyleProject;
import hudson.model.ParametersAction;
import hudson.model.ParametersDefinitionProperty;
import hudson.model.Result;
import hudson.model.StringParameterDefinition;
import hudson.model.StringParameterValue;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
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
        MaxoPerfBuilder builder = new MaxoPerfBuilder("apply", null);
        builder.getParams().setCredentialsId("key");
        builder.getParams().setAccountId("acn-1");
        builder.getParams().setProjectId("prj-1");
        builder.getParams().setWorkspaceId("ws-1");
        builder.getParams().setPaths("a.yml\nb.yml");
        builder.getParams().setTestIds("tst-1");
        builder.getParams().setTags("smoke");
        builder.getParams().setNoApply(true);
        builder.getParams().setNoAdopt(true);
        builder.getParams().setAllowRestart(true);
        builder.getParams().setDryRun(true);
        builder.getParams().setExitCode(true);
        builder.getParams().setTarget("staging");
        builder.getParams().setSource("jenkins:x");
        builder.getParams().setLockTimeout("10m");
        builder.getParams().setPrune("safe");
        builder.getParams().setKind("test");
        builder.getParams().setResource("Checkout");
        builder.getParams().setApiBase("https://mp.example");
        builder.getParams().setVars("A=1");
        builder.getParams().setConfigOverrides("B=2");
        builder.getParams().setWait(false);
        builder.getParams().setCancelOnAbort(false);
        builder.getParams().setFailOn("never");
        builder.getParams().setTimeoutMinutes(30);
        builder.getParams().setPrComment(true);
        builder.getParams().setGithubCredentialsId("gh");
        builder.getParams().setJunitFile("out/j.xml");
        builder.getParams().setOnFailure("unstable");
        FreeStyleProject project = j.createFreeStyleProject();
        project.getBuildersList().add(builder);
        project = j.configRoundtrip(project);
        MaxoPerfBuilder saved = project.getBuildersList().get(MaxoPerfBuilder.class);
        assertEquals(builder.getParams().toArgs(), saved.getParams().toArgs());
        assertEquals(29, saved.getParams().toArgs().size());
        assertEquals("apply", saved.getCommand());

        // untouched checkboxes show the CLI default and are not sent
        FreeStyleProject empty = j.createFreeStyleProject();
        empty.getBuildersList().add(new MaxoPerfBuilder("run", null));
        empty = j.configRoundtrip(empty);
        MaxoPerfBuilder defaults = empty.getBuildersList().get(MaxoPerfBuilder.class);
        assertNull(defaults.getParams().getWait());
        assertNull(defaults.getParams().getCancelOnAbort());
        assertNull(defaults.getParams().getDryRun());
        assertNull(defaults.getParams().getPrComment());
        assertNull(defaults.getParams().getTimeoutMinutes());
        assertNull(defaults.getParams().getFailOn());
        j.buildAndAssertSuccess(empty);
        JSONObject params = Fakes.records(empty.getLastBuild().getWorkspace())
                .get(0)
                .getJSONObject("params");
        assertEquals(java.util.Set.of("schemaVersion", "command", "junit"), params.keySet());
    }

    /** config.xml as plugin 1.0.2 wrote it: the parameters next to the command. */
    @Test
    void jobsSavedByOlderVersionsKeepTheirParameters(JenkinsRule j) throws Exception {
        String step = "<command>plan</command><credentialsId>key</credentialsId><paths>a.yml&#xd;\nb.yml</paths>"
                + "<dryRun>true</dryRun><wait>false</wait><timeoutMinutes>30</timeoutMinutes>";
        String xml = "<project><builders><io.jenkins.plugins.maxoperf.MaxoPerfBuilder plugin=\"maxoperf@1.0.2\">" + step
                + "<unknown><nested>x</nested></unknown></io.jenkins.plugins.maxoperf.MaxoPerfBuilder></builders></project>";
        FreeStyleProject project = (FreeStyleProject) j.jenkins.createProjectFromXML(
                "old", new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        Map<String, Object> expected = Map.of(
                "credentialsId", "key", "paths", "a.yml\r\nb.yml", "dryRun", true, "wait", false, "timeoutMinutes", 30);
        MaxoPerfBuilder loaded = project.getBuildersList().get(MaxoPerfBuilder.class);
        assertEquals("plan", loaded.getCommand());
        assertEquals(expected, loaded.getParams().toArgs());

        project.save();
        project.doReload();
        project = j.jenkins.getItemByFullName("old", FreeStyleProject.class);
        assertEquals(
                expected,
                project.getBuildersList().get(MaxoPerfBuilder.class).getParams().toArgs());
        String saved = project.getConfigFile().asString();
        assertTrue(saved.contains("<timeoutMinutes>30</timeoutMinutes>") && !saved.contains("<params>"), saved);
    }

    @Test
    void buildVariablesExpandInFreestyleOnlyAndNeverInCredentialsOrApiBase(JenkinsRule j) throws Exception {
        Fakes.configure();
        MaxoPerfBuilder builder = new MaxoPerfBuilder("run", null);
        builder.getParams().setPaths("$X/a.yml");
        builder.getParams().setConfigOverrides("URL=${X}");
        builder.getParams().setAccountId("acn-$X");
        builder.getParams().setCredentialsId("key");
        builder.getParams().setApiBase("https://${X}.example");
        builder.getParams().setKind("$X");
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

        builder.getParams().setCredentialsId("$X");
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
        MaxoPerfBuilder builder = new MaxoPerfBuilder("run", null);
        builder.getParams().setOnFailure("unstable");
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
