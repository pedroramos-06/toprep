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

const walkFiles = (dir, predicate, out) => {
  if (!existsSync(dir)) return;
  for (const entry of readdirSync(dir)) {
    if (entry === 'build' || entry === '.gradle' || entry === '.git' || entry === 'node_modules') continue;
    const p = join(dir, entry);
    let st;
    try {
      st = statSync(p);
    } catch {
      continue;
    }
    if (st.isDirectory()) walkFiles(p, predicate, out);
    else if (predicate(entry)) out.push(p);
  }
};

const skipKotlinNonCode = (text, index) => {
  if (text.startsWith('//', index)) {
    const end = text.indexOf('\n', index + 2);
    return end === -1 ? text.length : end;
  }
  if (text.startsWith('/*', index)) {
    const end = text.indexOf('*/', index + 2);
    return end === -1 ? text.length : end + 2;
  }
  if (text.startsWith('"""', index)) {
    const end = text.indexOf('"""', index + 3);
    return end === -1 ? text.length : end + 3;
  }
  const ch = text[index];
  if (ch === '"' || ch === "'") {
    let i = index + 1;
    while (i < text.length) {
      if (text[i] === '\\') {
        i += 2;
        continue;
      }
      if (text[i] === ch) return i + 1;
      i++;
    }
    return text.length;
  }
  return index;
};

const stripKotlinComments = (text) => {
  let out = '';
  for (let i = 0; i < text.length; i++) {
    if (text.startsWith('//', i)) {
      const end = text.indexOf('\n', i + 2);
      if (end === -1) break;
      out += '\n';
      i = end;
      continue;
    }
    if (text.startsWith('/*', i)) {
      const end = text.indexOf('*/', i + 2);
      const stop = end === -1 ? text.length : end + 2;
      out += text.slice(i, stop).replace(/[^\n]/g, ' ');
      i = stop - 1;
      continue;
    }
    if (text.startsWith('"""', i)) {
      const end = text.indexOf('"""', i + 3);
      const stop = end === -1 ? text.length : end + 3;
      out += text.slice(i, stop);
      i = stop - 1;
      continue;
    }
    const ch = text[i];
    if (ch === '"' || ch === "'") {
      let j = i + 1;
      while (j < text.length) {
        if (text[j] === '\\') {
          j += 2;
          continue;
        }
        if (text[j] === ch) {
          j++;
          break;
        }
        j++;
      }
      out += text.slice(i, j);
      i = j - 1;
      continue;
    }
    out += ch;
  }
  return out;
};

const findMatchingDelimiter = (text, openIndex, openChar, closeChar) => {
  let depth = 0;
  for (let i = openIndex; i < text.length; i++) {
    const skipped = skipKotlinNonCode(text, i);
    if (skipped !== i) {
      i = skipped - 1;
      continue;
    }
    if (text[i] === openChar) depth++;
    else if (text[i] === closeChar) {
      depth--;
      if (depth === 0) return i;
    }
  }
  return -1;
};

