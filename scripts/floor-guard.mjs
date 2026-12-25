#!/usr/bin/env node
// floor-guard.mjs — diff-scoped enforcement of the CONSTRAINTS.md floor.
// Usage: node floor-guard.mjs [--base <ref>]   (default base: origin/main, else main/master)
import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';

const explicitBase = (() => {
  const i = process.argv.indexOf('--base');
  return i > -1 ? process.argv[i + 1] : null;
})();

// `git diff --no-index` exits 1 whenever the two sides differ, which is the normal case for a
// new file, so that output is kept. Any other failure is null, and null never reads as clean.
const git = (args, { diffExit = false } = {}) => {
  try { return execFileSync('git', args, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] }); }
  catch (e) { return diffExit && e.status === 1 && typeof e.stdout === 'string' ? e.stdout : null; }
};
const bail = (msg) => {
  console.error([
    'floor-guard: FAILED — cannot evaluate the floor safely',
    `Where: ${msg}`,
    'Why: the floor guard fails closed when it cannot see the full diff, so an unreadable base or diff is never reported as clean.',
    'Fix: run from inside the git work tree, ensure the base ref/merge base exists, or pass --base <ref>; resolve any file or permission error and rerun npm run check:floor.',
    'Do not: bypass the hook, invent a base ref, skip the check, or weaken CONSTRAINTS.md.',
    'Report to orchestrator instead when: the clone is shallow or missing the base branch, git state is unexpected, or the guard still errors after the obvious fix.',
  ].join('\n'));
  process.exit(2);
};

// Run from the top of the work tree. `git ls-files` lists only the current directory's subtree,
// relative to it, so a guard started in a subfolder would miss untracked files elsewhere and name
// the rest differently from `git diff`, which always covers the whole tree.
const top = git(['rev-parse', '--show-toplevel'])?.trim();
if (!top) bail('not inside a git work tree');
process.chdir(top);

const refExists = (ref) => git(['rev-parse', '--verify', '--quiet', ref]) !== null;
const base = explicitBase
  ?? (refExists('origin/main') ? 'origin/main'
    : refExists('main') ? 'main'
      : refExists('master') ? 'master'
        : null);
if (!base) bail('no base ref found (tried origin/main, main, master); pass --base <ref>');

// Merge base; bail to exit 2 rather than pretending a shallow/rootless clone is clean.
const mergeBase = git(['merge-base', base, 'HEAD'])?.trim();
if (!mergeBase) bail('no merge base against ' + base);

// Unified diff plus untracked files (git diff alone cannot see new files).
const tracked = git(['diff', '--unified=0', mergeBase, '--']);
if (tracked === null) bail('could not diff against ' + mergeBase);
const untrackedFiles = git(['ls-files', '--others', '--exclude-standard']);
if (untrackedFiles === null) bail('could not list untracked files');
const untracked = untrackedFiles.split('\n').filter(Boolean).map((f) => {
  const d = git(['diff', '--no-index', '--unified=0', '/dev/null', f], { diffExit: true });
  if (d === null) bail('could not diff untracked file ' + f);
  return d;
}).join('\n');
const diff = tracked + '\n' + untracked;

// `.constraintsignore`: one glob per line, for paths the guard should not scan for code patterns.
const globToRe = (g) => new RegExp('^' + g.trim()
  .replace(/[.+^${}()|[\]\\]/g, '\\$&')
  .replace(/\*\*/g, '\u0000')
  .replace(/\*/g, '[^/]*')
  .replace(/\u0000/g, '.*')
  .replace(/\?/g, '.') + '$');
const ignored = existsSync('.constraintsignore')
  ? readFileSync('.constraintsignore', 'utf8').split('\n').map((l) => l.trim()).filter((l) => l && !l.startsWith('#'))
  : [];
const isIgnored = (f) => ignored.some((g) => globToRe(g).test(f));

