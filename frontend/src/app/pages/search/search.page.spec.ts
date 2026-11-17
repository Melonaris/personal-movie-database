import { TestBed } from '@angular/core/testing';
import { SearchPage } from './search.page';

describe('SearchPage', () => {
  it('renders the placeholder', async () => {
    const fixture = TestBed.createComponent(SearchPage);
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Not implemented yet');
  });
});
