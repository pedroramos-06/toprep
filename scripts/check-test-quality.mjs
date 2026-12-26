#!/usr/bin/env node
// Flags tautological test assertions: self-equality and .toString() checks on local constants.
// Usage: node scripts/check-test-quality.mjs [--root <dir>]
import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import { join, relative, resolve } from 'node:path';

const arg = (name) => {
  const i = process.argv.indexOf(name);
  return i > -1 ? process.argv[i + 1] : null;
};
const root = resolve(arg('--root') ?? process.cwd());

const walkKotlin = (dir, out) => {
  if (!existsSync(dir)) return;
  for (const entry of readdirSync(dir)) {
    if (entry === 'build' || entry === '.gradle') continue;
    const p = join(dir, entry);
    let st;
    try {
      st = statSync(p);
    } catch {
      continue;
    }
    if (st.isDirectory()) walkKotlin(p, out);
    else if (/\.kt$/.test(entry)) out.push(p);
  }
};

const files = [];
for (const rel of [
  ['app', 'src', 'test'],
  ['app', 'src', 'androidTest'],
  ['domain', 'src', 'test'],
]) {
  walkKotlin(join(root, ...rel), files);
}

const normalizeExpr = (text) => text.replace(/\s+/g, '');
const findMatchingParen = (text, openIndex) => {
  let depth = 0;
  for (let i = openIndex; i < text.length; i++) {
    if (text[i] === '(') depth++;
    else if (text[i] === ')') {
      depth--;
      if (depth === 0) return i;
    }
  }
  return -1;
};
const splitTopLevelArgs = (text) => {
  const args = [];
  let depth = 0;
  let start = 0;
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (c === '(' || c === '[' || c === '{') depth++;
    else if (c === ')' || c === ']' || c === '}') depth--;
    else if (c === ',' && depth === 0) {
      args.push(text.slice(start, i).trim());
      start = i + 1;
    }
  }
  args.push(text.slice(start).trim());
  return args;
};

