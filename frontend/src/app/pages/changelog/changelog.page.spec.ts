import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ChangelogVersion } from '../../models/changelog.model';
import { ChangelogPage } from './changelog.page';

describe('ChangelogPage', () => {
  let fixture: ComponentFixture<ChangelogPage>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;
  const texts = (selector: string) => [...el().querySelectorAll(selector)].map((e) => e.textContent?.replace(/\s+/g, ' ').trim());

  const VERSIONS: ChangelogVersion[] = [
    { version: '1.4.1', date: '', sections: [{ title: 'Fixed', items: ['A later fix'] }] },
    {
      version: '1.4.0',
      date: '2026-12-06',
      sections: [
        { title: 'Added', items: ['The changelog page', 'Another feature'] },
        { title: 'Fixed', items: ['A fix'] },
      ],
    },
  ];

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [ChangelogPage], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ChangelogPage);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('shows a loading text until the changelog has arrived', () => {
    expect(el().querySelector('.loading')).not.toBeNull();
    http.expectOne('/api/changelog').flush(VERSIONS);
    fixture.detectChanges();
    expect(el().querySelector('.loading')).toBeNull();
  });

  it('shows every version with its date, sections and entries, newest first as the server sends them', () => {
    http.expectOne('/api/changelog').flush(VERSIONS);
    fixture.detectChanges();
    expect(texts('section.version h3')).toEqual(['v1.4.1', 'v1.4.0 2026-12-06']);
    const released = el().querySelectorAll('section.version')[1];
    expect([...released.querySelectorAll('h4')].map((h) => h.textContent?.trim())).toEqual(['Added', 'Fixed']);
    expect([...released.querySelectorAll('li')].map((li) => li.textContent?.trim())).toEqual([
      'The changelog page',
      'Another feature',
      'A fix',
    ]);
    // each version is a region named by its heading
    const heading = released.querySelector('h3')!;
    expect(released.getAttribute('aria-labelledby')).toBe(heading.id);
    expect(el().querySelector('.error')).toBeNull();
  });

  it('says so when there are no versions', () => {
    http.expectOne('/api/changelog').flush([]);
    fixture.detectChanges();
    expect(el().querySelector('.empty')?.textContent).toContain('No changes listed yet.');
  });

  it('shows a friendly message when the changelog cannot be loaded', () => {
    http.expectOne('/api/changelog').flush(null, { status: 404, statusText: 'Not Found' });
    fixture.detectChanges();
    const error = el().querySelector('.error[role="alert"]');
    expect(error?.textContent).toContain('Could not load the changelog.');
    expect(el().querySelector('section.version')).toBeNull();
    expect(el().querySelector('.loading')).toBeNull();
  });
});
