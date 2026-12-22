import { ChangeDetectionStrategy, Component, inject, viewChild } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { CashService } from '@app/core/services/cash.service';
import { Unsaved } from '@app/shared/forms/leave.guard';
import { PageComponent } from '@app/shared/ui/page.component';
import { OperationKind, OperationResult, SENT } from './operation.api';
import { OperationFormComponent } from './operation-form.component';
import { OperationStart } from './operation.state';

/** « Nouvelle opération », and the correction of a draft or of a refused payment. Values in the address fill the form. */
@Component({
  selector: 'app-operation-page',
  imports: [OperationFormComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(window:beforeunload)': 'dirty() && $event.preventDefault()' },
  template: `
    <hydra-page [title]="title">
      <app-operation-form [start]="start" (done)="done($event)" />
    </hydra-page>
  `,
})
export class OperationPageComponent implements Unsaved {
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly cash = inject(CashService);
  private readonly form = viewChild(OperationFormComponent);
  protected readonly start: OperationStart;
  protected readonly title: string;

  constructor() {
    const { paramMap, queryParamMap: q } = inject(ActivatedRoute).snapshot;
    const kind = q.get('type') as OperationKind;
    const amount = Number(q.get('amount'));
    this.start = {
      editId: paramMap.get('id'), kind: ['OUT', 'IN', 'TRANSFER'].includes(kind) ? kind : 'OUT', amount: amount > 0 ? amount : null, label: q.get('label'),
      fromPotId: q.get('fromPotId'), toPotId: q.get('toPotId'), projectId: q.get('projectId'), partyId: q.get('partyId'),
      moneyKind: q.get('moneyKind'), forPartyId: q.get('forPartyId'), redoId: q.get('redo'),
    };
    this.title = this.start.redoId ? 'Refaire le paiement' : this.start.editId ? "Corriger l'opération" : 'Nouvelle opération';
  }

  dirty(): boolean { return this.form()?.s.dirty() ?? false; }

  protected done(r: OperationResult): void {
    this.msgs.add({ severity: 'success', summary: SENT[r.state] });
    for (const w of r.warnings) this.msgs.add({ severity: 'warn', summary: 'À vérifier', detail: w, life: 10000 });
    this.cash.invalidatePots();
    void this.router.navigate(['/tresorerie/operations', r.id]);
  }
}
