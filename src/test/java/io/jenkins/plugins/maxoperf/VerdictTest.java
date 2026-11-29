package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;

import hudson.model.Result;
import org.junit.jupiter.api.Test;

class VerdictTest {
    @Test
    void exitCodeAndOnFailure() {
        for (int exit : new int[] {0, 1, 2, 3, 4, 137}) {
            Result failure = exit == 0 ? Result.SUCCESS : Result.FAILURE;
            Result unstable = exit == 1 || exit == 4 ? Result.UNSTABLE : failure;
            assertEquals(failure, MaxoPerfExecutor.verdict(exit, "failure"), "failure, exit " + exit);
            assertEquals(unstable, MaxoPerfExecutor.verdict(exit, "unstable"), "unstable, exit " + exit);
        }
    }
}
