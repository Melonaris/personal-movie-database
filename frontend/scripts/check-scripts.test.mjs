// Self-test of the check scripts' step 19 rules (docs/architecture.md → "Demo build"): each rule is shown to fail on a
// planted violation. check-architecture.mjs runs against a throwaway copy of src/ and angular.json (`--project`),
// check-build.mjs against small made-up builds (`--dist`). Plain Node (`node --test`), no dependency; run by `npm test`
// (pretest).
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { afterEach, describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';

const scripts = path.dirname(fileURLToPath(import.meta.url));
const frontend = path.resolve(scripts, '..');
const temps = [];

afterEach(() => {
  for (const dir of temps.splice(0)) fs.rmSync(dir, { recursive: true, force: true });
});

function tempDir() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'pmdb-check-'));
  temps.push(dir);
  return dir;
}

function run(script, args) {
  const result = spawnSync(process.execPath, [path.join(scripts, script), ...args], { encoding: 'utf8' });
  return { status: result.status, output: result.stdout + result.stderr };
}

function assertFails(result, ...messages) {
  assert.equal(result.status, 1, `expected the check to fail:\n${result.output}`);
  for (const message of messages) assert.ok(result.output.includes(message), `missing "${message}" in:\n${result.output}`);
}

function assertPasses(result) {
  assert.equal(result.status, 0, `expected the check to pass:\n${result.output}`);
}

