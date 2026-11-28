import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { RouterLink } from '@angular/router';
import { Collection, CollectionParent } from '../../models/collection.model';
import { memberCountsText } from '../../utils/collection-graph';
import { ClippedTextComponent } from '../clipped-text/clipped-text.component';
import { CollectionCoverComponent } from '../collection-cover/collection-cover.component';
import { CollectionMarkComponent } from '../collection-mark/collection-mark.component';

/**
 * The head of a collection's page (docs/plan.md → Feature 20 "Collection page"): the collage (160 × 240, 110 × 165 on
 * a phone), the name (`h2`, focusable by the page) with the mark, the In chips of its parents (links) or "Top level",
 * "8 members · 3 collections · 5 entries", the description clamped to 3 lines with More / Less, Edit, New
 * sub-collection (step 28.10) and a ⋮ menu with Add to collection… and Delete…. Inputs and outputs only: the page
 * opens the dialogs and makes the calls.
 */
@Component({
  selector: 'app-collection-header',
  imports: [
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    RouterLink,
    ClippedTextComponent,
    CollectionCoverComponent,
    CollectionMarkComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-header.component.html',
  styleUrl: './collection-header.component.scss',
})
export class CollectionHeaderComponent {
  readonly collection = input.required<Collection>();
  /** The parents that are links in the In chips, by name. */
  readonly parents = input<readonly CollectionParent[]>([]);

  readonly edit = output<void>();
  /** New sub-collection: the page opens the add wizard with this collection as the parent. */
  readonly newSubCollection = output<void>();
  readonly addToCollection = output<void>();
  readonly delete = output<void>();

  protected readonly countsText = computed(() => memberCountsText(this.collection()));
  protected readonly expanded = signal(false);
  protected readonly descriptionCut = signal(false);
}
