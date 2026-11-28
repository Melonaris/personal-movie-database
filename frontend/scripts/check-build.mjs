// Build check of docs/architecture.md → "Normal and full build" (step 12). Plain Node, no dependency.
// Runs after both production builds (`ng build`, `ng build --configuration production,full`): by `npm test` (posttest)
// and by the Docker build. Exits 1 and names the file and the reason for every problem:
//  - a full-mode marker in the normal build's files or file names (after removing the allowlist below)
//  - a normal-build file that names a file only the full build has
//  - a source map (a .map file or a sourceMappingURL comment) in either build
//  - a file name both builds use with different content (the server would serve one session the other's file)
//  - a demo marker (`demo`, ignoring case) in either build's files or file names (step 19: the real builds have no
//    demo trace; docs/architecture.md → "Demo build")
// `--demo` checks the demo pair instead (`ng build --configuration production,demo` and `production,full-demo`, by
// `npm run check:build:demo`): the same rules, except that demo markers are allowed and the demo login button's text
// is allowlisted for the full-mode markers. `--dist <dir>` reads the builds from another folder (the self-test,
// scripts/check-scripts.test.mjs).
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const DEMO = process.argv.includes('--demo');
const distArg = process.argv.indexOf('--dist');
const dist =
  distArg > 0 ? path.resolve(process.argv[distArg + 1]) : path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', 'dist');
const NORMAL = path.join(dist, DEMO ? 'frontend-demo' : 'frontend', 'browser');
const FULL = path.join(dist, DEMO ? 'frontend-full-demo' : 'frontend-full', 'browser');
const BUILD_COMMANDS = DEMO
  ? '`ng build --configuration production,demo` and `ng build --configuration production,full-demo`'
  : '`ng build` and `ng build --configuration production,full`';

/**
 * Words that tell a reader a full mode or hiding exists. Matched ignoring case, anywhere (also inside identifiers).
 * `hide` since step 28.15 (review note 21; it also covers the former `canhide`): the app's own code never names hiding.
 */
const MARKERS = /hidden|hide|adult|softcore|visibility_off/gi;
const MARKER = new RegExp(MARKERS.source, 'i');

/**
 * Framework code that contains a marker without meaning the full mode. Each entry is removed from the normal build's
 * text before the markers are searched. Keep it short and specific: prefer changing the app's own code (e.g. a CSS
 * class instead of the `hidden` attribute) over a new entry.
 */
