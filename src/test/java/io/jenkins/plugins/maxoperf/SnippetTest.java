package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.cloudbees.plugins.credentials.CredentialsScope;
import com.cloudbees.plugins.credentials.SystemCredentialsProvider;
import com.cloudbees.plugins.credentials.impl.UsernamePasswordCredentialsImpl;
import hudson.model.FreeStyleProject;
import java.util.List;
import java.util.function.Supplier;
import net.sf.json.JSONObject;
import org.jenkinsci.plugins.workflow.cps.Snippetizer;
import org.jenkinsci.plugins.workflow.steps.StepConfigTester;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class SnippetTest {
    private static final List<Supplier<MaxoPerfStep>> STEPS = List.of(
            MaxoPerfStep.MaxoPerfRunStep::new,
            MaxoPerfStep.MaxoPerfPushStep::new,
            MaxoPerfStep.MaxoPerfApplyStep::new,
            MaxoPerfStep.MaxoPerfPlanStep::new,
            MaxoPerfStep.MaxoPerfExportStep::new,
            MaxoPerfStep.MaxoPerfValidateStep::new);

    @Test
    void everyStepFormRendersRoundTripsAndGeneratesItsSnippet(JenkinsRule j) throws Exception {
        Fakes.secret("key", Fakes.API_KEY);
        List<String> names = List.of(
                "maxoperfRun",
                "maxoperfPush",
                "maxoperfApply",
                "maxoperfPlan",
                "maxoperfExport",
                "maxoperfValidate");
        for (int i = 0; i < STEPS.size(); i++) {
            MaxoPerfStep step = STEPS.get(i).get();
            step.setCredentialsId("key");
            step.setPaths("a.yml");
            step.setWait(false);
            step.setDryRun(true);
            step.setTimeoutMinutes(5);
            MaxoPerfStep saved = new StepConfigTester(j).configRoundTrip(step);
            j.assertEqualDataBoundBeans(step, saved);
            assertEquals(
                    names.get(i)
                            + " credentialsId: 'key', dryRun: true, paths: 'a.yml', timeoutMinutes: 5, wait: false",
                    Snippetizer.object2Groovy(saved));
            // untouched form: no noise in the snippet
            assertEquals(names.get(i) + "()", Snippetizer.object2Groovy(new StepConfigTester(j)
                    .configRoundTrip(STEPS.get(i).get())));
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
        var step = j.jenkins.getDescriptorByType(MaxoPerfStep.MaxoPerfRunStep.DescriptorImpl.class);
        assertEquals(
                List.of("", "secret-text"),
                step.doFillCredentialsIdItems(project, "").stream().map(o -> o.value).toList());
        assertEquals(
                List.of("", "secret-text"),
                step.doFillGithubCredentialsIdItems(project, "").stream().map(o -> o.value).toList());
        var builder = j.jenkins.getDescriptorByType(MaxoPerfBuilder.DescriptorImpl.class);
        assertEquals(
                List.of("", "secret-text"),
                builder.doFillCredentialsIdItems(project, "").stream().map(o -> o.value).toList());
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
                    step.doFillCredentialsIdItems(project, "current").stream().map(o -> o.value).toList());
            assertEquals(0, step.doFillOnFailureItems(project).size());
            assertEquals(0, builder.doFillCommandItems(project).size());
        }
    }
}
