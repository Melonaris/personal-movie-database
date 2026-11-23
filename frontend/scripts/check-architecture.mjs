// Frontend layer rules of docs/architecture.md (review R28). Plain Node, no dependency.
// Run by `npm test` (via "pretest") and by the Docker build; exits 1 and names the file and rule for every violation.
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
  for (const match of text.matchAll(pattern)) {
    const kind = match[3] !== undefined ? 'dynamic' : /^\s*import\s+type\s/.test(match[0]) ? 'type' : 'static';
    specifiers.push({ spec: match[1] ?? match[2] ?? match[3], text: match[0], kind });
  }
  return specifiers;
}

/** The top-level folder of `root` a relative import from `file` points into ('' = outside app / not relative). */
function targetFolder(file, spec) {
  if (!spec.startsWith('.')) return '';
  const resolved = path.posix.normalize(path.posix.join(path.posix.dirname(file), spec));
  if (resolved.startsWith('..')) return '..';
  return resolved.split('/')[0];
}

/** The page folder (`pages/<name>`) a relative import from `file` points into, or null. */
function targetPage(file, spec) {
  if (!spec.startsWith('.')) return null;
  const parts = path.posix.normalize(path.posix.join(path.posix.dirname(file), spec)).split('/');
  return parts[0] === 'pages' && parts.length > 2 ? `pages/${parts[1]}` : null;
}

const files = walk(root);
const sources = files.filter((f) => f.endsWith('.ts'));
const isSpec = (f) => f.endsWith('.spec.ts');
const violations = [];
const fail = (file, rule) => violations.push(`${file}: ${rule}`);
/** Dialog content (review R72): page folder → the page folders outside it that import it. */
const pageImporters = new Map();

