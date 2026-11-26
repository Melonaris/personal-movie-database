import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { ProgressDialogComponent, ProgressDialogData } from './progress-dialog.component';

const SEASONS = [
  { seasonNumber: 1, episodeCount: 9 },
  { seasonNumber: 2, episodeCount: 10 },
  { seasonNumber: 3, episodeCount: 8 },
];

describe('ProgressDialogComponent', () => {
  let fixture: ComponentFixture<ProgressDialogComponent>;
  const close = vi.fn();

  async function render(data: ProgressDialogData) {
    close.mockReset();
    TestBed.configureTestingModule({
      providers: [
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: { close } },
      ],
    });
    fixture = TestBed.createComponent(ProgressDialogComponent);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const season = () => el().querySelector('input.season') as HTMLInputElement;
  const episode = () => el().querySelector('input.episode') as HTMLInputElement;
  const problem = () => el().querySelector('.problem')?.textContent?.trim();
  async function type(input: HTMLInputElement, value: string) {
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }
  async function save() {
    (el().querySelector('button.save') as HTMLButtonElement).click();
    await fixture.whenStable();
  }

  it('shows the title, the position and the seasons, with the inputs prefilled', async () => {
    await render({ title: 'Severance', at: { season: 2, episode: 4 }, seasons: SEASONS });
    expect(el().querySelector('.heading')?.textContent).toBe('Update progress');
    expect(el().querySelector('.summary')?.textContent).toBe('Severance · now at S2 E4 · 3 seasons');
    expect(season().value).toBe('2');
    expect(episode().value).toBe('4');
    expect(el().querySelector('button.cancel')?.textContent?.trim()).toBe('Cancel');
    expect(el().querySelector('button.save')?.textContent?.trim()).toBe('Save');
  });

  it('saves a position that exists', async () => {
    await render({ title: 'Severance', at: { season: 2, episode: 4 }, seasons: SEASONS });
    await type(season(), '3');
    await type(episode(), '8');
    await save();
    expect(close).toHaveBeenCalledWith({ season: 3, episode: 8 });
  });

  it('refuses a season that does not exist and an episode that does not', async () => {
    await render({ title: 'Severance', at: { season: 2, episode: 4 }, seasons: SEASONS });
    await type(season(), '4');
    await save();
    expect(problem()).toBe('Season 4 does not exist. This show has 3 seasons.');
    expect(season().getAttribute('aria-invalid')).toBe('true');
    expect(close).not.toHaveBeenCalled();
    await type(season(), '2');
    await type(episode(), '11');
    expect(problem()).toBe('Season 2 has 10 episodes. Enter an episode from 1 to 10.');
    await type(episode(), '10');
    expect(problem()).toBeUndefined();
    await save();
    expect(close).toHaveBeenCalledWith({ season: 2, episode: 10 });
  });

  it('starts at S1 E1 without a position, and Cancel closes without a result', async () => {
    await render({ title: 'Severance', at: null, seasons: [] });
    expect(el().querySelector('.summary')?.textContent).toBe('Severance');
    expect(season().value).toBe('1');
    (el().querySelector('button.cancel') as HTMLButtonElement).click();
    expect(close).toHaveBeenCalledWith();
  });
});
