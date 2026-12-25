#!/usr/bin/env node
// Verifies resolved blocking review findings cite a real fix commit and an existing regression test.
// Usage: node scripts/check-review-blocking.mjs [--file <path>]
import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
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
  console.error('check-review-blocking: not inside a git work tree');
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
  console.error(`check-review-blocking: ${ledgerPath} not found`);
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
  const rejectionRe = /\b(?:reject(?:ed)?|declined|wontfix|won't fix|not reproducible|invalid|not a finding)\b/i;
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

if (failures.length > 0) {
  console.error(`check-review-blocking: ${failures.length} unresolved reference issue(s) in tasks/review-blocking.md:`);
  for (const failure of failures) console.error(`  - ${failure}`);
  process.exit(1);
}
console.log(`check-review-blocking: ${entries.length} blocking entr${entries.length === 1 ? 'y' : 'ies'} checked; resolved entries cite existing fix commits and regression tests`);