const constantDeclarationRe = /^\s*val\s+([A-Za-z_][A-Za-z0-9_]*)\s*=\s*([A-Z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)\s*$/;
const identifierAssignRe = /^\s*val\s+([A-Za-z_][A-Za-z0-9_]*)\s*=\s*([A-Za-z_][A-Za-z0-9_]*)\s*$/;
const inlineConstantToStringRe = /\b[A-Z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+\.toString\(\)/;
const isSimpleReference = (text) =>
  /^[A-Za-z_][A-Za-z0-9_]*(?:\.[A-Za-z_][A-Za-z0-9_]*)*$/.test(normalizeExpr(text));
const blockStartRe =
  /^\s*(?:(?:private|internal|protected|public|override|suspend|data|sealed|enum)\s+)*(?:class|object|interface|fun)\b/;
const isSelfComparison = (actual, expected) =>
  normalizeExpr(actual) !== '' &&
  isSimpleReference(actual) &&
  normalizeExpr(actual) === normalizeExpr(expected);

const failures = [];
for (const file of files.sort()) {
  const relPath = relative(root, file).replaceAll('\\', '/');
  const lines = readFileSync(file, 'utf8').split('\n');

  // Split into declaration blocks so local names are scoped to their function/class.
  const blocks = [];
  let block = { lines: [], startLine: 1 };
  for (let index = 0; index < lines.length; index++) {
    if (blockStartRe.test(lines[index]) && block.lines.length > 0) {
      blocks.push(block);
      block = { lines: [], startLine: index + 1 };
    }
    block.lines.push(lines[index]);
  }
  if (block.lines.length > 0) blocks.push(block);

  for (const current of blocks) {
    const constantLocals = new Set();
    for (const line of current.lines) {
      const match = constantDeclarationRe.exec(line);
      if (match) constantLocals.add(match[1]);
    }
    let changed = true;
    while (changed) {
      changed = false;
      for (const line of current.lines) {
        const match = identifierAssignRe.exec(line);
        if (match && constantLocals.has(match[2]) && !constantLocals.has(match[1])) {
          constantLocals.add(match[1]);
          changed = true;
        }
      }
    }

    for (let offset = 0; offset < current.lines.length; offset++) {
      const line = current.lines[offset];
      const trimmed = line.trim();
      const location = `${relPath}:${current.startLine + offset}`;

      const assertThatCall = /\bassertThat\s*\(/.exec(line);
      if (assertThatCall) {
        const open = line.indexOf('(', assertThatCall.index);
        const close = findMatchingParen(line, open);
        if (close !== -1) {
          const actual = line.slice(open + 1, close);
          const rest = line.slice(close + 1);
          const matcher = /^\s*\.(isEqualTo|isSameInstanceAs)\s*\(/.exec(rest);
          if (matcher) {
            const matcherOpen = rest.indexOf('(', matcher.index);
            const matcherClose = findMatchingParen(rest, matcherOpen);
            if (matcherClose !== -1) {
              const expected = rest.slice(matcherOpen + 1, matcherClose);
              if (isSelfComparison(actual, expected)) {
                failures.push(`${location}: self-comparison assertion (${matcher[1]})`);
              }
            }
          }
        }
      }

      for (const call of [
        { re: /\bassertEquals\s*\(/, name: 'assertEquals' },
        { re: /\bassertSame\s*\(/, name: 'assertSame' },
      ]) {
        const match = call.re.exec(line);
        if (!match) continue;
        const open = line.indexOf('(', match.index);
        const close = findMatchingParen(line, open);
        if (close === -1) continue;
        const args = splitTopLevelArgs(line.slice(open + 1, close));
        if (args.length >= 2 && isSelfComparison(args[0], args[1])) {
          failures.push(`${location}: self-comparison assertion (${call.name})`);
        }
      }

      if (/\bassert(?:That|Equals|True|False|WithMessage)?\b/.test(trimmed) && trimmed.includes('.toString()')) {
        const localToString = /\b([A-Za-z_][A-Za-z0-9_]*)\.toString\(\)/g;
        let localMatch;
        while ((localMatch = localToString.exec(line))) {
          if (constantLocals.has(localMatch[1])) {
            failures.push(
              `${location}: .toString() assertion on constant local ${localMatch[1]} (unobservable/tautological value)`,
            );
            break;
          }
        }
        if (inlineConstantToStringRe.test(line)) {
          failures.push(`${location}: .toString() assertion on inline constant value`);
        }
      }
    }
  }
}

// Failure-path tests that assert an output contains a UI string are vacuous when the script's
// timeout diagnostic echoes the wanted text: assert the diagnostic or a dump-derived signal instead.
const diagnosticLiteralRe =
  /(?:timed out|waiting for text:|waiting for any of:|could not |\bfailed\b|is missing or empty|\bempty\b|\bunexpected\b|usage:|token-like data found|\bunknown\b|\bnot found\b)/i;
for (const file of files.sort()) {
  const relPath = relative(root, file).replaceAll('\\', '/');
  const lines = readFileSync(file, 'utf8').split('\n');
  const testBlocks = [];
  let current = null;
  for (let index = 0; index < lines.length; index++) {
    if (/^\s*@Test\b/.test(lines[index])) {
      if (current) testBlocks.push(current);
      current = { startLine: index + 1, lines: [lines[index]] };
    } else if (current) {
      current.lines.push(lines[index]);
    }
  }
  if (current) testBlocks.push(current);

  for (const block of testBlocks) {
    const body = block.lines.join('\n');
    if (!/\.isNotEqualTo\(\s*0\s*\)/.test(body)) continue;
    for (let offset = 0; offset < block.lines.length; offset++) {
      const line = block.lines[offset];
      const assertionRe = /assertThat\(\s*([^)]*\.output)\s*\)\s*\.contains\(\s*"([^"]+)"\s*\)/g;
      let match;
      while ((match = assertionRe.exec(line))) {
        const literal = match[2];
        if (!diagnosticLiteralRe.test(literal)) {
          failures.push(
            `${relPath}:${block.startLine + offset}: failure test asserts output contains "${literal}", which timeout diagnostics echo regardless of UI state`,
          );
        }
      }
    }
  }
}

// SQL verification scripts: flag static PASS rows for post-transaction cleanup and NULL-unsafe
// select-into comparisons that silently pass when no row is returned.
const walkSql = (dir, out) => {
  if (!existsSync(dir)) return;
  for (const entry of readdirSync(dir)) {
    const p = join(dir, entry);
    let st;
    try {
      st = statSync(p);
    } catch {
      continue;
    }
    if (st.isDirectory()) walkSql(p, out);
    else if (/\.sql$/.test(entry)) out.push(p);
  }
};
const sqlFiles = [];
walkSql(join(root, 'docs', 'verification', 'sql'), sqlFiles);
for (const file of sqlFiles.sort()) {
  const relPath = relative(root, file).replaceAll('\\', '/');
  const text = readFileSync(file, 'utf8').replace(/--[^\n]*/g, '');
  const lines = text.split('\n');

  for (let index = 0; index < lines.length; index++) {
    if (!/\bselect\b[^;]*'PASS'/i.test(lines[index])) continue;
    let rollbackAfter = false;
    for (let j = index + 1; j < lines.length; j++) {
      if (/\brollback\s*;/i.test(lines[j])) {
        rollbackAfter = true;
        break;
      }
    }
    if (!rollbackAfter) continue;
    let queryBlock = '';
    for (let j = index; j < lines.length; j++) {
      queryBlock += `${lines[j]}\n`;
      if (/^\s*\)\s*as\b/i.test(lines[j]) || (j > index && /;\s*$/.test(lines[j]))) break;
    }
    const stringLiterals = [...queryBlock.matchAll(/'((?:[^']|'')*)'/g)].map((m) => m[1]);
    const claimed = stringLiterals.find((literal) =>
      /\b(transaction|rollback|rolled\s+back|cleanup)\b/i.test(literal),
    );
    if (claimed) {
      failures.push(
        `${relPath}:${index + 1}: static PASS result row claims post-transaction outcome "${claimed}" before rollback`,
      );
    }
  }

  const chunks = [];
  let chunkStart = 0;
  for (let index = 0; index < text.length; index++) {
    if (text[index] === ';') {
      chunks.push({ text: text.slice(chunkStart, index), offset: chunkStart });
      chunkStart = index + 1;
    }
  }
  if (chunkStart < text.length) chunks.push({ text: text.slice(chunkStart), offset: chunkStart });

  const pending = new Map();
  let lastSelectedVar = null;
  for (const chunk of chunks) {
    const selectMatch = /\bselect\b([\s\S]*?)\binto\s+([A-Za-z_][A-Za-z0-9_]*)/i.exec(chunk.text);
    if (
      selectMatch &&
      !/\b(?:count|sum|avg|min|max|array_agg|json_agg|string_agg|coalesce)\s*\(/i.test(selectMatch[1])
    ) {
      const varName = selectMatch[2];
      const line = text.slice(0, chunk.offset + selectMatch.index).split('\n').length;
      pending.set(varName, { line, guarded: false });
      lastSelectedVar = varName;
    }
    const ifRe = /\bif\b([\s\S]*?)\bthen\b/gi;
    let ifMatch;
    while ((ifMatch = ifRe.exec(chunk.text))) {
      const condition = ifMatch[1];
      if (/^\s*not\s+found\s*$/i.test(condition)) {
        if (lastSelectedVar && pending.has(lastSelectedVar)) {
          pending.get(lastSelectedVar).guarded = true;
        }
        continue;
      }
      for (const [varName, state] of pending) {
        if (state.guarded) continue;
        if (!new RegExp(`\\b${varName}\\b`).test(condition)) continue;
        if (/\bnot\s+found\b/i.test(condition) || /\bis\s+(?:not\s+)?distinct\s+from\b/i.test(condition)) {
          continue;
        }
        if (/(?:<>|!=|<=|>=|(?<![<>!])=(?!=)|(?<![<>])<(?![>=])|(?<![<>])>(?!=))/.test(condition)) {
          failures.push(
            `${relPath}:${state.line}: select-into result compared without not-found guard or is-distinct-from (NULL comparison passes silently)`,
          );
          state.guarded = true;
        }
      }
    }
  }
}

if (failures.length > 0) {
  console.error(`check-test-quality: FAILED — ${failures.length} test-quality issue(s)`);
  console.error('Where:');
  for (const failure of failures) console.error(`  - ${failure}`);
  console.error('Why: tautological or NULL-unsafe assertions always pass and give false confidence instead of proving behavior.');
  console.error('Fix: assert observable behavior — real return values, state changes, or outputs — guard select-into with not-found/is-distinct-from, and remove unasserted PASS rows.');
  console.error('Do not: delete or skip the test, swap in another tautology, or weaken the assertion just to make the check green.');
  console.error('Report to orchestrator instead when: the behavior cannot be observed without changing production API outside the task scope, or the expected behavior needs spec clarification.');
  process.exit(1);
}
console.log(`check-test-quality: scanned ${files.length} test files and ${sqlFiles.length} SQL verification scripts; no vacuous checks`);