describe('check-architecture.mjs: demo rules', () => {
  /** A copy of the frontend's src/ and angular.json, with helpers to plant violations in it. */
  function project() {
    const dir = tempDir();
    fs.cpSync(path.join(frontend, 'src'), path.join(dir, 'src'), { recursive: true });
    fs.copyFileSync(path.join(frontend, 'angular.json'), path.join(dir, 'angular.json'));
    const app = (file) => path.join(dir, 'src', 'app', file);
    return {
      dir,
      check: () => run('check-architecture.mjs', ['--project', dir]),
      write: (file, text) => {
        fs.mkdirSync(path.dirname(app(file)), { recursive: true });
        fs.writeFileSync(app(file), text);
      },
      append: (file, text) => fs.appendFileSync(app(file), text),
      angular: (change) => {
        const file = path.join(dir, 'angular.json');
        const json = JSON.parse(fs.readFileSync(file, 'utf8'));
        change(json.projects.frontend.architect.build.configurations, json.projects.frontend.architect);
        fs.writeFileSync(file, JSON.stringify(json, null, 2));
      },
    };
  }

  const STAND_IN = 'src/app/components/login-extras/login-extras.component.ts';
  const DEMO_FILE = 'src/app/components/login-extras/login-extras.component.demo.ts';

  it('passes on the real tree (HttpClient in services/*.service.demo.ts is allowed)', () => {
    assertPasses(project().check());
  });

  it('fails when shared code names a .demo file: import, import(), templateUrl, styleUrl, Sass @use', () => {
    const p = project();
    p.append('app.ts', "\nimport { X } from './services/shell-extras.service.demo';\n");
    p.append('app.routes.ts', "\nconst lazy = () => import('./pages/list/list.page.demo');\n");
    p.append('pages/login/login.page.ts', "\nconst t = { templateUrl: './login.page.demo.html' };\n");
    p.append('components/item-badge/item-badge.component.ts', "\nconst s = { styleUrl: './item-badge.demo.scss' };\n");
    p.append('pages/login/login.page.scss', "\n@use './extras.demo';\n");
    assertFails(
      p.check(),
      'src/app/app.ts: names ./services/shell-extras.service.demo, a demo-build file',
      'src/app/app.routes.ts: names ./pages/list/list.page.demo, a demo-build file',
      'src/app/pages/login/login.page.ts: names ./login.page.demo.html, a demo-build file',
      'src/app/components/item-badge/item-badge.component.ts: names ./item-badge.demo.scss, a demo-build file',
      'src/app/pages/login/login.page.scss: names ./extras.demo, a demo-build file',
    );
  });

  it('fails when a .full file names a .demo file', () => {
    const p = project();
    p.append('utils/entry-options.full.ts', "\nimport './x.demo';\n");
    assertFails(p.check(), 'src/app/utils/entry-options.full.ts: names ./x.demo, a demo-build file');
  });

  it('fails when an angular.json option other than the demo lists names a .demo file', () => {
    const p = project();
    p.angular((_, architect) => architect.build.options.styles.push('src/app/x.demo.scss'));
    assertFails(p.check(), 'names a demo-build file outside the demo and full-demo configurations');
  });

  it('fails on a .demo.ts without stand-in or not in the demo configurations', () => {
    const p = project();
    p.write('components/login-extras/other.component.demo.ts', 'export const X = 1;\n');
    assertFails(
      p.check(),
      'other.component.demo.ts: has no stand-in components/login-extras/other.component.ts',
      "other.component.demo.ts: is not in the demo configuration's fileReplacements",
      "other.component.demo.ts: is not in the full-demo configuration's fileReplacements",
    );
  });

  it('fails when a demo file is missing from the demo list only, or from the full-demo list only', () => {
    let p = project();
    p.angular((c) => (c.demo.fileReplacements = c.demo.fileReplacements.filter((r) => r.with !== DEMO_FILE)));
    assertFails(p.check(), "login-extras.component.demo.ts: is not in the demo configuration's fileReplacements");
    p = project();
    p.angular((c) => (c['full-demo'].fileReplacements = c['full-demo'].fileReplacements.filter((r) => r.with !== DEMO_FILE)));
    assertFails(
      p.check(),
      "login-extras.component.demo.ts: is not in the full-demo configuration's fileReplacements",
      "full-demo's fileReplacements must be exactly the full configuration's list followed by demo's",
    );
  });

  it("fails when full-demo's list is not exactly full's list followed by demo's", () => {
    let p = project();
    p.angular((c) => c['full-demo'].fileReplacements.shift());
    assertFails(p.check(), "full-demo's fileReplacements must be exactly the full configuration's list followed by demo's");
    p = project();
    p.angular((c) => c['full-demo'].fileReplacements.reverse());
    assertFails(p.check(), "full-demo's fileReplacements must be exactly the full configuration's list followed by demo's");
  });

  it('fails without the demo configurations', () => {
    const p = project();
    p.angular((c) => delete c['full-demo']);
    assertFails(p.check(), 'needs the build configurations demo and full-demo');
  });

  it('fails when a demo replacement is not a stand-in and its own .demo.ts, or a stand-in is in both variants', () => {
    let p = project();
    p.angular((c) => {
      const entry = { replace: 'src/app/utils/entry-options.ts', with: 'src/app/utils/entry-options.full.ts' };
      c.demo.fileReplacements.push(entry);
      c['full-demo'].fileReplacements.push(entry);
    });
    assertFails(
      p.check(),
      'a demo fileReplacement must replace a stand-in by its own .demo.ts file',
      'src/app/utils/entry-options.ts is replaced in both the full and the demo configuration',
    );
    p = project();
    p.write('utils/entry-options.demo.ts', 'export const X = 1;\n');
    p.angular((c) => {
      const entry = { replace: 'src/app/utils/entry-options.ts', with: 'src/app/utils/entry-options.demo.ts' };
      c.demo.fileReplacements.push(entry);
      c['full-demo'].fileReplacements.push(entry);
    });
    assertFails(p.check(), 'src/app/utils/entry-options.ts is replaced in both the full and the demo configuration');
  });

  it('fails on a file that is both .full and .demo', () => {
    const p = project();
    p.write('utils/entry-options.full.demo.ts', 'export const X = 1;\n');
    assertFails(p.check(), 'src/app/utils/entry-options.full.demo.ts: is both a full-build and a demo-build file');
  });

  it('fails on a demo marker in shared code: ts, html, scss, specs, index.html, file names; any case', () => {
    const p = project();
    p.append('app.ts', '\n// a Demo helper\n');
    p.append('pages/login/login.page.html', '\n<span>DEMO</span>\n');
    p.append('app.scss', '\n.demo-x { display: none; }\n');
    p.append('app.spec.ts', "\nconst label = 'demo';\n");
    p.write('utils/demos.ts', 'export const X = 1;\n');
    assertFails(
      p.check(),
      'src/app/app.ts:',
      'src/app/pages/login/login.page.html:',
      'src/app/app.scss:',
      'src/app/app.spec.ts:',
      'src/app/utils/demos.ts: demo marker in the file name',
    );
  });

  it('fails on a demo marker in src/ outside app/ (index.html)', () => {
    const p = project();
    fs.appendFileSync(path.join(p.dir, 'src', 'index.html'), '\n<!-- demo -->\n');
    assertFails(p.check(), 'src/index.html:');
  });

  it("allows demo markers in the demo files and in their specs (*.demo.spec.ts), not in a stand-in's", () => {
    let p = project();
    p.append('components/login-extras/login-extras.component.demo.spec.ts', "\n// Demo, demo, DEMO\n");
    p.append('components/login-extras/login-extras.component.demo.html', '\n<!-- Demo -->\n');
    assertPasses(p.check());
    p = project();
    p.append('components/login-extras/login-extras.component.ts', '\n// Demo\n');
    assertFails(p.check(), `${STAND_IN}:`, "demo marker in shared code");
  });

  it('fails on HttpClient in a demo file outside services/*.service.demo.ts', () => {
    const p = project();
    p.append('components/login-extras/login-extras.component.demo.ts', "\nimport { HttpClient } from '@angular/common/http';\n");
    assertFails(p.check(), 'login-extras.component.demo.ts: HttpClient is only used in services/');
  });
});

