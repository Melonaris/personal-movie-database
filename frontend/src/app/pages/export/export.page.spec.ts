import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ExportPage } from './export.page';

describe('ExportPage', () => {
  let fixture: ComponentFixture<ExportPage>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;
  const button = () => el().querySelector('button.download') as HTMLButtonElement;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [ExportPage], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ExportPage);
    fixture.detectChanges();
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  it("saves the export file under the user's local date", () => {
    // 00:30 local time: in Central Europe still the previous day in UTC
    vi.setSystemTime(new Date(2026, 0, 2, 0, 30));
    const save = vi.fn();
    fixture.componentInstance.save = save;
    button().click();
    fixture.detectChanges();
    expect(button().disabled).toBe(true);
    http.expectOne('/api/export').flush(new Blob(['{}']));
    fixture.detectChanges();
    expect(save).toHaveBeenCalledOnce();
    expect(save.mock.calls[0][0]).toBeInstanceOf(Blob);
    expect(save.mock.calls[0][1]).toBe('pmdb-export-2026-01-02.json');
    expect(button().disabled).toBe(false);
  });

  it('shows an error and saves nothing when the export fails', () => {
    const save = vi.fn();
    fixture.componentInstance.save = save;
    button().click();
    http.expectOne('/api/export').flush(new Blob([]), { status: 500, statusText: 'Server Error' });
    fixture.detectChanges();
    expect(save).not.toHaveBeenCalled();
    expect(el().querySelector('.error')).not.toBeNull();
    expect(button().disabled).toBe(false);
  });
});
