import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component';
import { dateText } from '@app/shared/forms/date-text';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { Detail, SubcontractApi } from './subcontract.api';
import { rateText } from './subcontract-words';

/**
 * T443 (docs/modules/subcontract/retenue-rendue.md RR2 to RR6): a retention that someone asked to give back: the amount, the part done, the paper, the day of the contract.
 * The gérant answers here, one press; who asked takes it back.
 */
@Component({
  selector: 'app-retention-ask',
  imports: [ButtonComponent, DocumentFileActionsComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (ask(); as a) {
      @if (a.status === 'OPEN') {
        <section class="ask" aria-label="Retenue à rendre">
          <h2><hydra-icon name="waiting" /> Rendre la retenue de garantie : {{ money(a.amount) }}</h2>
          <p>{{ a.askedBy }} le demande. {{ paper() }}@if (a.reason) { : « {{ a.reason }} » }. Rien n'est à payer avant la réponse du gérant.</p>
          @if (a.documentId) { <app-document-file-actions [documentId]="a.documentId" [autoLoadLatest]="true" /> } @else { <p class="wait">Aucun fichier joint.</p> }
          @if (state().notFinished) { <p class="wait"><hydra-icon name="late" /> {{ state().notFinished }}</p> } @else { <p>Le contrat est fait à {{ percent() }}.</p> }
          @if (state().backOn) { <p>Le contrat dit de la rendre le {{ day(state().backOn!) }}.</p> }
          <div class="acts">
            @if (a.mayDecide) {
              <hydra-button kind="main" icon="approve" label="Confirmer : rendre la retenue" [busy]="busy() === 'confirm'" (press)="send('confirm')" />
              <hydra-button icon="refused" label="Refuser" [busy]="busy() === 'refuse'" (press)="refuse()" />
            }
            @if (a.mine) { <hydra-button kind="quiet" icon="redo" label="Retirer ma demande" [busy]="busy() === 'withdraw'" (press)="send('withdraw')" /> }
          </div>
        </section>
      } @else if (a.status === 'REFUSED') {
        <p class="line"><hydra-icon name="refused" /> Retenue gardée : {{ a.decidedBy }} a refusé de la rendre le {{ day(a.decidedAt!.slice(0, 10)) }} : « {{ a.answer }} ».</p>
      } @else if (a.status === 'GIVEN' && state().backOn) {
        <p class="line"><hydra-icon name="month" /> Retenue à rendre le {{ day(state().backOn!) }}, comme le dit le contrat.</p>
      }
    }
  `,
  styles: `
    .ask { display: grid; gap: var(--hy-2); margin-bottom: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-wait); border-radius: var(--hy-r); background: var(--hy-wait-soft); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: 0; }
    .wait { color: var(--hy-wait); font-weight: 600; }
    .line { margin-bottom: var(--hy-3); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class RetentionAskComponent {
  private readonly api = inject(SubcontractApi);
  private readonly asker = inject(AskService);
  private readonly msgs = inject(MessageService);
  readonly detail = input.required<Detail>();
  readonly answered = output<void>();
  protected readonly busy = signal('');
  protected readonly state = computed(() => this.detail().retention!);
  protected readonly ask = computed(() => this.detail().retention?.last ?? null);
  protected readonly percent = computed(() => rateText(this.state().donePercent));
  protected readonly paper = computed(() => {
    const a = this.ask()!;
    return (a.basis === 'CAUTION' ? 'Caution bancaire' : 'PV de réception') + (a.reference ? ` n° ${a.reference}` : ' sans numéro') + `, du ${dateText(a.day)}`;
  });
  protected readonly money = (v: number) => moneyText(v) + ' TND';
  protected readonly day = dateText;

  protected async refuse(): Promise<void> {
    const why = await this.asker.askWhy({ title: 'Garder la retenue ?', text: `${this.ask()!.askedBy} lira votre réponse sur le contrat.`, why: 'Pourquoi ?', yes: 'Garder la retenue' });
    if (why) this.send('refuse', why);
  }

  protected send(what: 'confirm' | 'refuse' | 'withdraw', reason: string | null = null): void {
    this.busy.set(what);
    this.api.answerRetention(this.ask()!.id, what, reason).subscribe({
      next: () => {
        this.busy.set('');
        this.msgs.add({ severity: 'success', summary: what === 'confirm' ? 'Retenue libérée : elle est à payer' : what === 'refuse' ? 'Retenue gardée' : 'Demande retirée' });
        this.answered.emit();
      },
      error: e => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); this.answered.emit(); },
    });
  }
}
