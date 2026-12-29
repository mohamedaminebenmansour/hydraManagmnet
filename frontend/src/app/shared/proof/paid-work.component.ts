import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { AttachmentPrintComponent } from './attachment-print.component';
import { PaidPaper, ProofApi, amountOf } from './proof.api';
import { ProofSheetComponent } from './proof-sheet.component';

/** T366 (docs/modules/subcontract/attachement-papier.md AP5): what a payment to a subcontractor pays, in metres; the places and the photos one press away. Nothing for another payment. */
@Component({
  selector: 'app-paid-work',
  imports: [AttachmentPrintComponent, ButtonComponent, ProofSheetComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (p of papers(); track p.id) {
      <section [attr.aria-label]="'Travail payé, attachement n°' + p.number">
        <div class="head">
          <h2>Le travail payé : attachement n°{{ p.number }}</h2>
          <hydra-button icon="photo" [label]="open() === p.id ? 'Fermer les métrés' : 'Voir les métrés et les photos'" (press)="open.set(open() === p.id ? null : p.id)" />
        </div>
        <p>Contrat {{ p.reference }} · travaux jusqu'au {{ day(p.end) }}</p>
        <ul>@for (l of p.lines; track $index) { <li><span>{{ l.designation }}</span> <strong>{{ amount(l.quantity, l.unit) }}</strong> <small>{{ amount(l.after, l.unit) }} depuis le début</small></li> }</ul>
        @if (open() === p.id) { <app-attachment-print [attachment]="p.id" /> <app-proof-sheet kind="ATTACHMENT" [paper]="p.id" /> }
      </section>
    }
  `,
  styles: `
    section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-2); margin: var(--hy-3) 0; padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    .head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-2) var(--hy-3); }
    h2, p { margin: 0; }
    h2 { font-size: var(--hy-text-m); }
    p, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    ul { display: grid; gap: var(--hy-1); margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: baseline; gap: 0 var(--hy-3); overflow-wrap: anywhere; font-variant-numeric: tabular-nums; }
  `,
})
export class PaidWorkComponent {
  readonly movementId = input.required<string>();
  private readonly api = inject(ProofApi);
  private readonly gone = inject(DestroyRef);
  protected readonly papers = signal<PaidPaper[]>([]);
  protected readonly open = signal<string | null>(null);
  protected readonly amount = amountOf;
  protected readonly day = dateText;

  constructor() {
    effect(() => {
      const id = this.movementId();
      untracked(() => {
        this.papers.set([]);
        this.api.paid(id).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => { if (this.movementId() === id) this.papers.set(p); }, error: () => this.papers.set([]) });
      });
    });
  }
}