describe('check-build.mjs: demo markers and --demo', () => {
  /** Two made-up builds under <dist>/<normal>/browser and <dist>/<full>/browser: shared files plus full-only ones. */
  function builds(normalName, fullName, { normal = {}, full = {}, shared = {} } = {}) {
    const dist = tempDir();
    const put = (build, files) => {
      for (const [file, text] of Object.entries(files)) {
        const target = path.join(dist, build, 'browser', file);
        fs.mkdirSync(path.dirname(target), { recursive: true });
        fs.writeFileSync(target, text);
      }
    };
    const common = { 'index.html': '<app-root></app-root>', 'main-AbC1.js': 'console.log("library");', ...shared };
    put(normalName, { ...common, ...normal });
    put(fullName, { ...common, 'chunk-Full1.js': 'const label = "Only hidden";', ...full });
    return dist;
  }
  const real = (files) => run('check-build.mjs', ['--dist', builds('frontend', 'frontend-full', files)]);
  const demo = (files) => run('check-build.mjs', ['--demo', '--dist', builds('frontend-demo', 'frontend-full-demo', files)]);
  const DEMO_TEXT = { 'chunk-Extra1.js': 'const label = "Demo";' };

  it('passes on a clean real pair', () => {
    assertPasses(real());
  });

  it('fails on a demo marker in either real build: text (any case) and file names', () => {
    assertFails(real({ normal: { 'chunk-N1.js': 'x="DemoLabel"' } }), 'normal chunk-N1.js: demo marker "Demo"');
    assertFails(real({ full: { 'chunk-F2.js': 'x="demo"' } }), 'full chunk-F2.js: demo marker "demo"');
    assertFails(real({ shared: { 'chunk-xDEMOx.js': 'x=1' } }), 'normal chunk-xDEMOx.js: demo marker in the file name');
  });

  it('fails on an app-made "hide" word, passes the allowlisted framework words (step 28.15)', () => {
    assertFails(real({ normal: { 'chunk-H2.js': 'x.warnHide(1)' } }), 'normal chunk-H2.js: marker "Hide"');
    assertFails(real({ normal: { 'chunk-H3.js': 'selector:`app-entry-hide-warning`' } }), 'normal chunk-H3.js: marker "hide"');
    assertFails(real({ normal: { 'chunk-H4.js': 'x=`Hide "Thor"?`' } }), 'normal chunk-H4.js: marker "Hide"');
    // the allowlist takes exact words only: not a longer word that contains one
    assertFails(real({ normal: { 'chunk-H5.js': 'x=`hide_images`' } }), 'normal chunk-H5.js: marker "hide"');
    assertFails(real({ normal: { 'chunk-H6.js': 'x.hidePageSizeOfHidden=1' } }), 'normal chunk-H6.js: marker "hide"');
    assertFails(real({ normal: { 'chunk-H7.js': 'x.hideEntry(e)' } }), 'normal chunk-H7.js: marker "hide"');
    assertPasses(
      real({
        normal: {
          'chunk-T1.js':
            'class T{_hideTimeoutId;_onHide=1;_hideAnimation=`mat-mdc-tooltip-hide`;get hideDelay(){return this._hideDelay}' +
            'hide(t=this.hideDelay){e.hide(t);this.hide(0);this.hide()}x(){a={touchendHideDelay:1500}}}' +
            'b={hidePageSize:!1,hideSingleSelectionIndicator:!1,hideRequiredMarker:!1};c=`hide_image`',
          'styles-T2.css': '.mdc-floating-label--hide-required-marker{} .mat-form-field-hide-placeholder{}',
        },
      }),
    );
  });

  it("allowlists the demo login button's text only in --demo", () => {
    assertFails(real({ normal: { 'chunk-L1.js': 'x="Full (hidden)"' } }), 'normal chunk-L1.js: marker "hidden"');
    assertPasses(demo({ shared: { ...DEMO_TEXT, 'chunk-L1.js': 'x="Full (hidden)"' } }));
  });

  it('--demo: allows demo markers and keeps the full-mode rules', () => {
    assertPasses(demo({ shared: DEMO_TEXT }));
    assertFails(demo({ shared: DEMO_TEXT, normal: { 'chunk-H1.js': 'x="hidden"' } }), 'normal chunk-H1.js: marker "hidden"');
    assertFails(demo({ shared: DEMO_TEXT, normal: { 'main-x.js.map': '{}' } }), 'source map file');
  });

  it('--demo: fails when the pair has no demo text (not the demo builds)', () => {
    assertFails(demo(), 'normal demo build: has no demo text at all', 'full demo build: has no demo text at all');
  });

  it('--demo: reads the demo pair, not the real one', () => {
    assertFails(
      run('check-build.mjs', ['--demo', '--dist', builds('frontend', 'frontend-full')]),
      'frontend-demo',
      'production,full-demo',
    );
  });
});

