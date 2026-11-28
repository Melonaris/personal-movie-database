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
  untracked,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { Collection } from '../../models/collection.model';
import { createProperties } from '../../utils/collection-flag';
import {
  CollectionFormValue,
  DESCRIPTION_MAX,
  NAME_MAX,
  nameProblem,
  sameNameNote,
} from '../../utils/collection-form';
import { focusFirstError } from '../../utils/first-error-focus';
import { CollectionFormOptionsComponent } from '../collection-form-options/collection-form-options.component';

let nextId = 0;

/**
 * The collection form (docs/plan.md → Feature 20 "Edit"), shared by the edit dialog and the add wizard's New collection
 * step: **Name** (required, with a soft, never blocking note "A collection with this name is already in Marvel." from
 * the parent's children), **Description** (4 lines). No parent field (step 28.16, the user: a collection gets a parent
 * only from inside the parent): a new sub-collection shows "In Marvel" (`parent`) and is created there; an edit keeps
 * the collection's parents as they are. Creating (no `collection`) also draws the create options
 * (`collection-form-options`: the full build's Hidden switch, preset and locked by `parent`); an edit has none, a
 * collection's flag is chosen at creation only. Submit checks the name in the browser, then emits the values; the
 * opener's server errors come back as `errors` (field key → message) and show under their rows, the focus going to
 * the first one. Inputs and outputs only.
 */
@Component({
  selector: 'app-collection-form',
  imports: [MatButtonModule, MatIconModule, CollectionFormOptionsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-form.component.html',
  styleUrl: './collection-form.component.scss',
})
export class CollectionFormComponent {
  /** The collection being edited; null creates one. */
  readonly collection = input<Collection | null>(null);
  /** Every collection the session sees (for the same-name note). */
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
  /** The parents: an edit's own (never changed here), a new sub-collection's parent, or none (top level). */
  private readonly parentIds = linkedSignal<string[]>(() => {
    const { collection, draft, parent } = this.start();
    return [...(draft?.parentIds ?? collection?.parentIds ?? (parent ? [parent.id] : []))];
  });
  /** The create options' request properties (the flag, full build). */
  protected readonly extras = linkedSignal<Record<string, unknown>>(() => {
    const { collection, draft, parent } = this.start();
    if (collection) return {};
    return draft?.extras ?? createProperties({ kind: 'collection', item: parent });
  });
  /** The name problem found by the last submit, until the name changes. */
  private readonly localNameError = linkedSignal<string, string | null>({ source: this.name, computation: () => null });

  protected readonly sameName = computed(() =>
    sameNameNote(this.collections(), this.name(), this.parentIds(), this.collection()?.id ?? null),
  );

  protected readonly nameError = computed(() => this.localNameError() ?? this.errors()['name'] ?? null);
  protected readonly descriptionError = computed(() => this.errors()['description'] ?? null);
  /** An error for something the form has no row for (`members`, `parentIds`, `request`, ...). */
  protected readonly generalError = computed(() => {
    const shown = (k: string) => k === 'name' || k === 'description';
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

  /** The create options changed (a new sub-collection's flag is locked to its parent's, so no parent can misfit). */
  protected optionsChanged(extras: Record<string, unknown>): void {
    this.extras.set(extras);
    this.edited.emit(this.value());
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
