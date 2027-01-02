import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { qty } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { ItemNeedsComponent } from '../order/item-needs.component';
import { HandsActComponent } from './hands-act.component';
import { HandsLendComponent } from './hands-lend.component';
import { ACT_WORDS, HANDS_LOOK, Hands, HandsAct, HandsApi, HandsDetail, HandsRow, handsSentence, lendSentence, toLaySentence } from './hands.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T144 (EM5): the account of one subcontractor in quantities. Received − returned − laid − explained = to explain. */
@Component({
  selector: 'app-hands',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, HandsActComponent, HandsLendComponent, IconComponent, ItemNeedsComponent, PageComponent, ReasonButtonComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page [title]="page() ? 'Matériel chez ' + page()!.party : 'Matériel'" [sub]="page()?.project ?? ''">
      @if (failed()) { <hydra-error text="Impossible de lire ce compte." (retry)="load()" /> }
      @else if (page(); as p) {
        @if (p.toConfirm) {
          <p class="note"><hydra-icon name="late" /> <span>{{ p.toConfirm }} {{ p.toConfirm > 1 ? 'livraisons signées' : 'livraison signée' }} par lui seul {{ p.toConfirm > 1 ? 'attendent' : 'attend' }} encore
            une confirmation. <a routerLink="/stock/receptions" [queryParams]="{ projectId: p.projectId }">Voir les réceptions</a></span></p>
        }
        @for (r of p.rows; track r.itemId) {
          <section class="card">
            <header><h2>{{ r.item }}</h2><span class="state" [style.color]="look[r.state].color" [style.background]="look[r.state].soft">{{ look[r.state].label }}</span></header>
            <dl>
              <div><dt>Reçu</dt><dd>{{ qty(r.received) }}</dd></div>
              <div><dt>Rendu</dt><dd>− {{ qty(r.returned) }}</dd></div>
              <div><dt>Posé</dt><dd>{{ r.laid === null ? '?' : '− ' + qty(r.laid) }}</dd></div>
              <div><dt>Expliqué</dt><dd>− {{ qty(r.explained) }}</dd></div>
              <div class="sum"><dt>À expliquer</dt><dd [class.look]="(r.toExplain ?? 0) !== 0">{{ r.toExplain === null ? '?' : qty(r.toExplain) }} {{ r.unit }}</dd></div>
            </dl>
            <p>{{ say(r) }}</p>
            @if (detail(r); as d) {
              @if (rest(r, d); as t) { <p [class.look]="d.tooMuch || !d.toLay">{{ t }}</p> }
              @for (l of d.lends; track l.holderId) {
                <p class="look">{{ lend(r, l) }} <a [routerLink]="['/stock/chez-qui', l.holderId]">Voir {{ l.party }}</a>
                  <small>Rien ne s'écrit seul.</small></p>
                @if (p.canReturn && p.others?.length) { <div><hydra-button icon="team" label="C'est un prêt : l'écrire" (press)="asked(p, r, l)" /></div> }
              }
              @if (d.works.length) {
                <details><summary>D'où vient « Posé » ({{ d.works.length }} {{ d.works.length > 1 ? 'lignes' : 'ligne' }})</summary>
                  <ul>
                    @for (w of d.works; track $index) {
                      <li><span class="what">{{ w.article }}<small>Contrat {{ w.contract }} · {{ qty(w.quantity) }} {{ w.unit }} validés sur {{ qty(w.contracted) }} · {{ qty(w.perUnit) }} {{ r.unit }} pour 1 {{ w.unit }}</small></span>
                        <strong>{{ qty(w.laid) }} {{ r.unit }}</strong></li>
                    }
                    <li class="total"><span class="what">Posé</span><strong>{{ qty(r.laid ?? 0) }} {{ r.unit }}</strong></li>
                  </ul>
                </details>
              }
              @if (r.tolerance !== undefined && r.toExplain !== null) { <small>Écart accepté : {{ qty(r.tolerance) }} % de ce qu'il a reçu ({{ r.ownTolerance ? 'chiffre de cette famille d\\'articles' : 'chiffre de l\\'entreprise' }}).</small> }
            }
            <div class="acts">
              @if (p.canReturn && r.received > r.returned + r.explained) { <hydra-button icon="redo" label="Reprendre" (press)="form().show(r, true)" /> }
              @if (p.canReturn && p.others?.length && r.received > r.returned + r.explained) { <hydra-button icon="team" label="Donné à un autre" (press)="given(p, r)" /> }
              @if (p.canExplain && (r.toExplain === null || r.toExplain > 0)) { <hydra-button icon="sign" label="Expliquer" (press)="form().show(r, false)" /> }
              @if (r.toExplain === null && p.canWriteNeed) { <hydra-button kind="quiet" icon="add" label="Écrire le besoin" (press)="needs.set(true)" /> }
            </div>
          </section>
        } @empty { <p>Il n'a rien à son nom sur ce chantier.</p> }
        @if (p.acts.length) {
          <section class="card">
            <h2>Ce qui s'est passé</h2>
            <ul>
              @for (a of p.acts; track a.moveId) {
                <li [class.gone]="a.cancelled">
                  <span class="what"><strong>{{ words[a.kind] }} : {{ qty(a.quantity) }} {{ a.unit }}</strong> {{ a.item }}
                    <small>{{ day(a.day) }} · {{ a.author }}{{ a.place ? (a.kind === 'RETURN' ? ' · vers ' : a.kind === 'LENT' ? ' · à ' : a.kind === 'BORROWED' ? ' · de ' : ' · ') + a.place : '' }}</small>
                    @if (a.reason) { <small>{{ a.reason }}</small> }
                    @if (a.cancelled) { <small>Annulé</small> }</span>
                  @if (a.paper) { <a [href]="paper(a.paper)" target="_blank" rel="noopener">Voir le papier</a> }
                  @if (a.own && !a.cancelled && (['RETURN', 'LENT', 'BORROWED'].includes(a.kind) ? p.canReturn : p.canExplain)) {
                    <hydra-reason-button [inputId]="'ha-' + a.moveId" label="Annuler" ask="Pourquoi annuler cette ligne ?" [busy]="busy()" (confirmed)="cancel(a, $event)" />
                  }
                </li>
              }
            </ul>
          </section>
        }
        <app-hands-act [hands]="p" (saved)="saved()" />
        <app-hands-lend (saved)="saved()" />
        <app-item-needs [project]="p.projectId" [name]="p.project" [(open)]="needs" (changed)="load()" />
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
  `,
  styles: `
    h2, p, ul, dl, dd { margin: 0; }
    h2 { font-size: var(--hy-text-l); overflow-wrap: anywhere; }
    .card { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); margin-bottom: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    header { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: var(--hy-2); }
    .state { padding: var(--hy-1) var(--hy-3); border-radius: var(--hy-r); font-size: var(--hy-text-s); font-weight: 700; }
    dl { display: grid; grid-template-columns: repeat(auto-fit, minmax(100px, 1fr)); gap: var(--hy-3); }
    dt, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    dd { font-size: var(--hy-text-l); font-weight: 700; font-variant-numeric: tabular-nums; }
    .look { color: var(--hy-wait); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    ul { padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-4); padding: var(--hy-3) 0; border-top: 1px solid var(--hy-line); }
    .what { flex: 1 1 240px; min-width: 0; overflow-wrap: anywhere; }
    small { display: block; font-weight: 500; }
    summary { min-height: var(--hy-touch); align-content: center; color: var(--hy-brand); font-weight: 600; cursor: pointer; }
    li strong { font-variant-numeric: tabular-nums; }
    .total { font-weight: 700; }
    .gone strong { text-decoration: line-through; }
    a { color: var(--hy-brand); font-weight: 600; }
    .note { display: flex; gap: var(--hy-2); margin-bottom: var(--hy-4); color: var(--hy-wait); font-weight: 600; }
  `,
})
export class HandsComponent {
  private readonly api = inject(HandsApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private id = '';
  protected readonly form = viewChild.required(HandsActComponent);
  protected readonly loan = viewChild.required(HandsLendComponent);
  protected readonly page = signal<Hands | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly needs = signal(false);
  protected readonly look = HANDS_LOOK;
  protected readonly words = ACT_WORDS;
  protected readonly qty = qty;
  protected readonly day = dateText;
  protected readonly say: (r: HandsRow) => string = handsSentence;
  protected readonly rest = toLaySentence;
  protected readonly lend = lendSentence;
  protected readonly detail = (r: HandsRow): HandsDetail | undefined => this.page()?.details?.find(d => d.itemId === r.itemId);
  protected readonly paper = (document: string) => this.api.paper(this.id, document);

  /** The link of a loan opens another account on the same page. */
  constructor() { inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed()).subscribe(p => { this.id = p.get('id')!; this.page.set(null); this.load(); }); }

  protected load(): void {
    this.failed.set(false);
    this.api.one(this.id).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => this.page.set(p), error: () => this.failed.set(true) });
  }

  protected given(p: Hands, r: HandsRow): void {
    this.loan().show({ holderId: p.id, from: p.party, itemId: r.itemId, item: r.item, unit: r.unit, to: '', quantity: null, max: r.received - r.returned - r.explained, others: p.others ?? [] });
  }

  /** GL4: the one who has too much gives to the one who laid more than he received, on whichever page it is read. */
  protected asked(p: Hands, r: HandsRow, l: HandsDetail['lends'][number]): void {
    const mine = (r.toExplain ?? 0) > 0, other = p.others?.find(o => o.name === l.party), much = Math.min(Math.abs(r.toExplain ?? 0), l.quantity);
    this.loan().show({ holderId: mine ? p.id : l.holderId, from: mine ? p.party : l.party, itemId: r.itemId, item: r.item, unit: r.unit, to: mine ? other?.id ?? '' : p.partyId, quantity: much,
      max: mine ? r.received - r.returned - r.explained : null, others: mine ? p.others ?? [] : [{ id: p.partyId, name: p.party }] });
  }

  protected saved(): void { this.load(); this.msgs.add({ severity: 'success', summary: 'Enregistré', detail: 'Son compte de matériel est à jour.' }); }

  protected cancel(a: HandsAct, reason: string): void {
    this.busy.set(true);
    this.api.cancel(this.id, a.moveId, reason).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.saved(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non annulé', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}
