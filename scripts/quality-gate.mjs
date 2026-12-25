#!/usr/bin/env node
// Exit 0: below threshold; 1: blocking findings; 2: unusable report or invocation.
import { readFileSync } from 'node:fs';

const [tool, file, ...extra] = process.argv.slice(2);
if (!['semgrep', 'axe'].includes(tool) || !file || extra.length) {
  console.error('quality-gate: FAILED — invalid invocation');
  console.error(`Where: arguments ${JSON.stringify(process.argv.slice(2))}`);
  console.error('Why: the quality gate needs a supported tool name and a report file to evaluate findings.');
  console.error('Fix: run node scripts/quality-gate.mjs <semgrep|axe> <report.json>.');
  console.error('Do not: bypass the gate or fabricate a report.');
  console.error('Report to orchestrator instead when: the wrapper is invoked incorrectly by a package script or CI job.');
  process.exit(2);
}

try {
  const report = JSON.parse(readFileSync(file, 'utf8'));
  let levels;
  let allowed;
  let blocking;
  let blockingDetails = [];
  if (tool === 'semgrep') {
    if (!Array.isArray(report?.results) || !Array.isArray(report.errors)
        || report.errors.length || !Array.isArray(report.paths?.scanned)
        || !report.paths.scanned.length) {
      throw new Error('Incomplete scan');
    }
    levels = report.results.map(finding => finding?.extra?.severity);
    allowed = ['INFO', 'WARNING', 'ERROR', 'LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];
    blocking = ['ERROR', 'HIGH', 'CRITICAL'];
    blockingDetails = report.results
      .filter(finding => blocking.includes(finding?.extra?.severity))
      .map(finding => `${finding?.path ?? 'unknown'}:${finding?.start?.line ?? '?'} ${finding?.check_id ?? 'unknown rule'} (${finding?.extra?.severity})`);
  } else {
    // A browser error page can otherwise look like a successful accessibility scan.
    if (!Array.isArray(report) || !report.length
        || report.some(page => !Array.isArray(page?.violations)
          || typeof page.url !== 'string' || !['http:', 'https:'].includes(new URL(page.url).protocol))) {
      throw new Error('Incomplete scan');
    }
    levels = report.flatMap(page => page.violations.map(finding => finding?.impact));
    allowed = ['minor', 'moderate', 'serious', 'critical'];
    blocking = ['serious', 'critical'];
    blockingDetails = report.flatMap(page => page.violations
      .filter(violation => blocking.includes(violation?.impact))
      .map(violation => `${page.url}: ${violation?.id ?? 'unknown rule'} (${violation?.impact})${Array.isArray(violation?.nodes) ? ` — ${violation.nodes.length} node(s)` : ''}`));
  }
  if (levels.some(level => !allowed.includes(level))) {
    throw new Error('Unknown severity');
  }
  const count = levels.filter(level => blocking.includes(level)).length;
  console.log(`${tool}: ${levels.length} findings, ${count} blocking`);
  if (count) {
    console.error(`quality-gate: FAILED — ${count} blocking ${tool} finding(s)`);
    console.error('Where:');
    for (const detail of blockingDetails) console.error(`  - ${detail}`);
    console.error('Why: high/critical security findings and serious/critical accessibility violations are actionable and block review/CI; scanner errors also fail closed.');
    console.error('Fix: fix each listed finding in code/config and rerun the scanner and npm run check:full.');
    console.error('Do not: suppress findings, disable rules, or edit the scanner report to make the gate pass.');
    console.error('Report to orchestrator instead when: a finding is a false positive that needs an approved exception, or the scanner itself errors.');
  }
  process.exitCode = count ? 1 : 0;
} catch {
  console.error(`quality-gate: FAILED — unreadable, incomplete, or unsupported ${tool} report`);
  console.error(`Where: ${file}`);
  console.error('Why: the gate fails closed when the scanner report is missing, truncated, empty, or has an unknown severity.');
  console.error('Fix: rerun the scanner, make sure its output went to the report path, and inspect the scanner output above.');
  console.error('Do not: fabricate a report, bypass the gate, or suppress scanner errors.');
  console.error('Report to orchestrator instead when: the scanner cannot produce a valid report or the tool/report format changed.');
  process.exitCode = 2;
}
