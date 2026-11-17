import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { Router } from '@angular/router';
import { EntryType } from '../fields/field.model';
import { FieldService } from '../fields/field.service';
import { EntryFormComponent } from '../entries/entry-form.component';
import { EntryWrite, FieldErrors } from '../entries/entry.model';
import { EntryService } from '../entries/entry.service';
import { errorsOf } from './detail.page';

/**
 * Manual add: pick movie or series, then fill the generated form. (Step 4 puts the TMDB stepper in front of this.)
 */
@Component({
  selector: 'app-add-page',
  imports: [MatButtonToggleModule, EntryFormComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Add</h2>
    <mat-button-toggle-group [value]="type()" (change)="type.set($event.value)" aria-label="Type">
      <mat-button-toggle value="MOVIE">Movie</mat-button-toggle>
      <mat-button-toggle value="SERIES">Series</mat-button-toggle>
    </mat-button-toggle-group>
    <p class="hint">Fill in every field or tick "Unknown", so the new entry starts without a task.</p>
    <app-entry-form
      [type]="type()"
      [creating]="true"
      [hidden]="hiddenDefault()"
      [serverErrors]="errors()"
      [busy]="busy()"
      (saved)="create($event)"
      (cancelled)="back()"
    />
  `,
  styles: `
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class AddPage implements OnInit {
  private readonly entries = inject(EntryService);
  private readonly fieldService = inject(FieldService);
  private readonly router = inject(Router);

  readonly type = signal<EntryType>('MOVIE');
  readonly errors = signal<FieldErrors>({});
  readonly busy = signal(false);
  /** The hide toggle exists only for full-mode sessions (the field list has `hidden`). */
  protected readonly hiddenDefault = computed(() => (this.fieldService.canHide() ? false : undefined));

  ngOnInit(): void {
    this.fieldService.load().subscribe({ error: () => undefined });
  }

  create(write: EntryWrite): void {
    this.busy.set(true);
    this.entries.create(write).subscribe({
      next: (e) => void this.router.navigate(['/entries', e.id]),
      error: (err: unknown) => {
        this.busy.set(false);
        this.errors.set(errorsOf(err));
      },
    });
  }

  back(): void {
    void this.router.navigateByUrl('/');
  }
}
