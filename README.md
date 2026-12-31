# MaxoPerf Load Test: Jenkins plugin

Run [MaxoPerf](https://maxoperf.com) load and browser tests from Jenkins, gate the build on the verdict, and keep
MaxoPerf resources as code. The plugin is a thin adapter around the
[`@maxoperf/cli`](https://www.npmjs.com/package/@maxoperf/cli) `ci` command.

## Requirements

- On every agent that runs a MaxoPerf step: Node.js 20 or newer with `npm` on the step's `PATH` (a `tools { nodejs }`
  installation works), and access to your npm registry.
- A MaxoPerf API key stored as a **Secret text** credential.

## Install

See [Jenkins load testing plugin](https://maxoperf.com/docs/integrations/jenkins/) for how to get and install it.

This plugin and the MaxoPerf shared library are alternatives that define the same step names: install one.

## Configure

**Manage Jenkins → System → MaxoPerf**, then **Test connection**. Or with Configuration as Code:

```yaml
unclassified:
  maxoperf:
    credentialsId: maxoperf-api-key
    accountId: acn-0123456789
    apiBase: https://app.maxoperf.com
    cliPackage: '@maxoperf/cli@1'
```

| Setting | Meaning |
| --- | --- |
| `credentialsId` | Secret text credential with the API key |
| `accountId` | MaxoPerf account id |
| `projectId`, `workspaceId` | Defaults of lowest priority: a step value, a target or a resource file wins, and so does `MAXOPERF_PROJECT_ID` / `MAXOPERF_WORKSPACE_ID` set by the job |
| `apiBase` | API origin, default `https://app.maxoperf.com` |
| `cliPackage` | npm spec installed on the agent, default `@maxoperf/cli@1` |

## Use

```groovy
node {
  checkout scm
  // projectId can be left out if the account has one project, or if the test file, a target or the settings name one
  def r = maxoperfRun(projectId: 'prj-0123456789', paths: '.maxoperf/tests/checkout.yml', onFailure: 'unstable')
  echo "${r.status} ${r.reportUrl}"
  // optional, needs the JUnit plugin; only this build's reports, not those earlier builds left in the workspace
  junit testResults: "maxoperf-reports/${env.BUILD_NUMBER}/*.xml", allowEmptyResults: true
}
```

In a Declarative Pipeline, give a step at least one argument: Jenkins rejects `maxoperfRun()` there since 1.1.0. To use
only defaults, write `maxoperfRun(onFailure: 'failure')`, which is what the Snippet Generator produces for an
untouched form.

In Job DSL, the build step's fields other than `command` go in a `params { }` block since 1.1.0. Saved jobs are not
affected.

Freestyle jobs use the build step **MaxoPerf Load Test**. It has the same fields and a command list. There, `$VAR`
and `${VAR}` are expanded in `paths`, `testIds`, `tags`, `configOverrides`, `vars`, `accountId`, `projectId`,
`workspaceId`, `target`, `source` and `junitFile`, never in credential ids or `apiBase`. Pipeline values are passed
as written; Groovy does the interpolation.

For test results in a Freestyle job, add the post-build action **Publish JUnit test result report** (JUnit plugin)
with **Test report XMLs** `maxoperf-reports/${BUILD_NUMBER}/*.xml` and **Allow empty results** ticked. The path
keeps reports of earlier builds out.

Use `maxoperfRun`, `maxoperfPush`, `maxoperfApply`, `maxoperfPlan`, `maxoperfExport` and `maxoperfValidate` for tests and resources.

For an existing MiniPerf run, inspect `maxoperfPreparedReview` and its quote privately before
calling `maxoperfApprovePrepared` or `maxoperfDeclinePrepared` in a separate, manually gated step.
Check `maxoperfPreparationStatus` after a lost reply. Reuse the request ID only for an identical retry.
Read `maxoperfPreparationReceipt` for the actual operations and charges. Use a CLI version that
supports preparation and keep the returned `output` out of build logs.

### Parameters

Unset parameters are not sent, so the CLI default applies.

| Parameter | Type | Meaning |
| --- | --- | --- |
| `credentialsId`, `accountId` | String | Override the global values |
| `projectId`, `workspaceId` | String | Project and workspace |
| `paths` | String | Resource files or globs, one per line |
| `testIds`, `tags` | String | `run`: existing tests by id or tag |
| `miniPerfApprovalFile` | String | Private launch approval file for one saved test, absolute path outside the checkout (mode 600) |
| `runId` | String | Existing MiniPerf run for preparation commands |
| `reviewKey`, `requestId` | String | Exact reviewed key and a UUID for one approval or decline |
| `authorizeLive` | Boolean | Approve the quoted live operations, evidence sharing and spending (default `false`) |
| `configOverrides`, `vars` | String | `KEY=VALUE` lines |
| `wait` | Boolean | `run`: wait for the verdict (default `true`) |
| `cancelOnAbort` | Boolean | `run`: cancel started runs when the build is aborted (default `true`) |
| `failOn` | String | `criteria` (default) or `never` |
| `onFailure` | String | `failure` (default) or `unstable` |
| `timeoutMinutes` | Integer | `run`: minutes to wait per run (default 60) |
| `junitFile` | String | `run`: report path, default `maxoperf-reports/<BUILD_NUMBER>/junit-<random>.xml` |
| `prComment`, `githubCredentialsId` | Boolean, String | `run`: one GitHub pull request comment; the token is required |
| `noApply`, `noAdopt`, `allowRestart`, `dryRun`, `exitCode` | Boolean | The CLI flags of the same names |
| `target`, `source`, `lockTimeout`, `prune`, `kind`, `resource` | String | The CLI options of the same names |
| `apiBase` | String | A value different from the global one needs `credentialsId` on the step |

### Verdict

| CLI exit | Build |
| --- | --- |
| 0 | success |
| 1 (criteria not met), 4 (pending changes) | `FAILURE`, or `UNSTABLE` with `onFailure: 'unstable'` |
| 2 (configuration), 3 (API or network), anything else | `FAILURE` |

A step returns a map: `schemaVersion`, `command`, `exitCode`, `passed`, `results` (one entry per test), `testId`,
`runId`, `status`, `reportUrl`, `output` (plan, export or preparation document), `message`, `cliSchemaVersion`.

`run` results also appear on the build page under **MaxoPerf results**: the tests, then their criteria.

## Security

- The API key and the GitHub token reach the CLI only as environment variables. User values travel in a params file,
  never in a shell command line.
- `cliPackage` is code that runs on your agents with the API key, so only administrators can set that setting.
- A step that names an `apiBase` other than the global one must name its own credential, so the `apiBase` parameter
  cannot redirect the global key. This does not protect the key from people who can edit jobs.
- Anyone who can edit a job or its environment can run code with the credentials that job can use, for example through
  `NODE_OPTIONS`, `PATH` or `npm_config_registry`, because `npm` and the CLI run with the step's environment. Where
  job authors are not trusted, leave the global API key empty and use folder-scoped credentials.

## Limitations

- `junit` marks a build `UNSTABLE` when the report has failures, even with `failOn: 'never'`.
- A step does not survive a controller restart: it fails, and the MaxoPerf run continues.
- The CLI has no HTTP proxy support, so agents need direct access to the API.
- Windows agents are supported by design but are not covered by automated tests.
- Node.js and `npm` are looked up on the agent's file system. Steps inside a container step (Docker or Kubernetes
  `container`) are not tested.
- Aborting a build cancels the runs the step started. If an agent is lost or the process is killed while a run is
  being started, check the MaxoPerf console.

## Development

`mvn verify` with JDK 21 and Node.js 20+ on the `PATH`. The tests use a fake CLI package in
`src/test/resources/fake-cli`.
