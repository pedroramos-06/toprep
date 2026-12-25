#!/usr/bin/env node
// Changed-line coverage + domain/sync branch coverage gate.
// Reads a JaCoCo XML or lcov report already produced by the test run (never runs tests twice).
// Usage: node scripts/check-coverage.mjs [--base <ref>] [--report <path>]
// Exit 0: passed/deferred/warning window; 1: below threshold; 2: missing/unreadable report or git failure.
import { execFileSync } from 'node:child_process';
import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import { join } from 'node:path';

const arg = (name) => {
  const i = process.argv.indexOf(name);
  return i > -1 ? process.argv[i + 1] : null;
};
const git = (args, { diffExit = false } = {}) => {
  try { return execFileSync('git', args, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] }); }
  catch (e) { return diffExit && e.status === 1 && typeof e.stdout === 'string' ? e.stdout : null; }
};
const top = git(['rev-parse', '--show-toplevel'])?.trim();
if (!top) {
  console.error('check-coverage: FAILED — not inside a git work tree');
  console.error('Where: current working directory');
  console.error('Why: changed-line and branch coverage are measured against the git diff, so the check fails closed without repository context.');
  console.error('Fix: run the check from inside the TopRep git work tree.');
  console.error('Do not: bypass the check or fake coverage data.');
  console.error('Report to orchestrator instead when: the work tree is missing or the environment is misconfigured.');
  process.exit(2);
}
process.chdir(top);

const walkSources = (dir) => {
  if (!existsSync(dir)) return 0;
  let count = 0;
  for (const entry of readdirSync(dir)) {
    if (entry === 'build' || entry === '.gradle') continue;
    const p = join(dir, entry);
    let st;
    try { st = statSync(p); } catch { continue; }
    if (st.isDirectory()) count += walkSources(p);
    else if (/\.(kt|java)$/.test(entry)) count += 1;
  }
  return count;
};
const sourceCount = walkSources('app') + walkSources('domain');
if (sourceCount === 0) {
  console.log('check-coverage: no Kotlin/Java sources yet — coverage deferred until scaffold');
  process.exit(0);
}

const refExists = (ref) => git(['rev-parse', '--verify', '--quiet', ref]) !== null;
const base = arg('--base') ?? (refExists('origin/main') ? 'origin/main' : refExists('main') ? 'main' : refExists('master') ? 'master' : null);
if (!base) {
  console.error('check-coverage: FAILED — no base ref found');
  console.error('Where: git refs (tried origin/main, main, master)');
  console.error('Why: changed-line and branch coverage are diff-scoped, so the check needs a base branch to compare against.');
  console.error('Fix: fetch the base branch or pass --base <ref> pointing at the branch you are changing from.');
  console.error('Do not: create a fake branch or bypass the check.');
  console.error('Report to orchestrator instead when: the clone is shallow or the base branch is missing unexpectedly.');
  process.exit(2);
}
const mergeBase = git(['merge-base', base, 'HEAD'])?.trim();
if (!mergeBase) {
  console.error(`check-coverage: FAILED — no merge base against ${base}`);
  console.error(`Where: merge-base(${base}, HEAD)`);
  console.error('Why: changed-line and branch coverage cannot be computed reliably without the common ancestor.');
  console.error('Fix: fetch the base branch and retry, or pass the correct --base <ref>.');
  console.error('Do not: invent a base ref or skip the gate.');
  console.error('Report to orchestrator instead when: history is shallow or the branches have no common ancestor.');
  process.exit(2);
}

