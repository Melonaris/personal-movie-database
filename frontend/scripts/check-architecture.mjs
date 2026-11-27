// Frontend layer rules of docs/architecture.md (review R28). Plain Node, no dependency.
// Run by `npm test` (via "pretest") and by the Docker build; exits 1 and names the file and rule for every violation.
// `--project <dir>` checks another copy of the frontend (its src/ and angular.json): the self-test
// (scripts/check-scripts.test.mjs) plants violations in a throwaway copy.
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const projectArg = process.argv.indexOf('--project');
const project =
  projectArg > 0
    ? path.resolve(process.argv[projectArg + 1])
    : path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const root = path.join(project, 'src', 'app');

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

/** The page or dialog folder (`pages/<name>`, `dialogs/<name>`) a relative import from `file` points into, or null. */
function targetPage(file, spec) {
  if (!spec.startsWith('.')) return null;
  const parts = path.posix.normalize(path.posix.join(path.posix.dirname(file), spec)).split('/');
  return (parts[0] === 'pages' || parts[0] === 'dialogs') && parts.length > 2 ? `${parts[0]}/${parts[1]}` : null;
}

const files = walk(root);
const sources = files.filter((f) => f.endsWith('.ts'));
const isSpec = (f) => f.endsWith('.spec.ts');
const violations = [];
const fail = (file, rule) => violations.push(`${file}: ${rule}`);
/** Dialog content (review R72): page or dialog folder → the page folders outside it that import it. */
const pageImporters = new Map();

