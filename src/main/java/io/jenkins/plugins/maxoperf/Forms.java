package io.jenkins.plugins.maxoperf;

import com.cloudbees.plugins.credentials.common.StandardListBoxModel;
import hudson.model.Item;
import hudson.security.ACL;
import hudson.util.ListBoxModel;
import java.util.List;
import jenkins.model.Jenkins;
import org.jenkinsci.plugins.plaincredentials.StringCredentials;

/** Dropdown contents, each behind a permission check: configure the job, or administer Jenkins outside a job. */
final class Forms {
    private Forms() {}

    static boolean allowed(Item item) {
        return item == null ? Jenkins.get().hasPermission(Jenkins.ADMINISTER) : item.hasPermission(Item.CONFIGURE);
    }

    static ListBoxModel secretTexts(Item item, String current) {
        StandardListBoxModel items = new StandardListBoxModel();
        if (!allowed(item)) {
            return items.includeCurrentValue(current == null ? "" : current);
        }
        return items.includeEmptyValue()
                .includeAs(ACL.SYSTEM2, item, StringCredentials.class, List.of())
                .includeCurrentValue(current == null ? "" : current);
    }

    /** @param labelsAndValues alternating label, value */
    static ListBoxModel options(Item item, String... labelsAndValues) {
        ListBoxModel items = new ListBoxModel();
        if (allowed(item)) {
            for (int i = 0; i < labelsAndValues.length; i += 2) {
                items.add(labelsAndValues[i], labelsAndValues[i + 1]);
            }
        }
        return items;
    }
}