const tracked = git(['diff', '--unified=0', mergeBase, '--']);
const untrackedFiles = git(['ls-files', '--others', '--exclude-standard']);
if (tracked === null || untrackedFiles === null) {
  console.error('check-coverage: FAILED — could not diff the branch');
  console.error(`Where: git diff against ${mergeBase}`);
  console.error('Why: the coverage gate must see every changed and untracked file; it fails closed when the diff cannot be read.');
  console.error('Fix: check git status and repository permissions, then rerun the check.');
  console.error('Do not: hand-edit the coverage report or bypass the gate.');
  console.error('Report to orchestrator instead when: git state or repository metadata is broken.');
  process.exit(2);
}
const untracked = untrackedFiles.split('\n').filter(Boolean).map((f) => {
  const d = git(['diff', '--no-index', '--unified=0', '/dev/null', f], { diffExit: true });
  if (d === null) {
    console.error('check-coverage: FAILED — could not diff an untracked file');
    console.error(`Where: ${f}`);
    console.error('Why: untracked files count toward changed-line coverage, so the check must be able to read them.');
    console.error('Fix: fix the file path/permissions or remove the unreadable untracked file, then rerun.');
    console.error('Do not: ignore the file or fake coverage data.');
    console.error('Report to orchestrator instead when: the untracked file state is unexpected.');
    process.exit(2);
  }
  return d;
}).join('\n');
const diff = tracked + '\n' + untracked;

const pathOf = (s) => s.replace(/^[ab]\//, '').replace(/\t$/, '');
const changed = new Map(); // file -> [{ line, text }]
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
    }
  }
  else if (line.startsWith('+')) {
    if (!changed.has(file)) changed.set(file, []);
    changed.get(file).push({ line: newLine++, text: line.slice(1) });
  } else if (line.startsWith('-')) oldLine++;
  else if (line.startsWith(' ')) { oldLine++; newLine++; }
}

const findReport = () => {
  const explicit = arg('--report') ?? process.env.COVERAGE_REPORT;
  if (explicit) return existsSync(explicit) ? explicit : null;
  const candidates = [
    'build/reports/jacoco/test/jacocoTestReport.xml',
    'app/build/reports/jacoco/test/jacocoTestReport.xml',
    'domain/build/reports/jacoco/test/jacocoTestReport.xml',
    'coverage/lcov.info',
    'build/reports/kover/report.xml',
    'build/reports/kover/report.lcov',
  ];
  for (const c of candidates) if (existsSync(c)) return c;
  const isReport = (name) => /^(jacocoTestReport\.xml|report\.xml|lcov\.info|report\.lcov)$/.test(name);
  let found = null;
  const scanReports = (dir) => {
    if (found || !existsSync(dir)) return;
    for (const entry of readdirSync(dir)) {
      if (found) return;
      const p = join(dir, entry);
      let st;
      try { st = statSync(p); } catch { continue; }
      if (st.isDirectory()) scanReports(p);
      else if (isReport(entry)) found = p;
    }
  };
  const scanTree = (dir) => {
    if (found || !existsSync(dir)) return;
    for (const entry of readdirSync(dir)) {
      if (found) return;
      if (entry === '.git' || entry === 'node_modules' || entry === '.gradle') continue;
      const p = join(dir, entry);
      let st;
      try { st = statSync(p); } catch { continue; }
      if (!st.isDirectory()) continue;
      if (entry === 'build') {
        const reports = join(p, 'reports');
        if (existsSync(reports)) scanReports(reports);
      } else {
        scanTree(p);
      }
    }
  };
  scanTree('.');
  return found;
};

const reportPath = findReport();
if (!reportPath) {
  console.error('check-coverage: FAILED — no coverage report found');
  console.error('Where: standard JaCoCo/Kover/lcov report paths (or --report / COVERAGE_REPORT if provided)');
  console.error('Why: changed-line and branch coverage cannot pass without measured coverage data; missing reports fail closed.');
  console.error('Fix: configure JaCoCo/Kover to emit XML or lcov during the test task, run the tests first, then rerun check:coverage.');
  console.error('Do not: hand-write or fake a report, or point the check at a stale report.');
  console.error('Report to orchestrator instead when: the test task does not emit a report or report generation is broken.');
  process.exit(2);
}

const coverage = new Map(); // key -> Map(line -> covered)
const branchCoverage = new Map(); // key -> Map(line -> { covered, missed })
const sync = { covered: 0, missed: 0 };
const content = readFileSync(reportPath, 'utf8');

