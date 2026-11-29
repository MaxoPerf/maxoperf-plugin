#!/usr/bin/env node
// Test double of `maxoperf ci <params.json> --result <file> --abort-file <file>`.
// Records each call under ./fake-cli-records/ and is steered by the step's environment:
//   FAKE_EXIT        exit code (default 0)
//   FAKE_FIXTURE     file in ../fixtures (default: passed | failed for run, plan otherwise)
//   FAKE_WAIT_ABORT  wait until the abort file appears
//   FAKE_NO_RESULT   crash: stderr only, no result file
//   FAKE_SLEEP_MS    answer after this long, ignoring the abort file
//   FAKE_LOCK_DIR    make cleanup fail: "abort" = the abort file cannot be written, "delete" = the temp dir stays
'use strict';
const fs = require('fs');
const path = require('path');

const [, , command, paramsPath, , resultPath, , abortPath] = process.argv;
const params = JSON.parse(fs.readFileSync(paramsPath, 'utf8'));
const env = {};
for (const [key, value] of Object.entries(process.env)) {
  if (/^(MAXOPERF_|GIT_|CHANGE_|BUILD_|JOB_NAME$|STAGE_NAME$|MARKER$)/.test(key)) env[key] = value;
}
const records = path.join(process.cwd(), 'fake-cli-records');
fs.mkdirSync(records, { recursive: true });
const recordPath = path.join(records, `${Date.now()}-${process.pid}.json`);
const record = { command, params, env, cwd: process.cwd(), pid: process.pid, paramsPath, abortSeen: false };
const save = () => fs.writeFileSync(recordPath, JSON.stringify(record));
save();

const stepDir = path.dirname(paramsPath);
if (process.env.FAKE_LOCK_DIR === 'abort') fs.chmodSync(stepDir, 0o500);
if (process.env.FAKE_LOCK_DIR === 'delete') {
  const locked = path.join(stepDir, 'locked');
  fs.mkdirSync(locked);
  fs.writeFileSync(path.join(locked, 'file'), '');
  fs.chmodSync(locked, 0o000);
}

const exit = Number(process.env.FAKE_EXIT || 0);
process.stderr.write(`fake-cli: ${params.command}\n`);

function finish(code) {
  if (process.env.FAKE_NO_RESULT) {
    process.stderr.write('fake-cli: boom, crashed before the result\n');
    process.exit(code || 1);
  }
  const fallback = params.command !== 'run' ? 'plan' : code === 0 ? 'passed' : 'failed';
  const fixture = process.env.FAKE_FIXTURE || fallback;
  const result = JSON.parse(fs.readFileSync(path.join(__dirname, '..', 'fixtures', `${fixture}.json`), 'utf8'));
  result.command = params.command;
  result.exitCode = code;
  fs.writeFileSync(resultPath, JSON.stringify(result));
  process.stdout.write('fake-cli stdout is ignored\n');
  process.exitCode = code;
}

if (process.env.FAKE_WAIT_ABORT) {
  process.stderr.write('fake-cli: waiting\n');
  const timer = setInterval(() => {
    if (!fs.existsSync(abortPath)) return;
    clearInterval(timer);
    clearTimeout(guard); // it would keep the process alive after cancelling
    record.abortSeen = true;
    save();
    // Cancelling takes a moment: the adapter must not kill us meanwhile.
    setTimeout(() => {
      record.exitedCleanly = true;
      save();
      process.stderr.write('fake-cli: cancelled\n');
      finish(3);
    }, 1500);
  }, 100);
  const guard = setTimeout(() => process.exit(9), 120000);
} else if (process.env.FAKE_SLEEP_MS) {
  setTimeout(() => finish(exit), Number(process.env.FAKE_SLEEP_MS));
} else {
  finish(exit);
}