for (const file of sources) {
  const folder = file.split('/')[0];
  const imports = importsOf(file);
  const ownPage = folder === 'pages' ? file.split('/').slice(0, 2).join('/') : null;

  for (const { spec, text, kind } of imports) {
    // Pages are imported only by app.routes.ts (routes) and by the page that opens one as dialog content (review R72):
    // that page imports it lazily (a type-only import and a dynamic import()), and it is the only page doing so.
    const page = targetPage(file, spec);
    if (page && page !== ownPage && !isSpec(file) && file !== 'app.routes.ts') {
      if (folder !== 'pages') fail(file, `${folder}/ must not import from pages/ (${spec})`);
      else {
        if (kind === 'static') fail(file, `imports the page ${page} statically; dialog content is loaded with import() (and import type)`);
        if (!pageImporters.has(page)) pageImporters.set(page, new Set());
        pageImporters.get(page).add(ownPage);
      }
    }
    // HttpClient only in services/*.service.ts (and their full-build files *.service.full.ts, step 13) and app.config.ts.
    if (spec === '@angular/common/http' && /\bHttpClient\b/.test(text) && !isSpec(file)) {
      const service = file.endsWith('.service.ts') || file.endsWith('.service.full.ts');
      const allowed = (folder === 'services' && service) || file === 'app.config.ts';
      if (!allowed) fail(file, 'HttpClient is only used in services/*.service.ts / *.service.full.ts (and app.config.ts)');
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
  }
}

// ... and dialog content is opened by one page only and is not a route itself.
const routedPages = new Set(importsOf('app.routes.ts').map(({ spec }) => targetPage('app.routes.ts', spec)).filter(Boolean));
for (const [page, importers] of pageImporters) {
  if (importers.size > 1) fail(page, `dialog content is imported by more than one page (${[...importers].join(', ')})`);
  if (routedPages.has(page)) fail(page, `is a route in app.routes.ts and imported by ${[...importers].join(', ')}; dialog content is not routed`);
}

// Nothing outside the full-build files names one: no import, dynamic import, templateUrl, styleUrl or Sass @use of a
// `.full` file (specs included); code and specs use the stand-in, the full configuration swaps it in (review R51).
const FULL_FILE = /\.full\.(?:ts|html|scss|css)$/;
const FULL_REFERENCE = /['"]([^'"\n]*\.full(?:\.(?:ts|html|scss|css))?)['"]/g;
const srcRoot = path.join(root, '..');
const srcFiles = walk(srcRoot).map((f) => path.relative(srcRoot, path.join(root, f)).split(path.sep).join('/'));
for (const file of srcFiles.filter((f) => /\.(?:ts|html|scss|css)$/.test(f) && !FULL_FILE.test(f))) {
  for (const match of fs.readFileSync(path.join(srcRoot, file), 'utf8').matchAll(FULL_REFERENCE)) {
    fail(`src/${file}`, `names ${match[1]}, a full-build file; use the stand-in (the full configuration replaces it)`);
  }
}

// No colour value in a stylesheet outside src/styles/ (step 18.3, decision U6): every colour is a token of
// src/styles/_tokens.scss; components (and styles.scss) use the tokens or Material's --mat-sys-* variables, which the
// theme maps onto them. Comments are left out; `color-mix()` of tokens is allowed.
const COLOUR_VALUE =
  /(?<![\w&-])#(?:[0-9a-f]{8}|[0-9a-f]{6}|[0-9a-f]{3,4})(?![\w-])|\b(?:rgba?|hsla?|hwb|lab|lch|oklab|oklch|color)\(/gi;
const withoutComments = (text) =>
  text.replace(/\/\*[\s\S]*?\*\//g, (c) => c.replace(/[^\n]/g, ' ')).replace(/(^|[^:])\/\/[^\n]*/g, '$1');
for (const file of srcFiles.filter((f) => f.endsWith('.scss') && !f.startsWith('styles/'))) {
  const lines = withoutComments(fs.readFileSync(path.join(srcRoot, file), 'utf8')).split('\n');
  lines.forEach((line, i) => {
    for (const match of line.matchAll(COLOUR_VALUE)) {
      fail(`src/${file}:${i + 1}`, `colour value ${match[0]} outside src/styles/; use a --pmdb-* token (src/styles/_tokens.scss)`);
    }
  });
}

// Icons (step 18.14): index.html loads Material Symbols with the FILL axis and only the icons the app uses
// (`icon_names`, a few KB instead of the whole font). A literal icon name in a template (`<mat-icon>name</mat-icon>`)
// or in an `icon: 'name'` option must be in that list, or the browser shows the word instead of the icon.
const indexHtml = fs.readFileSync(path.join(srcRoot, 'index.html'), 'utf8');
const loadedIcons = new Set((/icon_names=([a-z0-9_,]+)/.exec(indexHtml)?.[1] ?? '').split(','));
for (const file of srcFiles.filter((f) => /\.(?:html|ts)$/.test(f) && !f.endsWith('.spec.ts'))) {
  const text = fs.readFileSync(path.join(srcRoot, file), 'utf8');
  const names = [
    ...[...text.matchAll(/<mat-icon\b[^>]*>\s*([a-z0-9_]+)\s*<\/mat-icon/g)].map((m) => m[1]),
    ...[...text.matchAll(/\bicon:\s*'([a-z0-9_]+)'/g)].map((m) => m[1]),
  ];
  for (const name of names) {
    if (!loadedIcons.has(name)) fail(`src/${file}`, `icon ${name} is not in the icon_names list of src/index.html`);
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
// ... and no other option (styles, scripts, assets, other configurations, serve, test) names a full-build file.
function fullFilesNamed(value, at) {
  if (value === replacements) return [];
  if (typeof value === 'string') return /\.full(?:\.|$)/.test(value) ? [`${at}: ${value}`] : [];
  if (value && typeof value === 'object') return Object.entries(value).flatMap(([k, v]) => fullFilesNamed(v, `${at}.${k}`));
  return [];
}
for (const hit of fullFilesNamed(angular.projects.frontend.architect, 'architect')) {
  fail('angular.json', `names a full-build file outside the full configuration's fileReplacements (${hit})`);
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
