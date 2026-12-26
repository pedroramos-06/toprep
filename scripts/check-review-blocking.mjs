#!/usr/bin/env node
// Verifies resolved blocking review findings cite a real fix commit and an existing regression test.
// Usage: node scripts/check-review-blocking.mjs [--file <path>]
import { execFileSync } from 'node:child_process';
import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';

const git = (args, { cwd } = {}) => {
  try {
    return execFileSync('git', args, { cwd, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] });
  } catch {
    return null;
  }
};

const top = git(['rev-parse', '--show-toplevel'])?.trim();
if (!top) {
  console.error('check-review-blocking: FAILED — not inside a git work tree');
  console.error('Where: current working directory');
  console.error('Why: resolved review findings must cite a real commit and regression test from this repository.');
  console.error('Fix: run the check from inside the TopRep git work tree.');
  console.error('Do not: bypass the check or fake repository metadata.');
  console.error('Report to orchestrator instead when: the work tree is missing or the environment is misconfigured.');
  process.exit(2);
}
process.chdir(top);

const arg = (name) => {
  const i = process.argv.indexOf(name);
  return i > -1 ? process.argv[i + 1] : null;
};
const fileArg = arg('--file');
const ledgerPath = fileArg ? resolve(fileArg) : join(top, 'tasks', 'review-blocking.md');
if (!existsSync(ledgerPath)) {
  console.error('check-review-blocking: FAILED — review-blocking ledger not found');
  console.error(`Where: ${ledgerPath}`);
  console.error('Why: resolved review findings must cite a real commit and regression test from this ledger.');
  console.error('Fix: restore tasks/review-blocking.md or pass the correct ledger path with --file <path>.');
  console.error('Do not: create a fake ledger or bypass the check.');
  console.error('Report to orchestrator instead when: the ledger is missing unexpectedly or the path/task setup is wrong.');
  process.exit(2);
}

const lines = readFileSync(ledgerPath, 'utf8').split('\n');
const entries = [];
let currentTask = null;
let currentEntry = null;
for (const line of lines) {
  const heading = /^##\s+(.+)$/.exec(line);
  if (heading) {
    currentTask = heading[1].trim();
    currentEntry = null;
    continue;
  }
  if (!currentTask) continue;
  const entryMatch = /^-\s+\*\*(F\d+)\b/.exec(line);
  if (entryMatch) {
    currentEntry = { task: currentTask, id: entryMatch[1], lines: [line] };
    entries.push(currentEntry);
    continue;
  }
  if (currentEntry && /^\s+/.test(line)) {
    currentEntry.lines.push(line);
  } else if (line.trim() !== '' && !/^\s+/.test(line)) {
    currentEntry = null;
  }
}

