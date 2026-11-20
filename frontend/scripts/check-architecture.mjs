// Frontend layer rules of docs/architecture.md (review R28). Plain Node, no dependency.
// Run by `npm test` (via "pretest"); exits 1 and names the file and rule for every violation.
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', 'src', 'app');

/** All files under dir, as paths relative to `root` with forward slashes. */
function walk(dir) {
  const out = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) out.push(...walk(full));
    else out.push(path.relative(root, full).split(path.sep).join('/'));
  }
  return out;
}

/** Module specifiers of the import / export-from lines (and dynamic imports) of a TypeScript file. */
function importsOf(file) {
  const text = fs.readFileSync(path.join(root, file), 'utf8');
  const specifiers = [];
  const pattern = /(?:^|\n)\s*(?:import|export)\s[^;]*?from\s+['"]([^'"]+)['"]|(?:^|\n)\s*import\s+['"]([^'"]+)['"]|\bimport\(\s*['"]([^'"]+)['"]\s*\)/g;
  for (const match of text.matchAll(pattern)) specifiers.push({ spec: match[1] ?? match[2] ?? match[3], text: match[0] });
  return specifiers;
}

/** The top-level folder of `root` a relative import from `file` points into ('' = outside app / not relative). */
function targetFolder(file, spec) {
  if (!spec.startsWith('.')) return '';
  const resolved = path.posix.normalize(path.posix.join(path.posix.dirname(file), spec));
  if (resolved.startsWith('..')) return '..';
  return resolved.split('/')[0];
}

const files = walk(root);
const sources = files.filter((f) => f.endsWith('.ts'));
const isSpec = (f) => f.endsWith('.spec.ts');
const violations = [];
const fail = (file, rule) => violations.push(`${file}: ${rule}`);

for (const file of sources) {
  const folder = file.split('/')[0];
  const imports = importsOf(file);

  for (const { spec, text } of imports) {
    // HttpClient only in services/*.service.ts and app.config.ts.
    if (spec === '@angular/common/http' && /\bHttpClient\b/.test(text) && !isSpec(file)) {
      const allowed = (folder === 'services' && file.endsWith('.service.ts')) || file === 'app.config.ts';
      if (!allowed) fail(file, 'HttpClient is only used in services/*.service.ts (and app.config.ts)');
    }
    const target = targetFolder(file, spec);
    // Components, utils and models never import from services/.
    if (target === 'services' && ['components', 'utils', 'models'].includes(folder) && !isSpec(file)) {
      fail(file, `${folder}/ must not import from services/ (${spec})`);
    }
    // testing/ is never imported by application code.
    if (target === 'testing' && !isSpec(file) && folder !== 'testing') {
      fail(file, `application code must not import from testing/ (${spec})`);
    }
    // models/ import only from models/ (types only: no Angular, no other layer).
    if (folder === 'models' && !isSpec(file) && !(target === 'models' || (spec.startsWith('./') && !spec.includes('/', 2)))) {
      fail(file, `models/ may only import from models/ (${spec})`);
    }
    // Nothing imports a full-build file: code and specs import the stand-in, the full build swaps it in.
    if (/\.full(?:\.ts)?$/.test(spec)) {
      fail(file, `imports ${spec}; import the stand-in instead (the full configuration replaces it)`);
    }
  }
}

// Every full-build file has its normal stand-in and is one of the full configuration's fileReplacements, and every
// replacement names existing files (docs/architecture.md → "Normal and full build").
const angular = JSON.parse(fs.readFileSync(path.join(root, '..', '..', 'angular.json'), 'utf8'));
const replacements = angular.projects.frontend.architect.build.configurations.full.fileReplacements;
const inApp = (p) => p.replace(/^src\/app\//, '');
const replaced = new Map(replacements.map((r) => [inApp(r.with), inApp(r.replace)]));
for (const file of sources.filter((f) => f.endsWith('.full.ts'))) {
  const standIn = file.replace(/\.full\.ts$/, '.ts');
  if (!files.includes(standIn)) fail(file, `has no normal stand-in ${standIn}`);
  if (replaced.get(file) !== standIn) fail(file, `is not in the full configuration's fileReplacements (for ${standIn})`);
}
for (const [withFile, replace] of replaced) {
  if (!files.includes(withFile) || !files.includes(replace)) {
    fail('angular.json', `a full fileReplacement names a missing file (${replace} → ${withFile})`);
  }
}

// Every page and component folder has .ts, .html, .scss and .spec.ts.
for (const [folder, kind] of [['pages', 'page'], ['components', 'component']]) {
  const dir = path.join(root, folder);
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (!entry.isDirectory()) continue;
    const base = `${folder}/${entry.name}/${entry.name}.${kind}`;
    for (const ext of ['ts', 'html', 'scss', 'spec.ts']) {
      if (!files.includes(`${base}.${ext}`)) fail(`${folder}/${entry.name}`, `missing ${entry.name}.${kind}.${ext}`);
    }
  }
}

if (violations.length > 0) {
  console.error('Frontend architecture violations (docs/architecture.md → Frontend):');
  for (const v of violations) console.error('  ' + v);
  process.exit(1);
}
console.log(`Frontend architecture check passed (${sources.length} TypeScript files).`);