if (reportPath.endsWith('.xml')) {
  const pkgRe = /<package\s+name="([^"]*)"[^>]*>([\s\S]*?)<\/package>/g;
  const sourcefileRe = /<sourcefile\s+name="([^"]+)"(?:\/>|>([\s\S]*?)<\/sourcefile>)/g;
  const lineRe = /<line\s+nr="(\d+)"\s+mi="(\d+)"\s+ci="(\d+)"(?:\s+mb="(\d+)"\s+cb="(\d+)")?/g;
  let pm;
  while ((pm = pkgRe.exec(content))) {
    const pkgPath = pm[1].replaceAll('.', '/');
    sourcefileRe.lastIndex = 0;
    let sm;
    while ((sm = sourcefileRe.exec(pm[2]))) {
      const key = `${pkgPath}/${sm[1]}`.replace(/^\/+/, '');
      const lines = new Map();
      const fileBranches = new Map();
      lineRe.lastIndex = 0;
      let lm;
      while ((lm = lineRe.exec(sm[2] ?? ''))) {
        const nr = Number(lm[1]);
        const ci = Number(lm[3]);
        lines.set(nr, ci > 0);
        if (lm[4] !== undefined) {
          const missed = Number(lm[4]);
          const covered = Number(lm[5] ?? 0);
          fileBranches.set(nr, { missed, covered });
          if (/(?:^|\/)domain\/sync\//.test(key)) {
            sync.missed += missed;
            sync.covered += covered;
          }
        }
      }
      coverage.set(key, lines);
      if (fileBranches.size > 0) branchCoverage.set(key, fileBranches);
    }
  }
} else {
  let currentKey = null, current = null;
  for (const line of content.split('\n')) {
    if (line.startsWith('SF:')) {
      currentKey = line.slice(3).trim().replace(/^\.\//, '');
      current = new Map();
      coverage.set(currentKey, current);
    } else if (line.startsWith('DA:') && current) {
      const [nr, hits] = line.slice(3).split(',').map(Number);
      current.set(nr, hits > 0);
    } else if (line.startsWith('BRDA:') && current && currentKey) {
      const parts = line.slice(5).trim().split(',');
      const nr = Number(parts[0]);
      const taken = parts[3];
      const fileBranches = branchCoverage.get(currentKey) ?? new Map();
      const branch = fileBranches.get(nr) ?? { missed: 0, covered: 0 };
      if (taken !== '-' && Number(taken) > 0) branch.covered++; else branch.missed++;
      fileBranches.set(nr, branch);
      branchCoverage.set(currentKey, fileBranches);
      if (/(?:^|\/)domain\/sync\//.test(currentKey)) {
        if (taken !== '-' && Number(taken) > 0) sync.covered++; else sync.missed++;
      }
    } else if (line === 'end_of_record') {
      currentKey = null;
      current = null;
    }
  }
}

const shouldCountLine = (text) => {
  const t = text.trim();
  if (!t) return false;
  if (/^(\/\/|\/\*|\*|package\s|import\s)/.test(t)) return false;
  return true;
};

const findReportKey = (map, repoPath) => {
  const norm = repoPath.replaceAll('\\', '/');
  if (map.has(norm)) return norm;
  const normalizedForMatch = norm.replace(/^.*?src\/(?:main|test|androidTest)\/(?:kotlin|java)\//, '');
  return [...map.keys()].find((k) => norm.endsWith('/' + k) || k.endsWith('/' + normalizedForMatch)) ?? null;
};
const lookup = (repoPath) => {
  const key = findReportKey(coverage, repoPath);
  return key ? coverage.get(key) : null;
};
const lookupBranches = (repoPath) => {
  const key = findReportKey(branchCoverage, repoPath);
  return key ? branchCoverage.get(key) : null;
};

let totalLines = 0, coveredLines = 0;
const dataBranches = { covered: 0, missed: 0 };
const dataBranchPath = /(?:^|\/)app\/src\/main\/.*\/app\/toprep\/data\/(?:local|remote|sync)\/.*\.(kt|java)$/;
for (const [f, lines] of changed) {
  if (!/(?:^|\/)(?:app|domain)\/src\/main\/.*\.(kt|java)$/.test(f)) continue;
  const reportLines = lookup(f);
  const added = lines.filter((l) => shouldCountLine(l.text));
  if (dataBranchPath.test(f)) {
    const fileBranches = lookupBranches(f);
    if (fileBranches) {
      for (const l of added) {
        const branch = fileBranches.get(l.line);
        if (branch) {
          dataBranches.covered += branch.covered;
          dataBranches.missed += branch.missed;
        }
      }
    } else if (lookup(f) === null && added.length > 0) {
      // Fail closed: a changed data file missing from the report has no measured coverage.
      dataBranches.missed += added.length;
    }
  }
  if (!reportLines) {
    totalLines += added.length;
    continue;
  }
  for (const l of added) {
    if (reportLines.has(l.line)) {
      totalLines++;
      if (reportLines.get(l.line)) coveredLines++;
    }
  }
}

const changedPct = totalLines === 0 ? 100 : (coveredLines / totalLines) * 100;
const syncPct = (sync.covered + sync.missed) === 0 ? null : (sync.covered / (sync.covered + sync.missed)) * 100;
const dataBranchPct = (dataBranches.covered + dataBranches.missed) === 0
  ? null
  : (dataBranches.covered / (dataBranches.covered + dataBranches.missed)) * 100;

const warnWindowOpen = () => {
  if (Date.now() < Date.parse('2027-01-06T23:59:59Z')) return true;
  try {
    const first = execFileSync('git', ['log', '--reverse', '--format=%ct', '--', 'app', 'domain'], {
      encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'],
    }).split('\n').filter(Boolean)[0];
    if (!first) return false;
    return (Date.now() / 1000 - Number(first)) < 14 * 24 * 60 * 60;
  } catch {
    return false;
  }
};

const blockingFailures = [];
const windowFailures = [];
if (totalLines > 0 && changedPct < 80) {
  windowFailures.push(`changed-line coverage ${changedPct.toFixed(1)}% < 80% (${coveredLines}/${totalLines})`);
}
if (syncPct !== null && syncPct < 95) {
  windowFailures.push(`domain/sync branch coverage ${syncPct.toFixed(1)}% < 95% (${sync.covered}/${sync.covered + sync.missed})`);
}
if (dataBranchPct !== null && dataBranchPct < 80) {
  blockingFailures.push(
    `changed-line branch coverage in data/{local,remote,sync} ${dataBranchPct.toFixed(1)}% < 80% (${dataBranches.covered}/${dataBranches.covered + dataBranches.missed})`,
  );
}

console.log(`check-coverage: changed lines ${changedPct.toFixed(1)}% (${coveredLines}/${totalLines})` +
  (syncPct === null ? '' : `, domain/sync branches ${syncPct.toFixed(1)}%`) +
  (dataBranchPct === null ? '' : `, data branches ${dataBranchPct.toFixed(1)}%`));

if (blockingFailures.length === 0 && windowFailures.length === 0) process.exit(0);
const failures = [...blockingFailures];
if (windowFailures.length > 0) {
  if (warnWindowOpen()) {
    for (const f of windowFailures) console.error(`check-coverage: warning (within activation window): ${f}`);
  } else {
    failures.push(...windowFailures);
  }
}
for (const f of failures) console.error(`check-coverage: FAIL: ${f}`);
if (failures.length > 0) {
  console.error('Where: coverage thresholds in CONSTRAINTS.md (see failing lines above)');
  console.error('Why: changed-line coverage >= 80% forces tests for new code, domain/sync branch coverage >= 95% protects the sync protocol, and data/{local,remote,sync} branch coverage >= 80% guards auth and sync failure paths.');
  console.error('Fix: add behavior tests that exercise the uncovered changed lines and branches, then rerun the test and coverage checks.');
  console.error('Do not: lower thresholds, exclude files, edit the coverage report, or add assertion-free tests.');
  console.error('Report to orchestrator instead when: untestable plumbing needs a tracked CONSTRAINTS.md exception, or the coverage report looks wrong.');
}
process.exit(failures.length > 0 ? 1 : 0);