const failures = [];
const shaRe = /\b([0-9a-f]{7,40})\b/i;
const testRefRe = /\*\*Regression test:\*\*\s*`([^`]+?)::([^`]+?)`/;

for (const entry of entries) {
  const block = entry.lines.join('\n');
  const dispositionMatch = /\*\*Disposition:\*\*\s*(.*)/i.exec(block);
  const disposition = dispositionMatch ? dispositionMatch[1].trim() : '';
  const rejectionRe = /^\s*(?:reject(?:ed)?|declined|wontfix|won't fix|not reproducible|not a finding)\b/i;
  if (rejectionRe.test(disposition)) continue;

  const location = `${entry.task} ${entry.id}`;
  const commitMatch = /fixed in\s+`?([0-9a-f]{7,40})`?/i.exec(disposition)
    ?? /\bcommit\s+`?([0-9a-f]{7,40})`?/i.exec(disposition)
    ?? shaRe.exec(disposition);
  if (!commitMatch) {
    failures.push(`${location}: resolved entry does not cite a fix commit (expected "fixed in \`<sha>\`")`);
  } else {
    const sha = commitMatch[1];
    const exists = git(['cat-file', '-e', `${sha}^{commit}`], { cwd: top }) !== null;
    if (!exists) failures.push(`${location}: fix commit ${sha} does not exist in git`);
  }

  const testMatch = testRefRe.exec(block);
  if (!testMatch) {
    failures.push(`${location}: resolved entry does not cite a regression test (expected "- **Regression test:** \`path::testName\`")`);
  } else {
    const testPath = testMatch[1];
    const testName = testMatch[2];
    if (!/(^|\/)(test|androidTest)\//.test(testPath)) {
      failures.push(`${location}: regression test path is not a test source path: ${testPath}`);
    } else if (!existsSync(join(top, testPath))) {
      failures.push(`${location}: regression test file does not exist: ${testPath}`);
    } else {
      const testSource = readFileSync(join(top, testPath), 'utf8');
      const escaped = testName.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
      const functionRe = new RegExp(`\\bfun\\s+(?:\\x60${escaped}\\x60|${escaped})\\s*\\(`);
      if (!functionRe.test(testSource)) {
        failures.push(`${location}: regression test function not found: ${testPath}::${testName}`);
      }
    }
  }
}

// Correctness/security invariants for the live-app harness: logcat scope must match the docs
// and raw session prefs must never be written to a host temp file without cleanup.
const verifyPath = join(top, '.agents', 'skills', 'verify-toprep', 'verify.sh');
const functionBody = (source, header) => {
  const start = source.indexOf(header);
  if (start === -1) return null;
  const rest = source.slice(start + header.length);
  const end = rest.indexOf('\n}\n');
  return end === -1 ? rest : rest.slice(0, end);
};
if (existsSync(verifyPath)) {
  const verify = readFileSync(verifyPath, 'utf8');
  const docs = [
    verifyPath,
    join(top, '.agents', 'skills', 'verify-toprep', 'SKILL.md'),
    join(top, '.agents', 'skills', 'verify-toprep', 'features', 'README.md'),
  ];
  const featuresDir = join(top, '.agents', 'skills', 'verify-toprep', 'features');
  if (existsSync(featuresDir)) {
    for (const entry of readdirSync(featuresDir)) {
      if (entry.endsWith('.md')) docs.push(join(featuresDir, entry));
    }
  }
  const logcatBody = functionBody(verify, 'capture_logcat_token_check() {');
  if (logcatBody && /\blogcat\s+-d\b/.test(logcatBody)) {
    const filtered = /--pid|pidof/.test(logcatBody);
    const usageIndex = verify.indexOf('assert-no-token-logs [file]');
    const usageText = usageIndex === -1 ? '' : verify.slice(usageIndex, usageIndex + 260);
    if (!filtered) {
      if (!/assert-no-token-logs \[file\][\s\S]{0,220}device logcat buffer[\s\S]{0,140}all processes/.test(verify)) {
        failures.push(
          '.agents/skills/verify-toprep/verify.sh: assert-no-token-logs scans the full device logcat buffer without --pid filtering; usage must document "device logcat buffer (all processes ...)"',
        );
      }
      for (const doc of docs) {
        if (!existsSync(doc)) continue;
        const content = readFileSync(doc, 'utf8');
        if (/app\s+logcat|app\s+logs/i.test(content)) {
          failures.push(
            `${doc.slice(top.length + 1)}: claims the logcat token check scans app-only logs while verify.sh scans the full device buffer`,
          );
        }
      }
    } else {
      const documentsAppScope =
        /\b(?:app(?:\.toprep)?|application|toprep)\b[^\n]{0,40}\blog(?:cat|s)?\b|\bapp[- ]scoped\b/i.test(
          usageText,
        );
      const claimsFullBuffer =
        /all\s+processes|full\s+device\s+(?:logcat\s+)?buffer|device\s+logcat\s+buffer/i.test(
          usageText,
        );
      if (!documentsAppScope || claimsFullBuffer) {
        failures.push(
          '.agents/skills/verify-toprep/verify.sh: capture_logcat_token_check filters logcat to the app with --pid/pidof; usage must document app-scoped logs instead of the full device buffer',
        );
      }
      for (const doc of docs) {
        if (!existsSync(doc)) continue;
        const content = readFileSync(doc, 'utf8');
        if (/device\s+logcat\s+buffer|all\s+processes/i.test(content)) {
          failures.push(
            `${doc.slice(top.length + 1)}: claims the logcat token check scans the full device buffer while verify.sh filters logcat to the app`,
          );
        }
      }
    }
  }
  const sessionBody = functionBody(verify, 'capture_session_state() {');
  if (sessionBody && /shared_prefs/.test(sessionBody)) {
    const normalizedSessionBody = sessionBody.replace(/\\\r?\n/g, ' ');
    const withoutHarmlessRedirects = normalizedSessionBody
      .replace(/(?:&|\d)?>>?\s*\/dev\/null\b/g, '')
      .replace(/\d?>&\d/g, '');
    const usesTempFile = /\b(?:mktemp|temp_file)\b/.test(sessionBody);
    const redirectsPrefsCapture = /shared_prefs[^\n]*?>\s*[^\s;&|]+/.test(withoutHarmlessRedirects);
    const hasTrap = /\btrap\s+/.test(sessionBody);
    const pipesPrefsToStdin =
      !redirectsPrefsCapture && /shared_prefs[^\n]*(?<!\|)\|(?!\|)/.test(normalizedSessionBody);
    if ((usesTempFile || redirectsPrefsCapture) && !hasTrap && !pipesPrefsToStdin) {
      failures.push(
        '.agents/skills/verify-toprep/verify.sh: capture_session_state writes raw token-bearing session prefs to a host temp file or redirect without trap cleanup or stdin pipe',
      );
    }
  }
}

if (failures.length > 0) {
  console.error(`check-review-blocking: FAILED — ${failures.length} review/verification issue(s)`);
  console.error('Where:');
  for (const failure of failures) console.error(`  - ${failure}`);
  console.error('Why: resolved blocking findings and harness correctness/security invariants are only trustworthy when their references and behavior match the repository.');
  console.error('Fix: correct the ledger entry to cite an existing fix commit and regression test, document logcat scope honestly, and avoid raw-token temp files.');
  console.error('Do not: invent SHAs, test files, or test names; fake a rejection disposition; weaken harness checks; or edit ledger entries dishonestly.');
  console.error('Report to orchestrator instead when: the finding is not actually fixed, should be reopened or rejected, or the ledger entry conflicts with the task record.');
  process.exit(1);
}
console.log(`check-review-blocking: ${entries.length} blocking entr${entries.length === 1 ? 'y' : 'ies'} checked; resolved entries cite existing fix commits and regression tests`);