// Walk the diff. `---` and `+++` are file headers only between a file's `diff` line and its first
// `@@` hunk; inside a hunk every line is content, so an added `++i` (shown as `+++i`) or a removed
// `-- comment` is a change, not a header. Both headers name the file, so a deletion
// (`+++ /dev/null`) keeps its name. Each `@@ -old +new @@` header sets the line numbers, so a
// finding can name its location without repeating the line's text.
const added = [], removed = [], deleted = [];
const pathOf = (s) => s.replace(/^[ab]\//, '').replace(/\t$/, ''); // git ends a path with a space in a tab
let file = '', oldFile = '', inHeader = false, oldLine = 0, newLine = 0;
for (const line of diff.split('\n')) {
  if (line.startsWith('diff ')) inHeader = true;
  else if (line.startsWith('@@')) {
    inHeader = false;
    const m = /^@@ -(\d+)(?:,\d+)? \+(\d+)/.exec(line);
    if (m) { oldLine = Number(m[1]); newLine = Number(m[2]); }
  }
  else if (inHeader) {
    if (line.startsWith('--- ')) oldFile = pathOf(line.slice(4));
    else if (line.startsWith('+++ ')) {
      const newFile = pathOf(line.slice(4));
      file = newFile === '/dev/null' ? oldFile : newFile;
      if (newFile === '/dev/null') deleted.push(file);
    }
  }
  else if (line.startsWith('+')) added.push({ file, line: newLine++, text: line.slice(1) });
  else if (line.startsWith('-')) removed.push({ file, oldPath: oldFile, line: oldLine++, text: line.slice(1) });
  else if (line.startsWith(' ')) { oldLine++; newLine++; } // context, e.g. from diff.interHunkContext
}

// A finding carries the file and line, never the line's text: a suppressed or TODO line is often
// the one holding a secret-like value, and the report ends up in terminals and agent logs.
const findings = [];
const flag = (rule, where) => findings.push({ rule, where });
const at = (l) => `${l.file}:${l.line}`; // added line, numbered in the new file
const atBase = (l) => `${l.oldPath}:${l.line} (removed)`; // removed line, named and numbered as in the base
const isMarkdown = (f) => /\.(md|markdown)$/i.test(f);
const isTest = (f) => /(?:Test|Tests|Spec)\.kt$|\.(test|spec)\.[cm]?[jt]sx?$|(?:^|\/)(?:test|androidTest)\//.test(f) || /_test\.|test_/.test(f);
const isConstraints = (f) => /CONSTRAINTS\.md$/.test(f);

// 1. Silenced checker — Kotlin/Android, JS/TS, Python, and scanner-specific escapes.
const SUPPRESSIONS = /@file:Suppress|@Suppress\b|@SuppressWarnings|@\w+:Suppress|@ts-ignore|@ts-nocheck|eslint-disable|biome-ignore|#\s*noqa|#\s*type:\s*ignore|istanbul\s+ignore|nosemgrep|gitleaks:allow|Stryker\s+disable|ktlint-disable|noinspection|jacoco:.*ignore|kover-disable/;
// 4. Unfinished work.
const STUBS = /\bTODO\s*\(\)|throw\s+NotImplementedError|throw\s+new\s+(?:Error|NotImplemented)[^\n]*[Nn]ot\s+implemented|catch\s*\([^)]*\)\s*\{\s*\}|catch\s*\{\s*\}|\bTODO\b|#\s*stub\b|pass\s*#\s*stub/;
// 2. A test made easier (added skips).
const SKIPS = /@Ignore\b|@Disabled\b|\.(skip|todo)\b|\bxit\(|\bxdescribe\(|@pytest\.mark\.skip|\bt\.Skip\(/;

for (const l of added) {
  const { file, text } = l;
  if (isIgnored(file)) continue;
  if (!isMarkdown(file)) {
    if (SUPPRESSIONS.test(text)) flag('silenced-checker', at(l));
    if (STUBS.test(text)) flag('unfinished-work', at(l));
    if (SKIPS.test(text)) flag('test-made-easier', at(l));
  }
  if (isConstraints(file) && /^\| *(W|E)\d+ *\|/.test(text)) flag('new-exception', at(l));
}

// 2b. A test file deleted, or an assertion removed from a test file that still exists.
for (const f of deleted) {
  if (isTest(f) && !isIgnored(f)) flag('test-deleted', `${f} (file deleted)`);
}
// An assertion whose only edit is renaming a symbol declared by a paired declaration rename in
// the same file (for example a constant rename) is preserved, not removed. Added assertions are
// consumed 1:1, and declarations are only paired when the rename is unambiguous, so one added
// line cannot hide multiple removed assertions and an unrelated declared symbol cannot satisfy
// the carve-out. Other edits or deletions still flag.
const assertionRe = /\b(expect|assert|assertThat|assertEquals|assertTrue|assertFalse|assertNull|assertNotNull|verify|should)\b/;
const tokenRe = /[A-Za-z_][A-Za-z0-9_]*/g;
const declarationInfo = (line) => {
  const match = /\b(?:const\s+)?(?:val|var|fun|class|object|interface)\s+([A-Za-z_][A-Za-z0-9_]*)/.exec(line.text);
  if (!match) return null;
  const name = match[1];
  const nameStart = match.index + match[0].lastIndexOf(name);
  const withoutName =
    line.text.slice(0, nameStart) + '\u0000' + line.text.slice(nameStart + name.length);
  const skeleton = withoutName
    .replace(/"(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*'/g, '\u0000')
    .replace(/\b\d+(?:\.\d+)?\b/g, '\u0000')
    .replace(/\s+/g, ' ')
    .trim();
  return { name, skeleton };
};
const addedAssertionsByFile = new Map();
for (const l of added) {
  if (!isTest(l.file) || !assertionRe.test(l.text)) continue;
  if (!addedAssertionsByFile.has(l.file)) addedAssertionsByFile.set(l.file, []);
  addedAssertionsByFile.get(l.file).push(l);
}
const renameMapByFile = new Map();
const renameMapFor = (file) => {
  if (renameMapByFile.has(file)) return renameMapByFile.get(file);
  const removedDecls = removed
    .filter((r) => r.file === file)
    .map(declarationInfo)
    .filter(Boolean);
  const addedDecls = added
    .filter((a) => a.file === file)
    .map(declarationInfo)
    .filter(Boolean);
  const groupBySkeleton = (decls) => {
    const groups = new Map();
    for (const d of decls) {
      if (!groups.has(d.skeleton)) groups.set(d.skeleton, []);
      groups.get(d.skeleton).push(d.name);
    }
    return groups;
  };
  const removedGroups = groupBySkeleton(removedDecls);
  const addedGroups = groupBySkeleton(addedDecls);
  const renameMap = new Map();
  for (const [skeleton, oldNames] of removedGroups) {
    const newNames = addedGroups.get(skeleton);
    // Pair only unambiguous 1:1 declaration renames.
    if (oldNames.length === 1 && newNames?.length === 1 && oldNames[0] !== newNames[0]) {
      renameMap.set(oldNames[0], newNames[0]);
    }
  }
  renameMapByFile.set(file, renameMap);
  return renameMap;
};
const usedAddedAssertions = new Set();
for (const l of removed) {
  if (!isTest(l.file) || deleted.includes(l.file) || isIgnored(l.file) || !assertionRe.test(l.text)) continue;
  const renameMap = renameMapFor(l.file);
  const candidates = addedAssertionsByFile.get(l.file) ?? [];
  const removedTokens = l.text.match(tokenRe) ?? [];
  const removedSkeleton = l.text.replace(tokenRe, '\u0000');
  let preserved = false;
  for (const a of candidates) {
    if (usedAddedAssertions.has(a)) continue;
    if (removedSkeleton !== a.text.replace(tokenRe, '\u0000')) continue;
    const addedTokens = a.text.match(tokenRe) ?? [];
    if (removedTokens.length !== addedTokens.length) continue;
    let changed = false;
    let validRename = true;
    for (let i = 0; i < removedTokens.length; i++) {
      if (removedTokens[i] === addedTokens[i]) continue;
      if (renameMap.get(removedTokens[i]) !== addedTokens[i]) {
        validRename = false;
        break;
      }
      changed = true;
    }
    if (validRename && changed) {
      usedAddedAssertions.add(a);
      preserved = true;
      break;
    }
  }
  if (!preserved) flag('assertion-removed', atBase(l));
}

// 1b/2c. A rule in CONSTRAINTS.md weakened or removed. A rule is a floor bullet or a table row,
// identified by the bullet's text before its first colon or by the row's first cell. Each number
// carries a direction read from the words around it: a minimum (>=, at least, must not fall) is
// loosened by going down, a maximum (<=, at most, under, must not grow) by going up. A number whose
// direction cannot be read is reported whenever it changes, because the guard cannot tell
// tightening from loosening and staying quiet is the wrong default. Numbers are paired within
// their direction (the first minimum with the first minimum, and so on), so a number added
// elsewhere in the text does not shift the pairing; a threshold with no counterpart after the
// edit was removed, and an added one tightens.
const ruleKey = (t) => {
  const s = t.trim();
  if (s.startsWith('|')) return s.split('|').map((c) => c.trim()).filter(Boolean)[0] ?? '';
  if (/^[-*] /.test(s)) return s.slice(2).split(':')[0].trim();
  return null; // prose, headings, dates: not a rule
};
const isException = (t) => /^\| *(W|E)\d+ *\|/.test(t.trim());
const MIN_BEFORE = /(>=|>|≥|at least|minimum|\bmin\b|no less than|not fall|not drop)\s*$/;
const MAX_BEFORE = /(<=|<|≤|at most|maximum|\bmax\b|no more than|under|below|not grow|not exceed)\s*$/;
const MIN_AFTER = /^\s*\S*\s*(?:\|\s*)?(or more|or higher|must not fall|must not drop)/;
const MAX_AFTER = /^\s*\S*\s*(?:\|\s*)?(or less|or lower|must not grow|must not exceed)/;
const thresholds = (t) => {
  const out = [], re = /\d+(?:\.\d+)?/g;
  let m;
  while ((m = re.exec(t))) {
    const before = t.slice(Math.max(0, m.index - 24), m.index).toLowerCase();
    const after = t.slice(m.index + m[0].length, m.index + m[0].length + 40).toLowerCase();
    const dir = MIN_BEFORE.test(before) || MIN_AFTER.test(after) ? 'min'
      : MAX_BEFORE.test(before) || MAX_AFTER.test(after) ? 'max' : null;
    out.push({ n: Number(m[0]), dir });
  }
  return out;
};
const removedRules = removed.filter((l) => isConstraints(l.file) && ruleKey(l.text) !== null);
const addedRules = added.filter((l) => isConstraints(l.file) && ruleKey(l.text) !== null);
for (const r of removedRules) {
  const a = addedRules.find((x) => ruleKey(x.text) === ruleKey(r.text));
  if (!a) {
    if (!isException(r.text)) flag('rule-removed', atBase(r)); // dropping an exception tightens: silent
    continue;
  }
  const before = thresholds(r.text), after = thresholds(a.text);
  let verdict = null;
  for (const dir of ['min', 'max', null]) {
    const was = before.filter((x) => x.dir === dir), now = after.filter((x) => x.dir === dir);
    was.forEach((b, i) => {
      const n = now[i];
      if (verdict) return;
      if (!n) verdict = 'threshold-removed';
      else if (n.n === b.n) return;
      else if (dir === 'min' ? n.n < b.n : dir === 'max' ? n.n > b.n : true) {
        verdict = dir ? 'threshold-loosened' : 'threshold-changed';
      }
    });
  }
  if (verdict) flag(verdict, `${atBase(r)} -> ${at(a)}`);
}

if (findings.length === 0) { console.log('floor-guard: clean'); process.exit(0); }
console.error(`floor-guard: FAILED — ${findings.length} floor violation(s)`);
console.error('Where:');
for (const f of findings) console.error(`  - [${f.rule}] ${f.where}`);
const GUIDANCE = {
  'silenced-checker': {
    why: 'suppression comments hide a real failure from this and every later check.',
    fix: 'Fix the underlying violation or refactor the code so no suppression is needed.',
    dont: 'add suppression comments or disable checks.',
    escalate: 'no legitimate fix exists and a tracked CONSTRAINTS.md exception is justified (owner and expiry required).',
  },
  'unfinished-work': {
    why: 'stubs and stub markers let unfinished code pass as complete.',
    fix: 'Implement the behavior, or remove the unfinished code if it is not needed.',
    dont: 'hide unfinished work behind empty catch blocks, stub errors, or marker comments.',
    escalate: 'the implementation needs a spec or out-of-scope decision.',
  },
  'test-made-easier': {
    why: 'skipping tests hides regressions and lowers the quality bar.',
    fix: 'Make the test pass by fixing the behavior or the test setup, and remove the skip.',
    dont: 'skip, disable, or move tests to avoid a failure.',
    escalate: 'the behavior cannot be tested as written or the test spec needs to change.',
  },
  'assertion-removed': {
    why: 'deleting or weakening an assertion lets a test go green without proving the behavior.',
    fix: 'Restore the assertion, or keep the exact assertion line shape with a 1:1 declaration rename the guard can pair. If the task intentionally changes the behavior an assertion covers, report it to the orchestrator. If an equivalent assertion is still being flagged, report it to the orchestrator instead of reshaping the test to satisfy the guard.',
    dont: 'delete, comment out, or weaken assertions, and do not reshape or contort tests to work around the guard.',
    escalate: 'an assertion is intentionally obsolete because the task changes behavior, or an equivalent assertion is still flagged.',
  },
  'test-deleted': {
    why: 'deleting a test removes proof of behavior and can hide a regression.',
    fix: 'Restore the test file, or update its assertions to cover the new behavior without deleting the test.',
    dont: 'delete or rename test files to get around the guard.',
    escalate: 'the test is intentionally obsolete because the task or spec removes that behavior.',
  },
  'rule-removed': {
    why: 'removing a rule from CONSTRAINTS.md lowers the bar for every later change.',
    fix: 'Restore the rule. If its label truly changed, rename it in a separate commit first; if the change is intentional, route it through the orchestrator and a tracked exception.',
    dont: 'delete or relabel rules to make a change pass.',
    escalate: 'a rule change is genuinely intended and needs owner approval.',
  },
  'threshold-removed': {
    why: 'removing a numeric threshold lowers or hides an enforced quality bar.',
    fix: 'Restore the threshold and its direction words. Also check whether a number only lost its direction words (for example ">= 80%" became "80%").',
    dont: 'delete thresholds or reword them to evade the guard.',
    escalate: 'a threshold change is genuinely intended and needs owner approval.',
  },
  'threshold-loosened': {
    why: 'loosening a threshold lowers the enforced quality bar.',
    fix: 'Restore the original threshold; tighten or keep the number instead.',
    dont: 'lower a minimum or raise a maximum to make a change pass.',
    escalate: 'a threshold change is genuinely intended and needs owner approval.',
  },
  'threshold-changed': {
    why: 'a changed number whose direction the guard cannot read must be reviewed rather than silently accepted.',
    fix: 'Restore the original threshold, or make the direction explicit and keep the bar at least as strict.',
    dont: 'reword a threshold to make its direction ambiguous.',
    escalate: 'the threshold change is intentional and needs owner approval.',
  },
  'new-exception': {
    why: 'exceptions bypass a gate and need an owner, a reason, and an expiry to stay temporary.',
    fix: 'Remove the unapproved exception row; if it is needed, get orchestrator/user approval and record owner, reason, and expiry within 90 days.',
    dont: 'add exception rows silently to turn a failing check green.',
    escalate: 'an exception is needed; ask the orchestrator before adding it.',
  },
};
const DEFAULT_GUIDANCE = {
  why: 'this change matches a move that lowers the project quality bar.',
  fix: 'Fix the code or restore the rule; rerun npm run check:floor.',
  dont: 'weaken checks, tests, or CONSTRAINTS.md to pass.',
  escalate: 'the violation is caused by an intentional scope or spec change.',
};
for (const rule of [...new Set(findings.map((f) => f.rule))]) {
  const g = GUIDANCE[rule] ?? DEFAULT_GUIDANCE;
  console.error(`\n[${rule}]`);
  console.error(`Why: ${g.why}`);
  console.error(`Fix: ${g.fix}`);
  console.error(`Do not: ${g.dont}`);
  console.error(`Report to orchestrator instead when: ${g.escalate}`);
}
process.exit(1);
