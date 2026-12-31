package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.cloudbees.plugins.credentials.CredentialsScope;
import com.cloudbees.plugins.credentials.SystemCredentialsProvider;
import com.cloudbees.plugins.credentials.impl.UsernamePasswordCredentialsImpl;
import hudson.model.FreeStyleProject;
import java.util.List;
import java.util.function.Function;
import net.sf.json.JSONObject;
import org.jenkinsci.plugins.workflow.cps.Snippetizer;
import org.jenkinsci.plugins.workflow.steps.StepConfigTester;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class SnippetTest {
    private static final List<Function<ParamKeys, MaxoPerfStep>> STEPS = List.of(
            MaxoPerfStep.MaxoPerfRunStep::new,
            MaxoPerfStep.MaxoPerfPushStep::new,
            MaxoPerfStep.MaxoPerfApplyStep::new,
            MaxoPerfStep.MaxoPerfPlanStep::new,
            MaxoPerfStep.MaxoPerfExportStep::new,
            MaxoPerfStep.MaxoPerfValidateStep::new,
            MaxoPerfStep.MaxoPerfPreparedReviewStep::new,
            MaxoPerfStep.MaxoPerfApprovePreparedStep::new,
            MaxoPerfStep.MaxoPerfDeclinePreparedStep::new,
            MaxoPerfStep.MaxoPerfPreparationStatusStep::new,
            MaxoPerfStep.MaxoPerfPreparationReceiptStep::new);

    @Test
    void everyStepFormRendersRoundTripsAndGeneratesItsSnippet(JenkinsRule j) throws Exception {
        Fakes.secret("key", Fakes.API_KEY);
        List<String> names = List.of(
                "maxoperfRun",
                "maxoperfPush",
                "maxoperfApply",
                "maxoperfPlan",
                "maxoperfExport",
                "maxoperfValidate",
                "maxoperfPreparedReview",
                "maxoperfApprovePrepared",
                "maxoperfDeclinePrepared",
                "maxoperfPreparationStatus",
                "maxoperfPreparationReceipt");
        for (int i = 0; i < STEPS.size(); i++) {
            ParamKeys params = new ParamKeys();
            params.setCredentialsId("key");
            params.setPaths("a.yml");
            params.setWait(false);
            params.setDryRun(true);
            params.setTimeoutMinutes(5);
            MaxoPerfStep saved =
                    new StepConfigTester(j).configRoundTrip(STEPS.get(i).apply(params));
            assertEquals(params.toArgs(), saved.getParams().toArgs());
            assertEquals(
                    names.get(i)
                            + " credentialsId: 'key', dryRun: true, paths: 'a.yml', timeoutMinutes: 5, wait: false",
                    Snippetizer.object2Groovy(saved));
            // untouched form: one argument that is the default, because Declarative rejects a call without any
            MaxoPerfStep untouched =
                    new StepConfigTester(j).configRoundTrip(STEPS.get(i).apply(null));
            assertEquals(java.util.Map.of(), untouched.getParams().toArgs());
            assertEquals(names.get(i) + " onFailure: 'failure'", Snippetizer.object2Groovy(untouched));
        }
        assertEquals(
                java.util.Map.of(),
                ParamKeys.dropDefaults(JSONObject.fromObject("{\"wait\":true,\"dryRun\":false}")));
    }

    @Test
    void credentialsDropdownListsSecretTextOnly(JenkinsRule j) throws Exception {
        Fakes.secret("secret-text", "x");
        SystemCredentialsProvider.getInstance()
                .getCredentials()
                .add(new UsernamePasswordCredentialsImpl(CredentialsScope.GLOBAL, "user-pass", "", "u", "p"));
        FreeStyleProject project = j.createFreeStyleProject();
        var params = j.jenkins.getDescriptorByType(ParamKeys.DescriptorImpl.class);
        assertEquals(
                List.of("", "secret-text"),
                params.doFillCredentialsIdItems(project, "").stream().map(o -> o.value).toList());
        assertEquals(
                List.of("", "secret-text"),
                params.doFillGithubCredentialsIdItems(project, "").stream().map(o -> o.value).toList());
        var builder = j.jenkins.getDescriptorByType(MaxoPerfBuilder.DescriptorImpl.class);
        assertEquals(
                ParamKeys.COMMANDS,
                builder.doFillCommandItems(project).stream().map(o -> o.value).toList());

        j.jenkins.setSecurityRealm(j.createDummySecurityRealm());
        j.jenkins.setAuthorizationStrategy(new org.jvnet.hudson.test.MockAuthorizationStrategy()
                .grant(jenkins.model.Jenkins.READ, hudson.model.Item.READ)
                .everywhere()
                .to("reader"));
        try (var as = hudson.security.ACL.as2(hudson.model.User.getById("reader", true).impersonate2())) {
            assertEquals(
                    List.of("current"),
                    params.doFillCredentialsIdItems(project, "current").stream().map(o -> o.value).toList());
            assertEquals(0, params.doFillOnFailureItems(project).size());
            assertEquals(0, builder.doFillCommandItems(project).size());
        }
    }
}
