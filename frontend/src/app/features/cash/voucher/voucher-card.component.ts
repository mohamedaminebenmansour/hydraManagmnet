import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { VoucherCard, missingLabel, voucherLook } from '@app/core/models/voucher.model';
import { serverMessage } from '@app/core/services/bank.service';
import { VoucherService } from '@app/core/services/voucher.service';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component';
import { moneyText } from '@app/shared/ui/money.component';
import { SumLinesComponent } from '@app/shared/proof/sum-lines.component';
import { DeliveriesComponent } from './deliveries.component';
import { ButtonComponent } from '@app/shared/ui/button.component';

/** V1.9 (D150) — the « bon pour paiement » of a payment. Hidden when there is none (payments before V1.9, transfers). */
@Component({
    selector: 'app-voucher-card',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [ButtonComponent, RouterLink, DeliveriesComponent, DocumentFileActionsComponent, SumLinesComponent],
    template: `
    @if (card(); as c) {
      @let k = look(c.state);
      <section class="vc" aria-label="Bon pour paiement">
        <div class="top">
          <strong><i class="pi pi-receipt" aria-hidden="true"></i> Bon pour paiement {{ c.ownPaper ? 'n° ' : '' }}{{ c.number }}</strong>
          @if (c.ownPaper) { <span>écrit à la main</span> }
          <span class="chip" [style.--c]="k.color" [style.--s]="k.soft"><i class="pi" [class]="k.icon" aria-hidden="true"></i> {{ k.label }}</span>
          <span class="btns">
            <hydra-button [label]="c.ownPaper ? 'Résumé en PDF' : 'Voir le bon'" icon="pdf" [kind]="c.ownPaper ? 'plain' : 'main'" [busy]="opening()" (press)="open(c)" />
            @if (canAttach && (c.state === 'PENDING' || c.state === 'PAID')) {
              <hydra-button [label]="c.ownPaper ? (c.proofDocumentId ? 'Remplacer la photo du bon' : 'Joindre la photo du bon') : c.proofDocumentId ? 'Remplacer le justificatif' : c.proof === 'SIGNED' ? 'Joindre le bon signé' : 'Joindre le justificatif'" icon="document" [busy]="sending()" (press)="file.click()" />
            }
            @if (canSubmit && c.links?.cancelledFor) {
              <hydra-button label="Refaire ce paiement" icon="redo" [params]="{ redo: c.movementId }" link="/tresorerie/operations/new" />
            }
            <input #file type="file" hidden accept=".pdf,image/*" (change)="attach(file)" />
          </span>
        </div>
        <p class="line">
          {{ c.modeLabel ?? 'Mode non précisé' }}@for (d of c.details; track d.label) { · {{ d.label }} : <b>{{ d.value }}</b> }
        </p>
        <app-sum-lines [lines]="c.reckoning ?? []" />
        <app-deliveries [movementId]="c.movementId" />
        @if (c.links?.replaces; as old) {
          <p class="line">Remplace {{ old.number.startsWith('OP-') ? 'le paiement' : 'le bon' }} <a [routerLink]="['/tresorerie/operations', old.movementId]">{{ old.number }}</a> de {{ money(old.amount) }}&nbsp;TND{{ change(old.difference) }}. Motif&nbsp;: «&nbsp;{{ old.reason }}&nbsp;»</p>
        }
        @if (c.links?.replacedBy; as next) {
          <p class="line">Remplacé par le bon <a [routerLink]="['/tresorerie/operations', next.movementId]">{{ next.number }}</a> de {{ money(next.amount) }}&nbsp;TND.</p>
        }
        @if (c.missing.length) {
          <p class="todo"><i class="pi pi-exclamation-circle" aria-hidden="true"></i> Il manque : {{ missing(c.missing) }}</p>
        }
        @if (c.proofDocumentId && canReadDocs) {
          <p class="line">{{ c.ownPaper ? 'Le bon signé' : 'Justificatif' }} : <app-document-file-actions [documentId]="c.proofDocumentId" [autoLoadLatest]="true" /></p>
        }
      </section>
    } @else if (none() && reversed() && canSubmit) {
      <hydra-button label="Refaire ce paiement" icon="redo" [params]="{ redo: movementId() }" link="/tresorerie/operations/new" />
    }
  `,
    styles: [`
    .vc { border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: var(--hy-3) 14px; margin-bottom: var(--hy-4); background: var(--hy-surface); }
    .top { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
    .btns { margin-inline-start: auto; display: flex; gap: var(--hy-2); flex-wrap: wrap; }
    .chip { display: inline-flex; align-items: center; gap: 5px; padding: 3px 10px; border-radius: 999px; font-size: var(--hy-text-s);
            font-weight: 700; background: var(--s); color: var(--c); }
    .line { margin: var(--hy-2) 0 0; font-size: var(--hy-text); color: var(--hy-ink-2); }
    .btns a { text-decoration: none; }
    .line a { color: var(--hy-brand-strong); font-weight: 600; }
    .todo { margin: var(--hy-2) 0 0; color: var(--hy-wait); font-weight: 600; font-size: var(--hy-text); }
  `]
})
export class VoucherCardComponent {
  private svc = inject(VoucherService);
  private auth = inject(AuthService);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  movementId = input.required<string>();
  /** T459 BR9: a ticket of a relevé has no bon; reversed, it can still be done again from here. */
  reversed = input(false);
  none = signal(false);
  card = signal<VoucherCard | null>(null);
  opening = signal(false);
  sending = signal(false);
  readonly look = voucherLook;
  readonly missing = missingLabel;
  readonly money = moneyText;
  canSubmit = this.auth.can(PERM.CASH_SUBMIT);
  canAttach = this.auth.can(PERM.CASH_DRAFT);
  canReadDocs = this.auth.can(PERM.DOCUMENT_READ);

  constructor() {
    effect(onCleanup => {
      const id = this.movementId();
      if (!this.auth.can(PERM.CASH_READ)) return;
      const sub = this.svc.card(id).subscribe({ next: c => this.card.set(c), error: e => { this.card.set(null); this.none.set(e.status === 404); } });
      onCleanup(() => sub.unsubscribe());
    });
  }

  /** « , soit 50,000 TND de plus »: the approver reads the change without a calculation. */
  change(d: number): string { return d ? `, soit ${moneyText(Math.abs(d))} TND de ${d > 0 ? 'plus' : 'moins'}` : ', même montant'; }

  open(c: VoucherCard): void {
    this.opening.set(true);
    this.svc.openPdf(c.movementId, c.number).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.opening.set(false),
      error: () => {
        this.opening.set(false);
        this.msgs.add({ severity: 'error', summary: 'Bon indisponible', detail: 'Réessayez dans un instant.' });
      },
    });
  }

  attach(field: HTMLInputElement): void {
    const f = field.files?.[0];
    field.value = '';
    if (!f) return;
    this.sending.set(true);
    this.svc.attachProof(this.movementId(), f).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: c => {
        this.sending.set(false);
        this.card.set(c);
        this.msgs.add({ severity: 'success', summary: 'Justificatif joint', detail: 'Rangé dans le dossier Finance du projet.' });
      },
      error: err => {
        this.sending.set(false);
        this.msgs.add({ severity: 'error', summary: 'Envoi impossible', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }
}
