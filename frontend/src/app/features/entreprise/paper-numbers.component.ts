import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { PaperNumber, PaperSettingsService } from '@app/core/services/paper-settings.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T456 (docs/modules/platform/deux-entreprises.md DE3): the look of the number of each paper, beside the logo. */
@Component({
  selector: 'app-paper-numbers',
  imports: [ErrorComponent, FieldComponent, LoadingComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire les numéros." (retry)="load()" /> }
    @else if (numbers().length) {
      <section aria-labelledby="ps-numbers">
        <h2 id="ps-numbers">Numéro de chaque papier</h2>
        <p>Gardez {{ '{' }}ANNEE{{ '}' }} et {{ '{' }}NUMERO{{ '}' }}. Sur un bon de commande, {{ '{' }}CHANTIER{{ '}' }} écrit le code du chantier. Le compteur continue ; les anciens numéros ne changent pas.</p>
        <ul>
          @for (n of numbers(); track n.type) {
            <li>
              <hydra-field [label]="n.label" [for]="'ps-n-' + n.type"><input #p class="hy-input" maxlength="60" [id]="'ps-n-' + n.type" [value]="n.pattern" [attr.list]="'ps-l-' + n.type" (change)="saveNumber(n, p)" /></hydra-field>
              <datalist [id]="'ps-l-' + n.type">@for (c of n.choices; track c) { <option [value]="c"></option> }</datalist>
              <span>Exemple : <strong>{{ n.example }}</strong></span>
            </li>
          }
        </ul>
      </section>
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host, section { display: grid; gap: var(--hy-4); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: 0; color: var(--hy-ink-2); max-width: 70ch; }
    ul { display: grid; gap: var(--hy-4); margin: 0; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); align-items: end; gap: var(--hy-3); }
    li span { min-height: var(--hy-touch); display: flex; align-items: center; gap: var(--hy-1); overflow-wrap: anywhere; }
    @media (max-width: 600px) { li { grid-template-columns: minmax(0, 1fr); } li span { min-height: 0; } }
  `,
})
export class PaperNumbersComponent {
  private readonly api = inject(PaperSettingsService);
  private readonly msgs = inject(MessageService);
  protected readonly numbers = signal<PaperNumber[]>([]);
  protected readonly failed = signal(false);

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.numbers().subscribe({ next: n => this.numbers.set(n), error: () => this.failed.set(true) });
  }

  protected saveNumber(n: PaperNumber, box: HTMLInputElement): void {
    this.api.saveNumber(n.type, box.value).subscribe({
      next: saved => { this.numbers.update(all => all.map(x => (x.type === saved.type ? saved : x))); this.msgs.add({ severity: 'success', summary: `${n.label} : ${saved.example}` }); },
      error: e => { box.value = n.pattern; this.fail(serverMessage(e, 'Réessayez.')); },
    });
  }

  private fail(detail: string): void { this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail, life: 10000 }); }
}
