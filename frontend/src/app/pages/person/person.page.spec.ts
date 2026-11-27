import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { PersonEntries } from '../../models/cast.model';
import { Entry } from '../../models/entry.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { normalEntry } from '../../testing/test-entries';
import { PersonPage } from './person.page';

describe('PersonPage', () => {
  let fixture: ComponentFixture<PersonPage>;
  let http: HttpTestingController;
  let query: Record<string, string> = {};

  const page: PersonEntries<Entry> = {
    person: { id: 'p1', name: 'Peter Sellers', tmdbPersonId: 12446 },
    entries: [
      {
        entry: { ...normalEntry('e1', 'Dr. Strangelove'), releaseDate: '1964-01-29' },
        roles: [
          { id: 'r1', character: 'Mandrake', voice: false, order: 0 },
          { id: 'r2', character: 'Dr. Strangelove', voice: true, order: 0 },
        ],
      },
      {
        entry: { ...normalEntry('e2', 'The Show'), type: 'SERIES', releaseDate: undefined },
        roles: [{ id: 'r3', voice: false, episodeCount: 3 }],
      },
    ],
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [PersonPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              paramMap: convertToParamMap({ id: 'p1' }),
              get queryParamMap() {
                return convertToParamMap(query);
              },
            },
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    query = {};
  });

  async function render(response: PersonEntries<Entry> | null) {
    fixture = TestBed.createComponent(PersonPage);
    fixture.detectChanges();
    const req = http.expectOne('/api/people/p1/entries');
    if (response) {
      req.flush(response);
    } else {
      req.flush(null, { status: 404, statusText: 'Not Found' });
    }
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  it("shows the actor's entries as cards with the roles, each linking to its entry", async () => {
    await render(page);
    expect(el().querySelector('h2')?.textContent).toContain('Peter Sellers');
    expect(el().querySelector('.counts')?.textContent).toBe('2 entries · 1 movie · 1 series');
    const links = Array.from(el().querySelectorAll('.cards a[data-id]'));
    expect(links.map((a) => a.getAttribute('href'))).toEqual(['/entries/e1', '/entries/e2']);
    expect(links[0].textContent).toContain('Dr. Strangelove');
    expect(links[0].textContent).toContain('Movie · 1964');
    expect(links[0].querySelector('.note')?.textContent).toBe('as Mandrake, as Dr. Strangelove · voice');
    expect(links[1].querySelector('.note')?.textContent).toBe('no character · 3 episodes');
  });

  it('the Type dropdown shows only movies or only series, All by default', async () => {
    await render(page);
    const titles = () => Array.from(el().querySelectorAll('.cards a[data-id]')).map((a) => a.getAttribute('data-id'));
    expect(el().querySelector('.type-select')).not.toBeNull();
    expect(titles()).toEqual(['e1', 'e2']);
    fixture.componentInstance.setType('series');
    await fixture.whenStable();
    expect(titles()).toEqual(['e2']);
    fixture.componentInstance.setType('movie');
    await fixture.whenStable();
    expect(titles()).toEqual(['e1']);
  });

  it('takes the type from the URL', async () => {
    query = { type: 'series' };
    await render(page);
    expect(Array.from(el().querySelectorAll('.cards a[data-id]')).map((a) => a.getAttribute('data-id'))).toEqual(['e2']);
  });

  it('says so when the actor has no entries of the chosen type', async () => {
    query = { type: 'series' };
    await render({ ...page, entries: [page.entries[0]] });
    expect(el().querySelector('.empty')?.textContent).toContain('No entries of this type with this actor.');
  });

  it("a right-click on a card leaves the browser's menu alone (the page has no entry menu)", async () => {
    await render(page);
    const event = new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 5, clientY: 5 });
    el().querySelector('app-library-item')!.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(false);
  });

  it('a hidden or missing actor is just not found', async () => {
    await render(null);
    expect(el().textContent).toContain("This actor doesn't exist.");
  });

  it('sets the picture here too and loads the page again', async () => {
    await render(page);
    fixture.componentInstance.changePicture('https://example.org/a.jpg');
    const put = http.expectOne('/api/people/p1/picture');
    expect(put.request.body).toEqual({ pictureUrl: 'https://example.org/a.jpg' });
    put.flush({ ...page.person, pictureUrl: 'https://example.org/a.jpg' });
    http.expectOne('/api/people/p1/entries').flush({ ...page, person: { ...page.person, pictureUrl: 'https://example.org/a.jpg' } });
    await fixture.whenStable();
    expect(el().querySelector('img.picture')?.getAttribute('src')).toBe('https://example.org/a.jpg');
  });

  it('the picture actions sit behind the ellipsis at the right end, not beside the picture', async () => {
    await render({ ...page, person: { ...page.person, pictureUrl: 'https://example.org/a.jpg' } });
    expect(el().querySelector('.picture-actions')).toBeNull();
    (el().querySelector('.head-actions button.more-actions') as HTMLButtonElement).click();
    await fixture.whenStable();
    const items = Array.from(document.querySelectorAll('.mat-mdc-menu-panel [mat-menu-item]')).map((b) => b.textContent?.trim());
    expect(items).toEqual(['Change picture', 'Remove picture']);
    (document.querySelector('.mat-mdc-menu-panel .remove-picture') as HTMLButtonElement).click();
    http.expectOne('/api/people/p1/picture').flush({});
    http.expectOne('/api/people/p1/entries').flush(page);
    await fixture.whenStable();
  });

  it('without a picture the menu offers Add picture, which opens the URL input', async () => {
    await render(page);
    (el().querySelector('.head-actions button.more-actions') as HTMLButtonElement).click();
    await fixture.whenStable();
    const items = Array.from(document.querySelectorAll('.mat-mdc-menu-panel [mat-menu-item]')).map((b) => b.textContent?.trim());
    expect(items).toEqual(['Add picture']);
    (document.querySelector('.mat-mdc-menu-panel .change-picture') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(el().querySelector('app-picture-editor')).not.toBeNull();
  });

  it.runIf(FULL_BUILD)('full build: hides the actor here too', async () => {
    await render({ ...page, person: { ...page.person, hidden: false } as PersonEntries<Entry>['person'] });
    const toggle = el().querySelector('.head-actions button.hide-actor-toggle') as HTMLButtonElement;
    expect(toggle.closest('app-person-options')?.nextElementSibling?.classList.contains('more-actions')).toBe(true);
    toggle.click();
    const patch = http.expectOne('/api/people/p1');
    expect(patch.request.body).toEqual({ hidden: true });
    patch.flush({});
    http.expectOne('/api/people/p1/entries').flush(page);
    await fixture.whenStable();
  });
});