const testBlocksOf = (source) => {
  const lines = source.split('\n');
  const lineNumberAt = (position) => source.slice(0, position).split('\n').length;
  const lineStartOf = (lineIndex) => {
    let offset = 0;
    for (let i = 0; i < lineIndex; i++) offset += lines[i].length + 1;
    return offset;
  };
  const blocks = [];
  for (let index = 0; index < lines.length; index++) {
    const annotation = /^\s*@Test\b/.exec(lines[index]);
    if (!annotation) continue;
    const annotationEnd = lineStartOf(index) + annotation[0].length;
    const rest = source.slice(annotationEnd);
    const funMatch = /\bfun\b/.exec(rest);
    if (!funMatch) continue;
    const funPos = annotationEnd + funMatch.index;
    if (/^\s*@Test\b/m.test(source.slice(annotationEnd, funPos))) continue;
    let openParen = -1;
    for (let i = funPos; i < source.length; i++) {
      const skipped = skipKotlinNonCode(source, i);
      if (skipped !== i) {
        i = skipped - 1;
        continue;
      }
      if (source[i] === '(') {
        openParen = i;
        break;
      }
      if (source[i] === '{') break;
    }
    let searchFrom = funPos;
    if (openParen !== -1) {
      const closeParen = findMatchingDelimiter(source, openParen, '(', ')');
      if (closeParen !== -1) searchFrom = closeParen + 1;
    }
    let openBrace = -1;
    for (let i = searchFrom; i < source.length; i++) {
      const skipped = skipKotlinNonCode(source, i);
      if (skipped !== i) {
        i = skipped - 1;
        continue;
      }
      if (source[i] === '{') {
        openBrace = i;
        break;
      }
      if (source[i] === '\n' && /^\s*@Test\b/.test(source.slice(i + 1))) break;
    }
    if (openBrace === -1) continue;
    const closeBrace = findMatchingDelimiter(source, openBrace, '{', '}');
    if (closeBrace === -1) continue;
    const endLine = lineNumberAt(closeBrace);
    const blockLines = lines.slice(index, endLine);
    const body = blockLines.join('\n');
    blocks.push({
      startLine: index + 1,
      lines: blockLines,
      body,
      code: stripKotlinComments(body),
    });
  }
  return blocks;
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
  for (const block of testBlocksOf(readFileSync(file, 'utf8'))) {
    const body = block.body;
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

// Test-gap guards: keep the removed-bypass regression, redacted session-evidence assertions,
// token-check branch fixtures, and reproducible evidence commands from disappearing.
const mainActivityPath = join(root, 'app', 'src', 'main', 'java', 'app', 'toprep', 'MainActivity.kt');
if (existsSync(mainActivityPath)) {
  const guardFound = files.some((file) =>
    testBlocksOf(readFileSync(file, 'utf8')).some((block) => {
      const code = block.code;
      return (
        code.includes('app.toprep.verification.SIGNED_IN') &&
        /AuthState\.SignedOut/.test(code) &&
        /\bputExtra\s*\(/.test(code) &&
        /ActivityScenario\.launch\b/.test(code)
      );
    }),
  );
  if (!guardFound) {
    failures.push(
      'app/src/test: missing @Test regression launching MainActivity with app.toprep.verification.SIGNED_IN while SignedOut',
    );
  }
}

const escapeRegExp = (text) => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
for (const file of files.sort()) {
  const relPath = relative(root, file).replaceAll('\\', '/');
  const content = readFileSync(file, 'utf8');
  const fixtureEntries = [
    ...content.matchAll(/"((?:access_token|refresh_token))"\s*:\s*"([^"]+)"/g),
  ].map((match) => ({ field: match[1], token: match[2] }));
  const fixtureFields = [
    ...new Set(['access_token', 'refresh_token', ...fixtureEntries.map((entry) => entry.field)]),
  ];
  const fixtureTokens = [...new Set(fixtureEntries.map((entry) => entry.token))];
  if (!content.includes('supabase session present: true')) continue;
  for (const block of testBlocksOf(content)) {
    const body = block.code;
    if (!body.includes('supabase session present: true')) continue;
    const location = `${relPath}:${block.startLine}`;
    for (const field of fixtureFields) {
      if (!body.includes(`${field}: present (redacted)`)) {
        failures.push(`${location}: session-evidence test does not assert ${field} redaction`);
      }
    }
    for (const token of fixtureTokens) {
      const assertionRe = new RegExp(`\\.doesNotContain\\(\\s*"${escapeRegExp(token)}"`);
      if (!assertionRe.test(body)) {
        failures.push(`${location}: session-evidence test does not assert fixture token "${token}" is absent`);
      }
    }
  }
}

const verifyPath = join(root, '.agents', 'skills', 'verify-toprep', 'verify.sh');
if (existsSync(verifyPath)) {
  const verify = readFileSync(verifyPath, 'utf8');
  if (verify.includes('jwt-like token') && verify.includes('could not read captured logcat for token check')) {
    const testBlocks = files.flatMap((file) => testBlocksOf(readFileSync(file, 'utf8')));
    if (!testBlocks.some((block) => block.code.includes('jwt-like token'))) {
      failures.push(
        'app/src/test: missing @Test fixture coverage for the logcat jwt-like token regex branch',
      );
    }
    if (
      !testBlocks.some((block) => block.code.includes('could not read captured logcat for token check'))
    ) {
      failures.push(
        'app/src/test: missing @Test fixture coverage for the logcat token-check exit-2 branch',
      );
    }
  }
}

// Test-gap guard: the checker fixture suites must keep the cases that pin harmless
// /dev/null redirects and always-required access/refresh token redaction.
const checkerFixtureExpectations = [
  [
    'scripts/check-review-blocking-fixture.mjs',
    "fixture 'harness raw session prefs dev-null redirect with 2>&1 passes'",
    'harness raw session prefs dev-null redirect with 2>&1 passes',
  ],
  [
    'scripts/check-review-blocking-fixture.mjs',
    "fixture 'harness raw session prefs real redirect with 2>&1 fails'",
    'harness raw session prefs real redirect with 2>&1 fails',
  ],
  [
    'scripts/check-review-blocking-fixture.mjs',
    "fixture 'harness raw session prefs bash &>/dev/null redirect passes'",
    'harness raw session prefs bash &>/dev/null redirect passes',
  ],
  [
    'scripts/check-test-quality-fixture.mjs',
    "fixture 'session-evidence test omitting refresh_token redaction fails even when fixture omits refresh_token'",
    'session-evidence test omitting refresh_token redaction fails even when fixture omits refresh_token',
  ],
];
for (const [relPath, label, needle] of checkerFixtureExpectations) {
  const fixturePath = join(root, relPath);
  if (!existsSync(fixturePath)) continue;
  if (!readFileSync(fixturePath, 'utf8').includes(needle)) {
    failures.push(`scripts: missing ${label} in ${relPath}`);
  }
}

const evidenceReadmes = [];
walkFiles(join(root, 'verification', 'evidence'), (entry) => entry === 'README.md', evidenceReadmes);
const shellEnvAllowlist = new Set([
  'HOME', 'PATH', 'PWD', 'USER', 'TMPDIR', 'SECONDS', 'ANDROID_SERIAL', 'ANDROID_HOME',
  'ANDROID_SDK_ROOT', 'VERIFY_WAIT_TIMEOUT', 'VERIFY_SIGNIN_TIMEOUT', 'ADB',
]);
for (const file of evidenceReadmes.sort()) {
  const relPath = relative(root, file).replaceAll('\\', '/');
  const content = readFileSync(file, 'utf8');
  const bashBlocks = [...content.matchAll(/```bash\r?\n([\s\S]*?)```/g)].map((match) => match[1]);
  const definedVars = new Set();
  for (const block of bashBlocks) {
    for (const line of block.split('\n')) {
      const assignment = /^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)=/.exec(line);
      if (assignment) definedVars.add(assignment[1]);
      const loop = /^\s*for\s+([A-Za-z_][A-Za-z0-9_]*)\s+in\b/.exec(line);
      if (loop) definedVars.add(loop[1]);
    }
  }
  for (const block of bashBlocks) {
    const commandLines = block
      .split('\n')
      .filter((line) => !/^\s*#/.test(line))
      .join('\n');
    for (const match of commandLines.matchAll(/\$\{?([A-Za-z_][A-Za-z0-9_]*)/g)) {
      const variable = match[1];
      if (definedVars.has(variable) || shellEnvAllowlist.has(variable)) continue;
      failures.push(`${relPath}: evidence bash block references undefined shell variable $${variable}`);
      break;
    }
  }
  if (content.includes('policy-01-privacy')) {
    const bashText = bashBlocks.join('\n');
    const textBlocks = [...content.matchAll(/```(?:text|json)\r?\n([\s\S]*?)```/g)]
      .map((match) => match[1])
      .join('\n');
    const hasCommands =
      bashText.includes('tap-text "Privacy Policy"') &&
      bashText.includes('tap-text "Terms"') &&
      /screenshot\s+[^\n]*policy-01-privacy\.png/.test(bashText) &&
      /screenshot\s+[^\n]*policy-02-terms\.png/.test(bashText);
    const hasOutputs =
      textBlocks.includes('policy-01-privacy.png') && textBlocks.includes('policy-02-terms.png');
    if (!hasCommands || !hasOutputs) {
      failures.push(`${relPath}: policy-link evidence lacks reproducible commands and captured output`);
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
