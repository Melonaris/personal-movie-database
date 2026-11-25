import { ChangeDetectionStrategy, Component, computed, input, model, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { FieldDef } from '../../models/field.model';
import { Suggestion } from '../../models/label.model';
import { GroupOp, QueryCondition, QueryGroup, QueryNode } from '../../models/search.model';
import { MAX_DEPTH, newCondition, newGroup, withChild } from '../../utils/search-query';
import { SegmentedOption } from '../segmented-control/segmented-control.component';
import { QueryConditionComponent } from '../query-condition/query-condition.component';

/** A tag or genre value is being typed in a condition of this field. */
export interface LabelSearch {
  field: string;
  q: string;
}

/**
 * One AND / OR group of the query builder, recursive: its children are conditions and nested groups. Every change
 * produces a new group object (`groupChange`), so the page holds the whole query in one signal. Inputs and outputs
 * only; tag and genre suggestions come in per field key through `suggestions`.
 */
@Component({
  selector: 'app-query-group',
  imports: [MatButtonModule, MatIconModule, QueryConditionComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './query-group.component.html',
  styleUrl: './query-group.component.scss',
})
export class QueryGroupComponent {
  readonly group = model.required<QueryGroup>();
  readonly fields = input.required<FieldDef[]>();
  /** Field key → suggestions for tag / genre / actor values. */
  readonly suggestions = input<Record<string, Suggestion[]>>({});
  /** The field keys whose suggestions are actors, with the picture on request (review R55b). */
  readonly pictureFields = input<readonly string[]>([]);
  /** Condition id → the backend's rejection of it in the last search (for the whole tree; passed down). */
  readonly errors = input<Record<number, string>>({});
  /** 1 for the root group. */
  readonly depth = input(1);
  /** Only nested groups can be removed. */
  readonly remove = output<void>();
  readonly labelSearch = output<LabelSearch>();

  /** A nested group's conditions must stay within the backend's depth limit. */
  protected readonly canAddGroup = computed(() => this.depth() + 2 <= MAX_DEPTH);

  /** AND / OR only means something with two or more conditions or groups on this level. */
  protected readonly combinable = computed(() => this.group().children.length > 1);

  protected readonly opOptions: SegmentedOption<GroupOp>[] = [
    { value: 'AND', label: 'AND' },
    { value: 'OR', label: 'OR' },
  ];

  setOp(op: GroupOp): void {
    this.group.update((g) => ({ ...g, op }));
  }

  addCondition(): void {
    this.group.update((g) => ({ ...g, children: [...g.children, newCondition()] }));
  }

  addGroup(): void {
    this.group.update((g) => ({ ...g, children: [...g.children, newGroup(g.op === 'AND' ? 'OR' : 'AND', [newCondition()])] }));
  }

  replace(index: number, child: QueryNode): void {
    this.group.update((g) => withChild(g, index, child));
  }

  removeAt(index: number): void {
    this.group.update((g) => withChild(g, index, null));
  }

  protected suggestionsFor(c: QueryCondition): Suggestion[] {
    return (c.field && this.suggestions()[c.field]) || [];
  }

  protected searchLabels(c: QueryCondition, q: string): void {
    if (c.field) {
      this.labelSearch.emit({ field: c.field, q });
    }
  }
}
