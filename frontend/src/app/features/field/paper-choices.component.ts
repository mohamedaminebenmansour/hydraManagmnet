import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { PAPERS, Choice, PaperKind, SiteEntry } from '@app/core/models/site-entry.model';
import { serverMessage } from '@app/core/services/bank.service';
import { SiteEntryService } from '@app/core/services/site-entry.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';

/** T148 (docs/modules/field/papiers.md PA3, PA5): the paper proves something already typed, or it is another kind of paper. */
@Component({
  selector: 'app-paper-choices',
  imports: [ButtonComponent, FieldComponent, IconComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (joins().length) {
      <details>
        <summary>{{ entry().paperKind === 'INVOICE' ? 'Cette facture est déjà saisie' : 'Cette livraison est déjà saisie' }}</summary>
        <hydra-field [label]="entry().paperKind === 'INVOICE' ? 'Facture' : 'Réception'" for="pc-j" help="Le papier rejoint ce qui est déjà saisi. Rien n'est compté deux fois.">
          <hydra-pick inputId="pc-j" [options]="options()" [chosen]="chosen()?.label ?? ''" placeholder="N° ou fournisseur" (picked)="chosen.set($event)" />
        </hydra-field>
        <hydra-button icon="ok" label="Joindre ce papier" [disabled]="!chosen()" why="Choisissez à quoi joindre ce papier." [busy]="busy()" (press)="joined.emit(chosen()!.id)" />
      </details>
    }
    <details>
      <summary>Ce n'est pas le bon type</summary>
      <p>C'est plutôt :</p>
      <div class="kinds">
        @for (k of others(); track k) { <hydra-button [label]="words[k]" [busy]="changing()" (press)="change(k)" /> }
      </div>
      <p class="hint">Le papier passe à la personne qui s'en occupe.</p>
    </details>
    @if (said()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ said() }}</p> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-2); margin-top: var(--hy-4); padding-top: var(--hy-3); border-top: 1px solid var(--hy-line); }
    details[open] { display: grid; gap: var(--hy-3); }
    summary { min-height: var(--hy-touch); align-content: center; color: var(--hy-brand); font-weight: 600; cursor: pointer; }
    summary:focus-visible { outline: 3px solid var(--hy-focus); }
    hydra-field { margin-bottom: var(--hy-3); }
    p { margin: 0 0 var(--hy-2); }
    .kinds { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .hint { margin-top: var(--hy-2); color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .bad { color: var(--hy-bad); font-weight: 600; }
  `,
})
export class PaperChoicesComponent {
  private readonly entries = inject(SiteEntryService);
  readonly entry = input.required<SiteEntry>();
  readonly joins = input<Choice[]>([]);
  readonly busy = input(false);
  /** The invoice or the receipt this paper proves. */
  readonly joined = output<string>();
  /** The paper is now of another kind: this person may not see it any more. */
  readonly moved = output<void>();

  protected readonly words = PAPERS;
  protected readonly chosen = signal<PickOption | null>(null);
  protected readonly changing = signal(false);
  protected readonly said = signal('');
  protected readonly options = computed<PickOption[]>(() => this.joins());
  protected readonly others = computed(() => (Object.keys(PAPERS) as PaperKind[]).filter(k => k !== this.entry().paperKind));

  protected change(kind: PaperKind): void {
    this.changing.set(true);
    this.said.set('');
    this.entries.paperKind(this.entry().id, kind).subscribe({
      next: () => { this.changing.set(false); this.moved.emit(); },
      error: err => { this.changing.set(false); this.said.set(serverMessage(err, 'Pas enregistré. Réessayez dans un instant.')); },
    });
  }
}
