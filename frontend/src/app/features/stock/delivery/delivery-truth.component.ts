import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { BonLivraisonLine, formatDateTime } from '@app/core/models/stock.model';
import { serverMessage } from '@app/core/services/bank.service';
import { qty } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { DeliveryTruth, ReceptionApi, TruthLine } from '../reception.api';

/** « Sur le bon 600 · compté 596 · refusé 6 (cassés) »; empty when the paper, the count and the stock agree, or when nobody said it. */
export function lineStory(l: TruthLine): string {
  if (l.onPaper == null || (l.onPaper === l.accepted && !l.refused)) return '';
  return [`Sur le bon ${qty(l.onPaper)}`, `compté ${qty(l.counted)}`, l.refused ? `refusé ${qty(l.refused)}${l.reason ? ' (' + l.reason + ')' : ''}` : ''].filter(Boolean).join(' · ');
}

/** T143 (MV5 to MV8): what one delivery said, who signed it, and the two presses that close it: « Confirmer » and « C'est réclamé ». */
@Component({
  selector: 'app-delivery-truth',
  imports: [ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (truth(); as t) {
      @if (t.toConfirm) {
        <div class="todo">
          <p><hydra-icon name="late" /> <span><strong>À confirmer par nous.</strong> {{ t.signerParty }} a signé seul. Regardez le matériel, puis confirmez.
            @if (t.waitsForOther) { Vous avez saisi cette livraison : une autre personne la confirme. }</span></p>
          @if (t.canConfirm) { <hydra-button kind="main" icon="ok" label="Confirmer la livraison" [busy]="busy()" (press)="confirm()" /> }
        </div>
      }
      @if (t.missing) {
        <div class="todo">
          @if (t.claimedAt) { <p class="done"><hydra-icon name="ok" /> <span>Manque réclamé au fournisseur par {{ t.claimedBy }}, le {{ when(t.claimedAt) }}{{ t.claimNote ? ' : ' + t.claimNote : '' }}.</span></p> }
          @else { <p><hydra-icon name="late" /> <span><strong>Il manque du matériel.</strong> Le bon dit plus que ce qui est accepté : à réclamer au fournisseur.</span></p> }
          @if (t.canClaim) { <hydra-button icon="ok" label="C'est réclamé" [busy]="busy()" (press)="claim()" /> }
        </div>
      }
      @for (l of t.lines; track l.id) {
        @if (l.surplus; as s) {
          @if (s.quantity > 0) {
            <div class="todo">
              @switch (s.goneAt ? 'GONE' : s.decision) {
                @case ('GONE') { <p class="done"><hydra-icon name="ok" /> <span>{{ qty(s.quantity) }} {{ l.uom }} de « {{ l.item }} » en trop, repartis chez le fournisseur le {{ when(s.goneAt) }} (dit par {{ s.goneBy }}).</span></p> }
                @case ('KEEP') { <p class="done"><hydra-icon name="ok" /> <span>{{ qty(s.quantity) }} {{ l.uom }} de « {{ l.item }} » en plus de la commande, gardés par {{ s.by }}, le {{ when(s.at) }}.</span></p> }
                @case ('RETURN') { <p><hydra-icon name="late" /> <span><strong>À rendre au fournisseur : {{ qty(s.quantity) }} {{ l.uom }} de « {{ l.item }} ».</strong> Décidé par {{ s.by }}. Le stock baisse quand le matériel repart.</span></p> }
                @default { <p><hydra-icon name="late" /> <span><strong>Livré en trop : {{ qty(s.quantity) }} {{ l.uom }} de « {{ l.item }} ».</strong> {{ qty(s.ordered) }} commandés. {{ t.canDecide ? 'Dites si on garde ou si on rend.' : "L'acheteur décide." }}</span></p> }
              }
              <div class="acts">
                @if (t.canDecide && !s.decision) {
                  <hydra-button kind="main" icon="ok" label="Garder" [busy]="busy()" (press)="keep(l)" />
                  <hydra-button icon="redo" label="Rendre au fournisseur" [disabled]="busy()" (press)="giveBack(l)" />
                }
                @if (t.canGiveBack && s.decision === 'RETURN' && !s.goneAt) { <hydra-button kind="main" icon="delivery" label="C'est reparti" [busy]="busy()" (press)="left(l)" /> }
                @if (t.canDecide && s.decision && !s.goneAt) { <hydra-button kind="quiet" [label]="s.decision === 'KEEP' ? 'Rendre finalement' : 'Garder finalement'" [disabled]="busy()" (press)="s.decision === 'KEEP' ? giveBack(l) : keep(l)" /> }
              </div>
            </div>
          }
        }
      }
      <dl>
        @if (t.deliveredOn) { <div><dt>Livré le</dt><dd>{{ day(t.deliveredOn) }}</dd></div> }
        <div><dt>Saisi par</dt><dd>{{ t.typedBy }}, le {{ when(t.typedAt) }}</dd></div>
        <div><dt>Signé par</dt><dd>{{ signedBy(t) }}</dd></div>
        @if (t.confirmedAt) { <div><dt>Confirmé par</dt><dd>{{ t.confirmedBy }}, le {{ when(t.confirmedAt) }}</dd></div> }
      </dl>
    }
    <h2>Articles reçus</h2>
    <ul>
      @if (truth(); as t) {
        @for (l of t.lines; track l.id) {
          <li><span>{{ l.item }}
            @if (story(l); as s) { <small>{{ s }}</small> }
            @for (s of l.shares; track s.place) { <small>dont {{ qty(s.quantity) }} {{ l.uom }} : {{ s.place }}</small> }
            @if (l.missing > 0) { <small class="gap">{{ qty(l.missing) }} {{ l.uom }} à réclamer</small> }
          </span><strong>{{ qty(l.accepted) }} {{ l.uom }}</strong></li>
        } @empty { <li>Aucun article.</li> }
      } @else {
        @for (l of lines(); track l.id) { <li><span>{{ l.itemName || 'Article sans nom' }}</span><strong>{{ qty(l.qtyReceived) }} {{ l.uom }}</strong></li> } @empty { <li>Aucun article.</li> }
      }
    </ul>
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    dl, ul, h2, p { margin: 0; padding: 0; }
    dl { display: grid; gap: var(--hy-2); }
    dl div, li { display: flex; justify-content: space-between; gap: var(--hy-3); }
    dt { color: var(--hy-ink-2); }
    dd { margin: 0; font-weight: 600; text-align: right; overflow-wrap: anywhere; }
    h2 { font-size: var(--hy-text-l); }
    li { padding: var(--hy-2) 0; border-top: 1px solid var(--hy-line); }
    li span { display: grid; gap: 2px; overflow-wrap: anywhere; }
    li strong { white-space: nowrap; }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    small.gap { color: var(--hy-wait); font-weight: 600; }
    .todo { display: grid; gap: var(--hy-2); justify-items: start; padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-ground); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .acts:empty { display: none; }
    .todo p { display: flex; gap: var(--hy-2); }
    .todo hydra-icon { color: var(--hy-wait); }
    .done hydra-icon { color: var(--hy-ok); }
  `,
})
export class DeliveryTruthComponent {
  readonly id = input.required<string>();
  /** Changes when the delivery changed: it is read again. */
  readonly mark = input<unknown>(null);
  /** Shown while the rest is read, or if it cannot be read. */
  readonly lines = input<BonLivraisonLine[]>([]);
  readonly changed = output<void>();
  private readonly api = inject(ReceptionApi);
  private readonly asker = inject(AskService);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  protected readonly truth = signal<DeliveryTruth | null>(null);
  protected readonly busy = signal(false);
  protected readonly qty = qty;
  protected readonly story = lineStory;
  protected readonly day = dateText;
  protected readonly when = formatDateTime;

  constructor() {
    effect(() => {
      this.mark();
      this.api.read(this.id()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: t => this.truth.set(t), error: () => this.truth.set(null) });
    });
  }

  protected signedBy(t: DeliveryTruth): string {
    const who = t.signer === 'SUB' ? t.signerParty : t.signer === 'US' ? 'Notre équipe' : 'Signataire non dit';
    return [who, t.signerName].filter(Boolean).join(' · ');
  }

  protected async confirm(): Promise<void> {
    if (await this.asker.ask({ title: 'Confirmer cette livraison ?', text: 'Vous avez vu le matériel et les quantités sont justes. La facture pourra être validée.', yes: 'Confirmer' })) {
      this.send(this.api.confirm(this.id()), 'Livraison confirmée');
    }
  }

  protected async claim(): Promise<void> {
    const note = await this.asker.askWhy({ title: 'Manque réclamé au fournisseur', text: 'La livraison quitte la liste de ce qui reste à réclamer.', why: 'Qu\'avez-vous demandé ?', yes: 'C\'est réclamé' });
    if (note) this.send(this.api.claimed(this.id(), note), 'Réclamation notée');
  }

  /** T316: the order costs more; its approval is asked again by the server when the company wants one. */
  protected async keep(l: TruthLine): Promise<void> {
    const s = l.surplus!;
    if (await this.asker.ask({ title: `Garder ${qty(s.quantity)} ${l.uom} en plus ?`, text: `La commande compte ${qty(s.ordered)} ${l.uom}, plus ${qty(s.quantity)} ${l.uom} au même prix. La facture du fournisseur peut les demander.`, yes: 'Garder' })) {
      this.send(this.api.surplus(l.id, 'KEEP'), 'Matériel gardé');
    }
  }

  protected async giveBack(l: TruthLine): Promise<void> {
    if (await this.asker.ask({ title: `Rendre ${qty(l.surplus!.quantity)} ${l.uom} au fournisseur ?`, text: 'On ne les paie pas. Le magasin les prépare, et le stock baisse quand ils repartent.', yes: 'Rendre' })) {
      this.send(this.api.surplus(l.id, 'RETURN'), 'À rendre au fournisseur');
    }
  }

  protected async left(l: TruthLine): Promise<void> {
    if (await this.asker.ask({ title: 'Le matériel est reparti ?', text: `${qty(l.surplus!.quantity)} ${l.uom} de « ${l.item} » sortent du stock.`, yes: 'C\'est reparti' })) {
      this.send(this.api.gone(l.id), 'Sorti du stock');
    }
  }

  private send(call: ReturnType<ReceptionApi['confirm']>, done: string): void {
    this.busy.set(true);
    call.pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: t => { this.busy.set(false); this.truth.set(t); this.msgs.add({ severity: 'success', summary: done }); this.changed.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Impossible', detail: serverMessage(e, 'Réessayez dans un instant.') }); },
    });
  }
}