for (const file of sources) {
  const folder = file.split('/')[0];
  const imports = importsOf(file);
  const ownPage = folder === 'pages' || folder === 'dialogs' ? file.split('/').slice(0, 2).join('/') : null;

  for (const { spec, text, kind } of imports) {
    // Pages are imported only by app.routes.ts (routes) and by the page that opens one as dialog content (review R72):
    // that page imports it lazily (a type-only import and a dynamic import()), and it is the only page doing so.
    // A `dialogs/<name>/` folder (step 28.5) is dialog content by definition: any number of pages open it, only lazily
    // (type-only import plus import()), and it is never a route. Only pages import dialogs.
    const page = targetPage(file, spec);
    if (page && page !== ownPage && !isSpec(file) && file !== 'app.routes.ts') {
      if (folder !== 'pages') fail(file, `${folder}/ must not import from pages/ or dialogs/ (${spec})`);
      else {
        if (kind === 'static') fail(file, `imports ${page} statically; dialog content is loaded with import() (and import type)`);
        if (!pageImporters.has(page)) pageImporters.set(page, new Set());
        pageImporters.get(page).add(ownPage);
      }
    }
    // HttpClient only in services/*.service.ts (and their full-build files *.service.full.ts, step 13, and demo-build
    // files *.service.demo.ts, step 19) and app.config.ts.
    if (spec === '@angular/common/http' && /\bHttpClient\b/.test(text) && !isSpec(file)) {
      const service = /\.service(?:\.full|\.demo)?\.ts$/.test(file);
      const allowed = (folder === 'services' && service) || file === 'app.config.ts';
      if (!allowed) {
        fail(file, 'HttpClient is only used in services/*.service.ts / *.service.full.ts / *.service.demo.ts (and app.config.ts)');
      }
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
  if (importers.size > 1 && page.startsWith('pages/')) fail(page, `dialog content is imported by more than one page (${[...importers].join(', ')})`);
  if (routedPages.has(page)) fail(page, `is a route in app.routes.ts and imported by ${[...importers].join(', ')}; dialog content is not routed`);
}

// Nothing outside the full-build files names one: no import, dynamic import, templateUrl, styleUrl or Sass @use of a
// `.full` file (specs included); code and specs use the stand-in, the full configuration swaps it in (review R51).
// The same for the demo-build files (`.demo`, step 19): only demo files name one, the demo configurations swap it in.
const FULL_FILE = /\.full\.(?:ts|html|scss|css)$/;
const FULL_REFERENCE = /['"]([^'"\n]*\.full(?:\.(?:ts|html|scss|css))?)['"]/g;
const DEMO_FILE = /\.demo\.(?:ts|html|scss|css)$/;
const DEMO_REFERENCE = /['"]([^'"\n]*\.demo(?:\.(?:ts|html|scss|css))?)['"]/g;
const srcRoot = path.join(root, '..');
const srcFiles = walk(srcRoot).map((f) => path.relative(srcRoot, path.join(root, f)).split(path.sep).join('/'));
for (const file of srcFiles.filter((f) => /\.(?:ts|html|scss|css)$/.test(f))) {
  const text = fs.readFileSync(path.join(srcRoot, file), 'utf8');
  if (!FULL_FILE.test(file)) {
    for (const match of text.matchAll(FULL_REFERENCE)) {
      fail(`src/${file}`, `names ${match[1]}, a full-build file; use the stand-in (the full configuration replaces it)`);
    }
  }
  if (!DEMO_FILE.test(file)) {
    for (const match of text.matchAll(DEMO_REFERENCE)) {
      fail(`src/${file}`, `names ${match[1]}, a demo-build file; use the stand-in (the demo configurations replace it)`);
    }
  }
}

// No demo marker in shared code (step 19, docs/architecture.md → "Demo build"): the word `demo`, ignoring case, is
// under src/ only in the demo files and their specs (`*.demo.spec.ts`, the demo variant's cases), never in another
// file's name or text (any file type), so nothing shared can carry it into the real builds. No allowlist.
const DEMO_MARKER = /demo/i;
const isDemoSource = (f) => DEMO_FILE.test(f) || f.endsWith('.demo.spec.ts');
for (const file of srcFiles.filter((f) => !isDemoSource(f))) {
  if (DEMO_MARKER.test(file)) {
    fail(`src/${file}`, 'demo marker in the file name; demo code goes only into .demo files');
  }
  fs.readFileSync(path.join(srcRoot, file), 'latin1')
    .split('\n')
    .forEach((line, i) => {
      if (DEMO_MARKER.test(line)) fail(`src/${file}:${i + 1}`, 'demo marker in shared code; demo code and text go only into .demo files');
    });
}

// A file belongs to one variant: none is both a full-build and a demo-build file.
const nameParts = (f) => path.posix.basename(f).split('.');
for (const file of srcFiles.filter((f) => nameParts(f).includes('full') && nameParts(f).includes('demo'))) {
  fail(`src/${file}`, 'is both a full-build and a demo-build file');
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
const angular = JSON.parse(fs.readFileSync(path.join(project, 'angular.json'), 'utf8'));
const configurations = angular.projects.frontend.architect.build.configurations;
const replacements = configurations.full.fileReplacements;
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

// The demo build (step 19, docs/architecture.md → "Demo build"): two configurations, `demo` (the normal build plus the
// demo files) and `full-demo` (the full build plus the demo files). Angular replaces a fileReplacements list when
// configurations are combined, so `full-demo` repeats the full list; it must be exactly the full list followed by the
// demo list. Every demo-build file has its stand-in and is in both demo configurations; the demo list holds only
// demo-build files, and no stand-in is replaced by both a full-build and a demo-build file.
const demoReplacements = configurations.demo?.fileReplacements;
const fullDemoReplacements = configurations['full-demo']?.fileReplacements;
if (!Array.isArray(demoReplacements) || !Array.isArray(fullDemoReplacements)) {
  fail('angular.json', 'needs the build configurations demo and full-demo, each with fileReplacements');
} else {
  const pair = (r) => `${r.replace} → ${r.with}`;
  const expected = [...replacements, ...demoReplacements].map(pair);
  const actual = fullDemoReplacements.map(pair);
  if (expected.length !== actual.length || expected.some((p, i) => p !== actual[i])) {
    fail('angular.json', "full-demo's fileReplacements must be exactly the full configuration's list followed by demo's");
  }
  for (const [name, list] of [['demo', demoReplacements], ['full-demo', fullDemoReplacements]]) {
    for (const r of list) {
      if (!files.includes(inApp(r.with)) || !files.includes(inApp(r.replace))) {
        fail('angular.json', `a ${name} fileReplacement names a missing file (${pair(r)})`);
      }
    }
  }
  for (const r of demoReplacements) {
    if (!/\.demo\.ts$/.test(r.with) || r.with.replace(/\.demo\.ts$/, '.ts') !== r.replace) {
      fail('angular.json', `a demo fileReplacement must replace a stand-in by its own .demo.ts file (${pair(r)})`);
    }
  }
  const fullStandIns = new Set(replacements.map((r) => r.replace));
  for (const r of demoReplacements.filter((r) => fullStandIns.has(r.replace))) {
    fail('angular.json', `${r.replace} is replaced in both the full and the demo configuration; a slot is one or the other`);
  }
  const inDemo = new Map(demoReplacements.map((r) => [inApp(r.with), inApp(r.replace)]));
  const inFullDemo = new Map(fullDemoReplacements.map((r) => [inApp(r.with), inApp(r.replace)]));
  for (const file of sources.filter((f) => f.endsWith('.demo.ts'))) {
    const standIn = file.replace(/\.demo\.ts$/, '.ts');
    if (!files.includes(standIn)) fail(file, `has no stand-in ${standIn}`);
    if (inDemo.get(file) !== standIn) fail(file, `is not in the demo configuration's fileReplacements (for ${standIn})`);
    if (inFullDemo.get(file) !== standIn) fail(file, `is not in the full-demo configuration's fileReplacements (for ${standIn})`);
  }
}

// ... and no other option (styles, scripts, assets, other configurations, serve, test) names a full-build or a
// demo-build file: full-build files only in full's and full-demo's lists, demo-build files only in demo's and full-demo's.
function filesNamed(value, at, marker, allowed) {
  if (allowed.includes(value)) return [];
  if (typeof value === 'string') return marker.test(value) ? [`${at}: ${value}`] : [];
  if (value && typeof value === 'object') {
    return Object.entries(value).flatMap(([k, v]) => filesNamed(v, `${at}.${k}`, marker, allowed));
  }
  return [];
}
const architect = angular.projects.frontend.architect;
for (const hit of filesNamed(architect, 'architect', /\.full(?:\.|$)/, [replacements, fullDemoReplacements])) {
  fail('angular.json', `names a full-build file outside the full and full-demo configurations' fileReplacements (${hit})`);
}
for (const hit of filesNamed(architect, 'architect', /\.demo(?:\.|$)/, [demoReplacements, fullDemoReplacements])) {
  fail('angular.json', `names a demo-build file outside the demo and full-demo configurations' fileReplacements (${hit})`);
}

// Every page and component folder has .ts, .html, .scss and .spec.ts.
for (const [folder, kind] of [['pages', 'page'], ['dialogs', 'page'], ['components', 'component']]) {
  const dir = path.join(root, folder);
  if (!fs.existsSync(dir)) continue;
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
