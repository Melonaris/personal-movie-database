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
      { entry: { ...normalEntry('e2', 'The Show'), releaseDate: undefined }, roles: [{ id: 'r3', voice: false, episodeCount: 3 }] },
    ],
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [PersonPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: 'p1' }) } } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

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

  it("lists the actor's entries with the roles, each linking to its entry", async () => {
    await render(page);
    expect(el().querySelector('h2')?.textContent).toContain('Peter Sellers');
    const links = Array.from(el().querySelectorAll('a[data-entry]'));
    expect(links.map((a) => a.getAttribute('href'))).toEqual(['/entries/e1', '/entries/e2']);
    expect(links[0].textContent).toContain('Dr. Strangelove (1964)');
    expect(links[0].textContent).toContain('as Mandrake');
    expect(links[0].textContent).toContain('as Dr. Strangelove · voice');
    expect(links[1].textContent).toContain('no character · 3 episodes');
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

  it.runIf(FULL_BUILD)('full build: hides the actor here too', async () => {
    await render({ ...page, person: { ...page.person, hidden: false } as PersonEntries<Entry>['person'] });
    (el().querySelector('.hide-actor button') as HTMLButtonElement).click();
    const patch = http.expectOne('/api/people/p1');
    expect(patch.request.body).toEqual({ hidden: true });
    patch.flush({});
    http.expectOne('/api/people/p1/entries').flush(page);
    await fixture.whenStable();
  });
});
