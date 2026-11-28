import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  linkedSignal,
  output,
  signal,
  untracked,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { Collection } from '../../models/collection.model';
import { createProperties, fittingCollections } from '../../utils/collection-flag';
import { byName, collectionById, descendantIds } from '../../utils/collection-graph';
import {
  CollectionFormValue,
  DESCRIPTION_MAX,
  NAME_MAX,
  nameProblem,
  sameNameNote,
} from '../../utils/collection-form';
import { focusFirstError } from '../../utils/first-error-focus';
import { CollectionFormOptionsComponent } from '../collection-form-options/collection-form-options.component';
import { CollectionPickerComponent } from '../collection-picker/collection-picker.component';

let nextId = 0;

/**
 * The collection form (docs/plan.md → Feature 20 "Edit"), shared by the edit dialog and the add wizard's New collection
 * step: **Name** (required, with a soft, never blocking note "A collection with this name is already in Marvel." from
 * the chosen parents' children), **Description** (4 lines), **In** (chips of the chosen parents with ×, then a picker
 * "Add a parent"; none = "Top level"; the collection itself and its descendants are not offered, and the picker only
 * offers collections that fit, `utils/collection-flag`). Creating (no `collection`) also draws the create options
 * (`collection-form-options`: the full build's Hidden switch, preset and locked by `parent`); an edit has none, a
 * collection's flag is chosen at creation only. Submit checks the name in the browser, then emits the values; the
 * opener's server errors come back as `errors` (field key → message) and show under their rows, the focus going to
 * the first one. Inputs and outputs only.
 */
@Component({
  selector: 'app-collection-form',
  imports: [MatButtonModule, MatIconModule, CollectionPickerComponent, CollectionFormOptionsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-form.component.html',
  styleUrl: './collection-form.component.scss',
})
export class CollectionFormComponent {
  /** The collection being edited; null creates one. */
  readonly collection = input<Collection | null>(null);
  /** Every collection the session sees (the parents to choose from). */
  readonly collections = input<Collection[]>([]);
  /** A new sub-collection: the parent it is created in (chosen at the start, its flag preset and locked). */
  readonly parent = input<Collection | null>(null);
  /** Values to start from instead (the wizard's step reopened with Back). */
  readonly draft = input<CollectionFormValue | null>(null);
  /** A save runs: the submit button waits. */
  readonly busy = input(false);
  /** The server's field errors (key → message) for the last submit. */
  readonly errors = input<Readonly<Record<string, string>>>({});
  readonly submitLabel = input('Save');
  readonly cancelLabel = input('Cancel');
  /** The values the user submitted. */
  readonly submitted = output<CollectionFormValue>();
  readonly cancelled = output<void>();
  /** The values after every change, for a dialog that asks before losing them (step 28.16). */
  readonly edited = output<CollectionFormValue>();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  protected readonly id = `collection-form-${nextId++}`;
  protected readonly nameMax = NAME_MAX;
  protected readonly descriptionMax = DESCRIPTION_MAX;

  private readonly start = computed(() => ({ collection: this.collection(), draft: this.draft(), parent: this.parent() }));
  protected readonly creating = computed(() => this.collection() === null);

  protected readonly name = linkedSignal(() => {
    const { collection, draft } = this.start();
    return draft?.name ?? collection?.name ?? '';
  });
  protected readonly description = linkedSignal(() => {
    const { collection, draft } = this.start();
    return draft?.description ?? collection?.description ?? '';
  });
  protected readonly parentIds = linkedSignal<string[]>(() => {
    const { collection, draft, parent } = this.start();
    return [...(draft?.parentIds ?? collection?.parentIds ?? (parent ? [parent.id] : []))];
  });
  /** The create options' request properties (the flag, full build). */
  protected readonly extras = linkedSignal<Record<string, unknown>>(() => {
    const { collection, draft, parent } = this.start();
    if (collection) return {};
    return draft?.extras ?? createProperties({ kind: 'collection', item: parent });
  });
  /** The picker's text. */
  protected readonly pickerText = signal('');
  /** The name problem found by the last submit, until the name changes. */
  private readonly localNameError = linkedSignal<string, string | null>({ source: this.name, computation: () => null });

  /** What the parents have to fit: the collection being edited, or the options of the new one. */
  private readonly fitting = computed(() =>
    fittingCollections(this.collections(), { kind: 'collection', item: this.collection() ?? this.extras() }),
  );
  protected readonly offered = computed(() => this.fitting());
  protected readonly excluded = computed(() => {
    const own = this.collection();
    return own ? [own.id, ...descendantIds(this.collections(), own.id)] : [];
  });
  protected readonly chosen = computed(() =>
    this.parentIds()
      .map((id) => collectionById(this.collections(), id))
      .filter((c): c is Collection => c !== undefined),
  );
  protected readonly sortedChosen = computed(() => byName(this.chosen()));
  protected readonly sameName = computed(() =>
    sameNameNote(this.collections(), this.name(), this.parentIds(), this.collection()?.id ?? null),
  );

  protected readonly nameError = computed(() => this.localNameError() ?? this.errors()['name'] ?? null);
  protected readonly descriptionError = computed(() => this.errors()['description'] ?? null);
  protected readonly parentsError = computed(() => {
    const key = Object.keys(this.errors()).find((k) => k === 'parentIds' || k.startsWith('parentIds['));
    return key ? this.errors()[key] : null;
  });
  /** An error for something the form has no row for (`members`, `request`, ...). */
  protected readonly generalError = computed(() => {
    const shown = (k: string) => k === 'name' || k === 'description' || k === 'parentIds' || k.startsWith('parentIds[');
    const key = Object.keys(this.errors()).find((k) => !shown(k));
    return key ? this.errors()[key] : null;
  });

  constructor() {
    // a refused submit on the server: the focus goes to the first row with an error
    effect(() => {
      if (Object.keys(this.errors()).length === 0) return;
      untracked(() => this.focusFirst());
    });
  }

  private focusFirst(): void {
    afterNextRender(() => focusFirstError(this.host.nativeElement), { injector: this.injector });
  }

  protected typeName(event: Event): void {
    this.name.set((event.target as HTMLInputElement).value);
    this.edited.emit(this.value());
  }

  protected typeDescription(event: Event): void {
    this.description.set((event.target as HTMLTextAreaElement).value);
    this.edited.emit(this.value());
  }

  /** The form's values as they are now (trimmed). */
  private value(): CollectionFormValue {
    return {
      name: this.name().trim(),
      description: this.description().trim(),
      parentIds: [...this.parentIds()],
      extras: this.creating() ? { ...this.extras() } : {},
    };
  }

  protected addParent(parent: Collection): void {
    if (!this.parentIds().includes(parent.id)) this.parentIds.update((ids) => [...ids, parent.id]);
  }

  protected removeParent(id: string): void {
    this.parentIds.update((ids) => ids.filter((i) => i !== id));
  }

  /** The create options changed: parents that no longer fit the flag are dropped. */
  protected optionsChanged(extras: Record<string, unknown>): void {
    this.extras.set(extras);
    const fits = new Set(this.fitting().map((c) => c.id));
    this.parentIds.update((ids) => ids.filter((id) => fits.has(id)));
  }

  protected submit(): void {
    const problem = nameProblem(this.name());
    if (problem) {
      this.localNameError.set(problem);
      this.focusFirst();
      return;
    }
    this.submitted.emit(this.value());
  }
}
