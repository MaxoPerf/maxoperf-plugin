package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** There is no Windows CI: the Windows command is pinned here. */
class CommandTest {
    @Test
    void windowsInstallCommandQuotesPathsWithSpacesAndParentheses() {
        List<String> command = MaxoPerfExecutor.installCommand(
                        "C:\\Program Files (x86)\\nodejs\\npm.cmd",
                        "C:\\ci agent\\ws (2)@tmp\\maxoperf1",
                        "@maxoperf/cli@1",
                        false)
                .toList();
        assertEquals(
                List.of(
                        "cmd.exe",
                        "/C",
                        "\"\"C:\\Program Files (x86)\\nodejs\\npm.cmd\"",
                        "install",
                        "--prefix",
                        "\"C:\\ci agent\\ws (2)@tmp\\maxoperf1\"",
                        "@maxoperf/cli@1",
                        "--no-audit",
                        "--no-fund",
                        "--ignore-scripts",
                        "&&",
                        "exit",
                        "%%ERRORLEVEL%%\""),
                command);
    }

    @Test
    void unixInstallCommandIsAPlainArgumentList() {
        assertEquals(
                List.of(
                        "/usr/bin/npm",
                        "install",
                        "--prefix",
                        "/tmp/a b",
                        "@maxoperf/cli@1",
                        "--no-audit",
                        "--no-fund",
                        "--ignore-scripts"),
                MaxoPerfExecutor.installCommand("/usr/bin/npm", "/tmp/a b", "@maxoperf/cli@1", true)
                        .toList());
    }

    @Test
    void cliPackageAllowList() {
        for (String ok : List.of("@maxoperf/cli@1", "@maxoperf/cli@1.4.0", "/opt/cli/maxoperf-cli-1.4.0.tgz",
                "C:\\tools\\cli.tgz", "https://mirror.example/cli.tgz")) {
            assertTrue(MaxoPerfExecutor.CLI_PACKAGE.matcher(ok).matches(), ok);
        }
        for (String bad : List.of("a&calc", "a|b", "$(id)", "a;b", "\"a\"", "--registry", "a\nb", "")) {
            assertFalse(MaxoPerfExecutor.CLI_PACKAGE.matcher(bad).matches(), bad);
        }
    }
}
