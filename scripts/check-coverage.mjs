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
if (!top) { console.error('check-coverage: not inside a git work tree'); process.exit(2); }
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
if (!base) { console.error('check-coverage: no base ref found; pass --base <ref>'); process.exit(2); }
const mergeBase = git(['merge-base', base, 'HEAD'])?.trim();
if (!mergeBase) { console.error('check-coverage: no merge base against ' + base); process.exit(2); }

const tracked = git(['diff', '--unified=0', mergeBase, '--']);
const untrackedFiles = git(['ls-files', '--others', '--exclude-standard']);
if (tracked === null || untrackedFiles === null) { console.error('check-coverage: could not diff branch'); process.exit(2); }
const untracked = untrackedFiles.split('\n').filter(Boolean).map((f) => {
  const d = git(['diff', '--no-index', '--unified=0', '/dev/null', f], { diffExit: true });
  if (d === null) { console.error('check-coverage: could not diff untracked file ' + f); process.exit(2); }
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
  console.error('check-coverage: no coverage report found; configure JaCoCo/Kover to emit XML or lcov during test');
  process.exit(2);
}

const coverage = new Map(); // key -> Map(line -> covered)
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
      lineRe.lastIndex = 0;
      let lm;
      while ((lm = lineRe.exec(sm[2] ?? ''))) {
        const nr = Number(lm[1]);
        const ci = Number(lm[3]);
        lines.set(nr, ci > 0);
        if (/(?:^|\/)domain\/sync\//.test(key)) {
          sync.missed += Number(lm[4] ?? 0);
          sync.covered += Number(lm[5] ?? 0);
        }
      }
      coverage.set(key, lines);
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
    } else if (line.startsWith('BRDA:') && currentKey && /(?:^|\/)domain\/sync\//.test(currentKey)) {
      const taken = line.slice(5).trim().split(',')[3];
      if (taken !== '-' && Number(taken) > 0) sync.covered++; else sync.missed++;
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

const reportFileKeys = [...coverage.keys()];
const lookup = (repoPath) => {
  const norm = repoPath.replaceAll('\\', '/');
  const exact = coverage.get(norm);
  if (exact) return exact;
  const match = reportFileKeys.find((k) => norm.endsWith('/' + k) || k.endsWith('/' + norm.replace(/^.*?src\/(?:main|test|androidTest)\/(?:kotlin|java)\//, '')));
  return match ? coverage.get(match) : null;
};

let totalLines = 0, coveredLines = 0;
for (const [f, lines] of changed) {
  if (!/(?:^|\/)(?:app|domain)\/src\/main\/.*\.(kt|java)$/.test(f)) continue;
  const reportLines = lookup(f);
  const added = lines.filter((l) => shouldCountLine(l.text));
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

const failures = [];
if (totalLines > 0 && changedPct < 80) failures.push(`changed-line coverage ${changedPct.toFixed(1)}% < 80% (${coveredLines}/${totalLines})`);
if (syncPct !== null && syncPct < 95) failures.push(`domain/sync branch coverage ${syncPct.toFixed(1)}% < 95% (${sync.covered}/${sync.covered + sync.missed})`);

console.log(`check-coverage: changed lines ${changedPct.toFixed(1)}% (${coveredLines}/${totalLines})` +
  (syncPct === null ? '' : `, domain/sync branches ${syncPct.toFixed(1)}%`));

if (failures.length === 0) process.exit(0);
if (warnWindowOpen()) {
  for (const f of failures) console.error(`check-coverage: warning (within activation window): ${f}`);
  process.exit(0);
}
for (const f of failures) console.error(`check-coverage: FAIL: ${f}`);
process.exit(1);
