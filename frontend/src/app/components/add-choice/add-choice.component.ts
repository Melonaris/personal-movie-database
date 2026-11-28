import { ChangeDetectionStrategy, Component, output } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';

/**
 * The add wizard's choice (step 28.10, plan.md → Feature 20 "Add dialog: a wizard"): three large buttons, One entry,
 * Several entries and A collection, each with one line of explanation. The heading above them belongs to the dialog,
 * which moves the focus to it. Outputs only.
 */
@Component({
  selector: 'app-add-choice',
  imports: [MatIconModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './add-choice.component.html',
  styleUrl: './add-choice.component.scss',
})
export class AddChoiceComponent {
  readonly oneChosen = output<void>();
  readonly severalChosen = output<void>();
  readonly collectionChosen = output<void>();
}
