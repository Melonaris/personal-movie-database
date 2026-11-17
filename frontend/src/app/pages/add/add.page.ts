import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { Router } from '@angular/router';
import { EntryFormComponent, LabelSearch } from '../../components/entry-form/entry-form.component';
import { EntryRequest, FieldErrors } from '../../models/entry.model';
import { EntryType } from '../../models/field.model';
import { Label } from '../../models/label.model';
import { EntryService } from '../../services/entry.service';
import { FieldService } from '../../services/field.service';
import { LabelService } from '../../services/label.service';
import { errorsOf } from '../../utils/field-values';

/**
 * Manual add: pick movie or series, then fill the generated form. (Step 4 puts the TMDB stepper in front of this.)
 */
@Component({
  selector: 'app-add-page',
  imports: [MatButtonToggleModule, EntryFormComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './add.page.html',
  styleUrl: './add.page.scss',
})
export class AddPage implements OnInit {
  private readonly entries = inject(EntryService);
  private readonly fieldService = inject(FieldService);
  private readonly labelService = inject(LabelService);
  private readonly router = inject(Router);

  readonly type = signal<EntryType>('MOVIE');
  readonly errors = signal<FieldErrors>({});
  readonly busy = signal(false);
  readonly tagSuggestions = signal<Label[]>([]);
  readonly genreSuggestions = signal<Label[]>([]);
  protected readonly fields = this.fieldService.fields;
  /** The hide toggle exists only for full-mode sessions (the field list has `hidden`). */
  protected readonly hiddenDefault = computed(() => (this.fieldService.canHide() ? false : undefined));

  ngOnInit(): void {
    this.fieldService.load().subscribe({ error: () => undefined });
  }

  create(request: EntryRequest): void {
    this.busy.set(true);
    this.entries.create(request).subscribe({
      next: (e) => void this.router.navigate(['/entries', e.id]),
      error: (err: unknown) => {
        this.busy.set(false);
        this.errors.set(errorsOf(err));
      },
    });
  }

  searchLabels(search: LabelSearch): void {
    const target = search.kind === 'tag' ? this.tagSuggestions : this.genreSuggestions;
    this.labelService.search(search.kind, search.query).subscribe({ next: (list) => target.set(list), error: () => undefined });
  }

  back(): void {
    void this.router.navigateByUrl('/');
  }
}