describe('demo login box: constants match docker/demo.env', () => {
  it('the database name, user and password shown in the demo credentials box are the ones in docker/demo.env', () => {
    const env = fs.readFileSync(path.resolve(frontend, '..', 'docker', 'demo.env'), 'utf8');
    const source = fs.readFileSync(
      path.join(frontend, 'src/app/components/login-extras/login-extras.component.demo.ts'),
      'utf8',
    );
    const envValue = (key) => env.match(new RegExp(`^${key}=(.*)$`, 'm'))?.[1].trim();
    const constant = (name) => source.match(new RegExp(`export const ${name} = '([^']*)'`))?.[1];
    for (const [key, name] of [
      ['POSTGRES_DB', 'DEMO_DB_NAME'],
      ['POSTGRES_USER', 'DEMO_DB_USER'],
      ['POSTGRES_PASSWORD', 'DEMO_DB_PASSWORD'],
    ]) {
      assert.ok(envValue(key), `${key} missing in docker/demo.env`);
      assert.equal(constant(name), envValue(key), `${name} differs from ${key} in docker/demo.env`);
    }
  });
});

describe('check-architecture.mjs: dialog content (review R72, step 28.5)', () => {
  function project() {
    const dir = tempDir();
    fs.cpSync(path.join(frontend, 'src'), path.join(dir, 'src'), { recursive: true });
    fs.copyFileSync(path.join(frontend, 'angular.json'), path.join(dir, 'angular.json'));
    const app = (file) => path.join(dir, 'src', 'app', file);
    return {
      check: () => run('check-architecture.mjs', ['--project', dir]),
      append: (file, text) => fs.appendFileSync(app(file), text),
      write: (file, text) => {
        fs.mkdirSync(path.dirname(app(file)), { recursive: true });
        fs.writeFileSync(app(file), text);
      },
      remove: (file) => fs.rmSync(app(file)),
    };
  }

  it('passes on the real tree: the library opens dialogs/add lazily', () => {
    assertPasses(project().check());
  });

  it('allows several pages to open the same dialog (type-only import plus import())', () => {
    const p = project();
    p.append('pages/people/people.page.ts', "\nimport type { AddPage } from '../../dialogs/add/add.page';\nconst open = () => import('../../dialogs/add/add.page');\n");
    p.append('pages/genres/genres.page.ts', "\nconst open = () => import('../../dialogs/add/add.page');\n");
    assertPasses(p.check());
  });

  it('fails when a page imports a dialog statically', () => {
    const p = project();
    p.append('pages/people/people.page.ts', "\nimport { AddPage } from '../../dialogs/add/add.page';\n");
    assertFails(p.check(), 'pages/people/people.page.ts: imports dialogs/add statically');
  });

  it('fails when a dialog is a route', () => {
    const p = project();
    p.append('app.routes.ts', "\nconst add = () => import('./dialogs/add/add.page');\n");
    assertFails(p.check(), 'dialogs/add: is a route in app.routes.ts');
  });

  it('fails when a component, util, service or another dialog imports a dialog or a page from dialogs/', () => {
    const p = project();
    p.append('components/item-badge/item-badge.component.ts', "\nimport type { AddPage } from '../../dialogs/add/add.page';\n");
    p.append('services/entry.service.ts', "\nimport type { AddPage } from '../dialogs/add/add.page';\n");
    p.write('dialogs/other/other.page.ts', "import type { AddPage } from '../add/add.page';\n");
    p.write('dialogs/other/other.page.html', '');
    p.write('dialogs/other/other.page.scss', '');
    p.write('dialogs/other/other.page.spec.ts', '');
    p.append('dialogs/add/add.page.ts', "\nimport type { ListPage } from '../../pages/list/list.page';\n");
    assertFails(
      p.check(),
      'components/item-badge/item-badge.component.ts: components/ must not import from pages/ or dialogs/',
      'services/entry.service.ts: services/ must not import from pages/ or dialogs/',
      'dialogs/other/other.page.ts: dialogs/ must not import from pages/ or dialogs/',
      'dialogs/add/add.page.ts: dialogs/ must not import from pages/ or dialogs/',
    );
  });

  it('keeps the one-importer rule for page folders opened as dialog content', () => {
    const p = project();
    p.append('pages/people/people.page.ts', "\nconst open = () => import('../tasks/tasks.page');\n");
    p.append('pages/genres/genres.page.ts', "\nconst open = () => import('../tasks/tasks.page');\n");
    assertFails(p.check(), 'pages/tasks: dialog content is imported by more than one page');
  });

  it('wants the four files in every dialogs/<name>/ folder', () => {
    const p = project();
    p.remove('dialogs/add/add.page.scss');
    assertFails(p.check(), 'dialogs/add: missing add.page.scss');
  });
});
