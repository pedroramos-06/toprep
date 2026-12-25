#!/usr/bin/env node
// Flags normalized duplicate Kotlin function bodies across app/src and domain/src.
// Usage: node scripts/check-duplication.mjs [--root <dir>] [--min-length <n>]
import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import { join, relative, resolve } from 'node:path';

const arg = (name) => {
  const i = process.argv.indexOf(name);
  return i > -1 ? process.argv[i + 1] : null;
};
const root = resolve(arg('--root') ?? process.cwd());
const minLength = Number(arg('--min-length') ?? 150);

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

// Replace comments and string/char literals so braces and text inside them do not affect parsing.
const stripCommentsAndStrings = (src) => {
  const out = [];
  let i = 0;
  const n = src.length;
  while (i < n) {
    if (src.startsWith('//', i)) {
      const j = src.indexOf('\n', i);
      i = j === -1 ? n : j;
      continue;
    }
    if (src.startsWith('/*', i)) {
      const j = src.indexOf('*/', i + 2);
      i = j === -1 ? n : j + 2;
      continue;
    }
    if (src.startsWith('"""', i)) {
      const j = src.indexOf('"""', i + 3);
      i = j === -1 ? n : j + 3;
      out.push('""');
      continue;
    }
    if (src[i] === '"') {
      let j = i + 1;
      while (j < n) {
        if (src[j] === '\\') {
          j += 2;
          continue;
        }
        if (src[j] === '"') {
          j++;
          break;
        }
        j++;
      }
      out.push('"S"');
      i = j;
      continue;
    }
    if (src[i] === "'") {
      let j = i + 1;
      while (j < n) {
        if (src[j] === '\\') {
          j += 2;
          continue;
        }
        if (src[j] === "'") {
          j++;
          break;
        }
        j++;
      }
      out.push("'c'");
      i = j;
      continue;
    }
    out.push(src[i]);
    i++;
  }
  return out.join('');
};

const declarationStart = /^(?:@|private\b|public\b|internal\b|protected\b|override\b|suspend\b|inline\b|operator\b|infix\b|tailrec\b|fun\b|val\b|var\b|class\b|object\b|interface\b|data\b|sealed\b|enum\b|companion\b|const\b|lateinit\b)/;
const isTestAnnotated = (prefix) => {
  const lines = prefix.split('\n');
  for (let k = lines.length - 1; k >= 0 && k >= lines.length - 6; k--) {
    const trimmed = lines[k].trim();
    if (!trimmed) continue;
    if (trimmed.startsWith('@')) {
      if (/^@(?:Test|org\.junit\.Test)\b/.test(trimmed)) return true;
      continue;
    }
    break;
  }
  return false;
};

const extractFunctions = (source) => {
  const src = stripCommentsAndStrings(source);
  const functions = [];
  const headerRe = /\bfun\s+(?:<[^>]+>\s*)?([A-Za-z_][A-Za-z0-9_]*)\s*\(/g;
  let match;
  while ((match = headerRe.exec(src))) {
    const name = match[1];
    let i = headerRe.lastIndex - 1;
    let parenDepth = 0;
    while (i < src.length) {
      if (src[i] === '(') parenDepth++;
      else if (src[i] === ')') {
        parenDepth--;
        if (parenDepth === 0) {
          i++;
          break;
        }
      }
      i++;
    }
    let j = i;
    while (j < src.length && /\s/.test(src[j])) j++;
    if (src[j] === ':') {
      j++;
      while (j < src.length && src[j] !== '{' && src[j] !== '=' && src[j] !== '\n') j++;
    }
    while (j < src.length && /\s/.test(src[j])) j++;
    if (j >= src.length) continue;
    let bodyEnd;
    if (src[j] === '{') {
      let depth = 0;
      let k = j;
      while (k < src.length) {
        if (src[k] === '{') depth++;
        else if (src[k] === '}') {
          depth--;
          if (depth === 0) {
            k++;
            break;
          }
        }
        k++;
      }
      bodyEnd = k;
    } else if (src[j] === '=') {
      let k = j + 1;
      let depth = 0;
      while (k < src.length) {
        const c = src[k];
        if (c === '(' || c === '[' || c === '{') depth++;
        else if (c === ')' || c === ']' || c === '}') {
          if (depth === 0) break;
          depth--;
        }
        if (c === '\n' && depth === 0) {
          let look = k + 1;
          while (look < src.length && (src[look] === ' ' || src[look] === '\t' || src[look] === '\n')) look++;
          if (look >= src.length || src[look] === '}' || declarationStart.test(src.slice(look))) break;
        }
        k++;
      }
      bodyEnd = k;
    } else {
      continue;
    }
    const prefix = src.slice(0, match.index);
    const isTest = isTestAnnotated(prefix);
    const line = prefix.split('\n').length;
    const normalized = src.slice(j, bodyEnd).replace(/\s+/g, '');
    functions.push({ name, line, normalized, isTest });
  }
  return functions;
};

const files = [];
walkKotlin(join(root, 'app', 'src'), files);
walkKotlin(join(root, 'domain', 'src'), files);

const groups = new Map();
let functionCount = 0;
for (const file of files.sort()) {
  const source = readFileSync(file, 'utf8');
  for (const fn of extractFunctions(source)) {
    functionCount++;
    if (fn.isTest || fn.normalized.length < minLength) continue;
    if (!groups.has(fn.normalized)) groups.set(fn.normalized, []);
    groups.get(fn.normalized).push({
      name: fn.name,
      line: fn.line,
      path: relative(root, file).replaceAll('\\', '/'),
      length: fn.normalized.length,
    });
  }
}

const duplicates = [...groups.values()].filter((group) => group.length > 1);
if (duplicates.length > 0) {
  let pairCount = 0;
  for (const group of duplicates) pairCount += group.length - 1;
  console.error(
    `check-duplication: FAILED — ${pairCount} duplicate function body pair(s) (min length ${minLength})`,
  );
  console.error('Where:');
  for (const group of duplicates) {
    console.error(`  duplicate body (${group[0].length} normalized chars):`);
    for (const item of group) {
      console.error(`    - ${item.path}:${item.line} fun ${item.name}`);
    }
  }
  console.error('Why: duplicated logic drifts apart and one copy gets fixed while the other silently stays wrong.');
  console.error('Fix: extract the shared body into one shared helper in the appropriate test or production source, then reuse it from every copy.');
  console.error('Do not: rename functions, add no-op differences to dodge normalization, suppress the check, or delete tests to hide duplication.');
  console.error('Report to orchestrator instead when: extracting the helper would cross a module or feature boundary, change a public API, or need a new dependency/location decision.');
  process.exit(1);
}
console.log(
  `check-duplication: scanned ${functionCount} functions; no normalized duplicates >= ${minLength} chars`,
);
