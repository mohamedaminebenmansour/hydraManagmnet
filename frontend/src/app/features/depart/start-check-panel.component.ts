import { ChangeDetectionStrategy, Component, DestroyRef, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { moneyCell } from '@app/shared/list/grid.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StartingBalance, StartingBalanceApi, pageOf } from './starting-balance.api';
import { FACT_KINDS } from './starting-balance-words';

/** T118 (SV2 to SV5) « Solde de départ »: its amounts, the paper to take, and one line to say which paper was read. One balance at a time, on purpose. */
@Component({
  selector: 'app-start-check-panel',
  imports: [ButtonComponent, FieldComponent, IconComponent, PanelComponent, ReasonButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Solde de départ" [(open)]="open" [dirty]="!!proof().trim()">
      @if (one(); as b) {
        <div class="body">
          <p><strong>{{ b.name }}</strong><small>{{ kinds[b.kind].label + (b.project ? ', ' + b.project : '') + (b.asOf ? ', situation au ' + date(b.asOf) : '') }}</small></p>
          <dl>@for (f of b.facts; track f.label) { <dt>{{ f.label }}</dt><dd>{{ money(f.amount) }} TND</dd> }</dl>
          <p class="hint">Saisi par {{ b.typedBy ?? '—' }} le {{ date(b.typedAt) }}.</p>
          @if (b.checked) {
            <p class="ok"><hydra-icon name="ok" /> Vérifié par {{ b.checkedBy }} le {{ date(b.checkedAt!) }}, avec : {{ b.proof }}</p>
            @if (b.mayUndo) { <hydra-reason-button inputId="start-why" label="Remettre « non vérifié »" ask="Pourquoi ?" icon="redo" [busy]="busy()" (confirmed)="undo(b, $event)" /> }
          } @else if (b.mayCheck) {
            <p>Prenez {{ kinds[b.kind].paper }}. Comparez chaque montant.</p>
            <hydra-field label="Quel papier avez-vous regardé ?" for="start-proof">
              <input #p id="start-proof" class="hy-input" maxlength="300" placeholder="Exemple : attachement n°4 signé le 30/11" [value]="proof()" (input)="proof.set(p.value)" />
            </hydra-field>
          } @else { <p class="wait"><hydra-icon name="waiting" /> Une autre personne doit le vérifier : pas celle qui l'a saisi.</p> }
          @if (link) { <div><hydra-button kind="quiet" icon="open" label="Un montant est faux ? Le corriger" [link]="to(b)" /></div> }
          @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
        </div>
      }
      @if (one()?.mayCheck) { <hydra-button foot kind="main" icon="ok" label="Les montants sont justes" [busy]="busy()" [disabled]="proof().trim().length < 3" why="Dites avec quoi vous avez comparé." (press)="check(one()!)" /> }
    </hydra-panel>
  `,
  styles: `
    .body { display: grid; gap: var(--hy-4); }
    p, dl, dd { margin: 0; }
    small { display: block; }
    small, .hint, dt { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    dl { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: var(--hy-2) var(--hy-4); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    dt { font-size: var(--hy-text); }
    dd { font-weight: 700; text-align: end; font-variant-numeric: tabular-nums; }
    .ok, .wait, .bad { display: flex; gap: var(--hy-2); align-items: flex-start; font-weight: 600; }
    .ok { color: var(--hy-ok); }
    .wait { color: var(--hy-wait); }
    .bad { color: var(--hy-bad); }
  `,
})
export class StartCheckPanelComponent {
  readonly changed = output<void>();
  private readonly api = inject(StartingBalanceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  protected readonly open = signal(false);
  protected readonly one = signal<StartingBalance | null>(null);
  protected readonly proof = signal('');
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  /** false when the panel is opened from the page of the contract itself. */
  protected link = true;
  protected readonly kinds = FACT_KINDS;
  protected readonly date = dateText;
  protected readonly money = moneyCell;
  protected readonly to = pageOf;

  show(b: StartingBalance, link = true): void {
    this.link = link;
    this.proof.set('');
    this.problem.set('');
    this.one.set(b);
    this.open.set(true);
  }

  protected check(b: StartingBalance): void { this.send(this.api.check(b, this.proof().trim()), 'Solde vérifié'); }
  protected undo(b: StartingBalance, reason: string): void { this.send(this.api.undo(b, reason), 'Solde remis « non vérifié »'); }

  private send(call: Observable<void>, done: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: done }); this.changed.emit(); },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Rien n\'est changé. Réessayez dans un instant.')); },
    });
  }
}
