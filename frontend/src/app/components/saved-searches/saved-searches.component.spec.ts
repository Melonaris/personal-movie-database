import { ComponentFixture, TestBed } from '@angular/core/testing';
import { SavedSearch } from '../../models/search.model';
import { SavedSearchesComponent } from './saved-searches.component';

describe('SavedSearchesComponent', () => {
  let fixture: ComponentFixture<SavedSearchesComponent>;
  const SAVED: SavedSearch[] = [
    { id: 'a', name: 'First' },
    { id: 'b', name: 'Second' },
  ];

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [SavedSearchesComponent] });
    fixture = TestBed.createComponent(SavedSearchesComponent);
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const saveButton = () => el().querySelector('.saved-save') as HTMLButtonElement;

  function type(text: string): void {
    const input = el().querySelector('.saved-name') as HTMLInputElement;
    input.value = text;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  it('says so when there are none', () => {
    fixture.detectChanges();
    expect(el().querySelector('.saved-empty')).not.toBeNull();
    expect(el().querySelectorAll('.saved-row').length).toBe(0);
  });

  it('emits the saved search to load or delete', () => {
    fixture.componentRef.setInput('searches', SAVED);
    fixture.detectChanges();
    const loaded: SavedSearch[] = [];
    const removed: SavedSearch[] = [];
    fixture.componentInstance.load.subscribe((s) => loaded.push(s));
    fixture.componentInstance.remove.subscribe((s) => removed.push(s));
    (el().querySelectorAll('.saved-load')[1] as HTMLButtonElement).click();
    (el().querySelectorAll('.saved-remove')[0] as HTMLButtonElement).click();
    expect(loaded).toEqual([SAVED[1]]);
    expect(removed).toEqual([SAVED[0]]);
  });

  it('emits the trimmed name to save and clears the box; a blank name cannot be saved', () => {
    fixture.detectChanges();
    const names: string[] = [];
    fixture.componentInstance.save.subscribe((n) => names.push(n));
    type('   ');
    expect(saveButton().disabled).toBe(true);
    type('  Old dramas ');
    expect(saveButton().disabled).toBe(false);
    saveButton().click();
    expect(names).toEqual(['Old dramas']);
    fixture.detectChanges();
    expect((el().querySelector('.saved-name') as HTMLInputElement).value).toBe('');
  });
});
