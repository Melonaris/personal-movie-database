import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { FieldValue, MISSING, UNKNOWN, known } from '../fields/field.model';
import { FieldService } from '../fields/field.service';
import { EntryFormComponent } from './entry-form.component';
import { EntryWrite } from './entry.model';
import { FULL_FIELDS, NORMAL_FIELDS } from './test-entries';

@Component({
  imports: [EntryFormComponent],
  template: `<app-entry-form
    type="MOVIE"
    [creating]="creating()"
    [initial]="initial()"
    [hidden]="hidden()"
    (saved)="saved.set($event)"
  />`,
})
class Host {
  readonly creating = signal(false);
  readonly initial = signal<Record<string, FieldValue>>({});
  readonly hidden = signal<boolean | undefined>(undefined);
  readonly saved = signal<EntryWrite | null>(null);
}

describe('EntryFormComponent', () => {
  let fixture: ComponentFixture<Host>;
  let host: Host;
  let http: HttpTestingController;

  async function render(fields: object[], setup: (h: Host) => void = () => undefined) {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const loaded = firstValueFrom(TestBed.inject(FieldService).load());
    http.expectOne('/api/fields').flush(fields);
    await loaded;
    fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    setup(host);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const form = () => fixture.debugElement.children[0].componentInstance as EntryFormComponent;

  it('renders one input per editable field of the type, from /api/fields', async () => {
    await render(NORMAL_FIELDS);
    const keys = [...el().querySelectorAll('[data-field]')].map((e) => e.getAttribute('data-field'));
    // movie fields only; no series-only fields and no read-only computed fields
    expect(keys).toContain('runtimeMinutes');
    expect(keys).toContain('tag');
    expect(keys).not.toContain('seriesStatus');
    expect(keys).not.toContain('lastWatched');
  });

  it('create requires every field that needs input to be filled or unknown', async () => {
    await render(NORMAL_FIELDS, (h) => h.creating.set(true));
    expect(form().submit()).toBe(false);
    await fixture.whenStable();
    const errors = [...el().querySelectorAll('[data-error-for]')].map((e) => e.getAttribute('data-error-for'));
    expect(errors).toEqual(expect.arrayContaining(['title', 'originalTitle', 'releaseDate', 'runtimeMinutes', 'status']));
    expect(errors).not.toContain('posterPath');
    expect(host.saved()).toBeNull();

    for (const key of ['originalTitle', 'description', 'releaseDate', 'runtimeMinutes']) {
      form().set(key, UNKNOWN);
    }
    form().set('title', known('Heat'));
    form().set('status', known('WATCHED'));
    expect(form().submit()).toBe(true);
    expect(host.saved()?.fields['type']).toEqual(known('MOVIE'));
    expect(host.saved()?.fields['title']).toEqual(known('Heat'));
    expect(host.saved()?.fields['runtimeMinutes']).toEqual(UNKNOWN);
    expect(host.saved()).not.toHaveProperty('hidden');
  });

  it('edit sends only changed fields and allows clearing', async () => {
    await render(NORMAL_FIELDS, (h) =>
      h.initial.set({ title: known('Heat'), description: known('A heist.'), status: known('WATCHED') }),
    );
    form().set('description', MISSING);
    expect(form().submit()).toBe(true);
    expect(host.saved()).toEqual({ fields: { description: MISSING } });
  });

  it('has no hide toggle without the hidden property (normal mode)', async () => {
    await render(NORMAL_FIELDS);
    expect(el().querySelector('.hide-toggle')).toBeNull();
    expect(el().querySelector('[data-field=hidden]')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
  });

  it('full mode shows the toggle and sends hidden when it changed', async () => {
    await render(FULL_FIELDS, (h) => {
      h.initial.set({ title: known('Heat') });
      h.hidden.set(false);
    });
    // the hidden field itself is the toggle, not a generated input
    expect(el().querySelector('[data-field=hidden]')).toBeNull();
    const toggle = el().querySelector('.hide-toggle button') as HTMLButtonElement;
    expect(toggle).not.toBeNull();
    toggle.click();
    await fixture.whenStable();
    expect(form().submit()).toBe(true);
    expect(host.saved()).toEqual({ fields: {}, hidden: true });
  });

  afterEach(() => http.verify());
});