const ALLOWLIST = [
  { pattern: /\b(?:overflow(?:-[xy])?|visibility)\s*:\s*hidden\b/g, why: 'CSS values (Angular Material and the app)' },
  { pattern: /\.style\.visibility\s*=\s*[`'"]hidden[`'"]/g, why: 'the CDK hides an element from script' },
  { pattern: /\baria-hidden\b/g, why: 'the ARIA attribute (Material, decorative elements)' },
  { pattern: /\bcdk-visually-hidden\b|\bcdkVisuallyHidden\b/g, why: "the CDK's screen-reader-only class" },
  { pattern: /\bmat-mdc-autocomplete-hidden\b/g, why: "Material's closed autocomplete panel" },
  { pattern: /\bafterHidden\b/g, why: "MatTooltip's API (the paginator's tooltips)" },
  { pattern: /\.mdc-button\[hidden\]|\.mat-mdc-icon-button\[hidden\]/g, why: "Material's button styles for [hidden]" },
  {
    pattern: /\b[\w$]+\[[\w$]+\.HIDDEN=\d+\]=`HIDDEN`|\bstate={1,3}[\w$]+\.HIDDEN\b/g,
    why: "the ripple's state enum (RippleState.HIDDEN): its definition and the ripple's state checks; case-sensitive",
  },
  { pattern: /,height,hidden,hreflang,/g, why: "Angular's sanitizer: the list of known HTML attributes" },
  { pattern: /[`'"]file[`'"],[`'"]hidden[`'"],[`'"]image[`'"]/g, why: 'the list of HTML input types (forms, CDK)' },
  // step 16: the trailer overlay is the app's first Material dialog
  { pattern: /\.type==[`'"]hidden[`'"]/g, why: "the CDK's focus trap skips <input type=hidden> (InteractivityChecker)" },
  { pattern: /\b[\w$]+\.visibility=[`'"]hidden[`'"]/g, why: 'the CDK measures the scrollbar with an invisible element' },
  { pattern: /\b_ariaHiddenElements\b/g, why: "the CDK dialog sets aria-hidden on the rest of the page while open" },
  // step 22: the Actors page's message with Undo is the app's first Material snack bar
  {
    pattern: /\._animationState={1,3}[`'"]hidden[`'"]/g,
    why: "MatSnackBarContainer's animation state (`visible` / `hidden`), set and compared",
  },
  // step 28.15: `hide`. Exact words only (case-sensitive, the whole identifier or class name), each one the framework's
  // own; a new Material version may add one, which then fails here until someone looks at it
  {
    pattern: words(
      'hideDelay', '_hideDelay', 'matTooltipHideDelay', 'touchendHideDelay', '_mouseLeaveHideDelay', '_hideTimeoutId',
      '_hideAnimation', 'mat-mdc-tooltip-hide', '_onHide',
    ),
    why: "MatTooltip's members, its input and its CSS class",
  },
  {
    pattern: /(?<![\w$-])(?:this|[\w$]{1,2})\.hide\((?=[\w$.?)])|\}hide\((?=[\w$]{1,2}[=)])/g,
    why: "MatTooltip's hide() method: its calls (`this.hide(0)`, `e.hide(t)`) and definitions (`}hide(t){`); a method of the app called hide would look the same, so the app names none",
  },
  { pattern: words('hideSingleSelectionIndicator', '_hideSingleSelectionIndicator'), why: "MatOption / MatSelect's option" },
  {
    pattern: words('hideRequiredMarker', '_hideRequiredMarker', 'mdc-floating-label--hide-required-marker'),
    why: "MatFormField's required marker option and its CSS class",
  },
  { pattern: words('mat-form-field-hide-placeholder'), why: "MatSelect's placeholder CSS class" },
  { pattern: words('hidePageSize'), why: "MatPaginator's input" },
  {
    pattern: words('_hideNonDialogContentFromAssistiveTechnology'),
    why: "the CDK dialog's aria-hidden of the rest of the page",
  },
  { pattern: words('hide_image'), why: "the app's normal-mode icon for an actor whose picture is marked unknown" },
  // step 19: the demo builds only; the demo's own login button (step 19.6) names the full mode on purpose
  ...(DEMO ? [{ pattern: /Full \(hidden\)/g, why: "the demo login button's text (demo builds only)" }] : []),
];

/** An allowlist pattern of exact words: each one only as a whole identifier or class name, case-sensitive. */
function words(...list) {
  if (list.some((w) => !/^[\w-]+$/.test(w))) throw new Error(`not a plain word: ${list.join(', ')}`);
  return new RegExp(String.raw`(?<![\w$-])(?:${list.join('|')})(?![\w$-])`, 'g');
}

/** Words that tell a reader the demo exists (step 19). The real builds must not contain them; ignoring case. */
const DEMO_MARKERS = /demo/gi;
const DEMO_MARKER = new RegExp(DEMO_MARKERS.source, 'i');
/** Framework code that contains a demo marker without meaning the demo (removed before searching); none so far. */
const DEMO_ALLOWLIST = [];

const TEXT = /\.(?:js|mjs|css|html|txt|json|svg|webmanifest|xml)$/;

function walk(dir, base = dir) {
  const out = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) out.push(...walk(full, base));
    else out.push(path.relative(base, full).split(path.sep).join('/'));
  }
  return out;
}

const problems = [];
const fail = (where, what) => problems.push(`${where}: ${what}`);

for (const dir of [NORMAL, FULL]) {
  if (!fs.existsSync(path.join(dir, 'index.html'))) {
    console.error(`No build in ${dir}: run ${BUILD_COMMANDS} first.`);
    process.exit(1);
  }
}

const normalFiles = walk(NORMAL);
const fullFiles = walk(FULL);
const read = (dir, file) => fs.readFileSync(path.join(dir, file));

// no source maps in either build
for (const [label, dir, files] of [['normal', NORMAL, normalFiles], ['full', FULL, fullFiles]]) {
  for (const file of files) {
    if (file.endsWith('.map')) fail(`${label} ${file}`, 'source map file');
    else if (TEXT.test(file) && read(dir, file).toString('utf8').includes('sourceMappingURL')) {
      fail(`${label} ${file}`, 'sourceMappingURL comment');
    }
  }
}

// a name both builds use must be the same file
for (const file of normalFiles.filter((f) => fullFiles.includes(f) && f !== 'index.html')) {
  if (!read(NORMAL, file).equals(read(FULL, file))) fail(file, 'both builds have this name with different content');
}

// the normal build: no marker in a file name, none in the text (allowlist removed), no full-only file named
const fullOnly = fullFiles.filter((f) => !normalFiles.includes(f)).map((f) => path.posix.basename(f));
const used = new Set();
for (const file of normalFiles) {
  if (MARKER.test(file)) fail(`normal ${file}`, 'marker in the file name');
  if (!TEXT.test(file)) continue;
  let text = read(NORMAL, file).toString('utf8');
  for (const name of fullOnly) {
    if (text.includes(name)) fail(`normal ${file}`, `names ${name}, a file only the full build has`);
  }
  for (const entry of ALLOWLIST) {
    text = text.replace(entry.pattern, () => {
      used.add(entry);
      return ' ';
    });
  }
  for (const match of text.matchAll(MARKERS)) {
    const context = text.slice(Math.max(0, match.index - 40), match.index + 40).replace(/\s+/g, ' ');
    fail(`normal ${file}`, `marker "${match[0]}" in …${context}…`);
  }
}

// the real builds (both): no demo marker in a file name, none in the text (after the demo allowlist)
if (!DEMO) {
  for (const [label, dir, files] of [['normal', NORMAL, normalFiles], ['full', FULL, fullFiles]]) {
    for (const file of files) {
      if (DEMO_MARKER.test(file)) fail(`${label} ${file}`, 'demo marker in the file name');
      if (!TEXT.test(file)) continue;
      let text = read(dir, file).toString('utf8');
      for (const entry of DEMO_ALLOWLIST) {
        text = text.replace(entry.pattern, () => {
          used.add(entry);
          return ' ';
        });
      }
      for (const match of text.matchAll(DEMO_MARKERS)) {
        const context = text.slice(Math.max(0, match.index - 40), match.index + 40).replace(/\s+/g, ' ');
        fail(`${label} ${file}`, `demo marker "${match[0]}" in …${context}…`);
      }
    }
  }
}

// the check looks at the right files: the full build does have full-mode code, and the demo pair the demo's
const textOf = (dir, files) => files.filter((f) => TEXT.test(f)).map((f) => read(dir, f).toString('utf8')).join('\n');
const fullText = textOf(FULL, fullFiles);
if (!fullText.includes('Only hidden')) fail('full build', 'has no full-mode text at all; is it really the full build?');
if (DEMO) {
  for (const [label, text] of [['normal', textOf(NORMAL, normalFiles)], ['full', fullText]]) {
    if (!/\bDemo\b/.test(text)) fail(`${label} demo build`, 'has no demo text at all; is it really a demo build?');
  }
}

if (problems.length > 0) {
  console.error(`Build check${DEMO ? ' --demo' : ''} failed (docs/architecture.md → "Normal and full build", "Demo build"):`);
  for (const p of problems) console.error('  ' + p);
  process.exit(1);
}
for (const entry of [...ALLOWLIST, ...DEMO_ALLOWLIST].filter((e) => !used.has(e))) {
  console.warn(`Build check: allowlist entry no longer needed (${entry.why}): ${entry.pattern}`);
}
console.log(
  `Build check${DEMO ? ' --demo' : ''} passed: ${normalFiles.length} normal and ${fullFiles.length} full files, ` +
    `${fullOnly.length} only in the full build${DEMO ? ' (the demo pair)' : '; no demo marker'}.`,
);
