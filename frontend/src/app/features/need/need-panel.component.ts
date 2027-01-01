import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { MyActionsService } from '@app/core/services/my-actions.service';
import { DossierLinkComponent } from '@app/shared/chain/dossier-link.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { VoiceOriginComponent } from '@app/features/voice/voice-origin.component';
import { amountOf } from './need-ask.component';
import { NeedAct, NeedApi, NeedChoice, NeedDetail, NeedRow, NeedStore } from './need.api';
import { NEED_STATES, count, needTitle } from './need-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T164: one request. First where it is and who has it; then what this person can do now, and nothing else; then what was done. */
@Component({
  selector: 'app-need-panel',
  imports: [LoadingComponent, ButtonComponent, DateInputComponent, DossierLinkComponent, ErrorComponent, FieldComponent, HistoryComponent, IconComponent, PanelComponent, PickComponent, ReasonButtonComponent, StatusComponent, VoiceOriginComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="title()" [(open)]="open">
      @if (failed()) { <hydra-error [text]="failed()" (retry)="load()" /> }
      @else if (row(); as r) {
        <div class="all">
          <p class="where"><hydra-status [tone]="look(r).tone" [label]="look(r).label" />@if (r.urgent) { <hydra-status tone="bad" label="Urgent" /> }@if (r.taken) { <hydra-status tone="wait" label="Déjà pris" /> }<strong>{{ r.where }}</strong></p>
          <p class="hint">{{ r.projectName }} · demandé par {{ r.askedBy }} le {{ day(r.askedAt) }}@if (r.neededOn) { · pour le {{ date(r.neededOn) }} }@if (r.forWhom) { · pour {{ r.forWhom }} }</p>
          @if (r.clock; as c) { <p class="clock" [class.bad]="c.tone === 'bad'"><hydra-icon name="late" /> {{ c.text }}</p> }
          @if (d(); as d) {
            @if (d.article) { <p><b>Pour :</b> {{ d.article }}</p> }
            @if (d.item && d.item !== r.what) { <p><b>Matériel :</b> {{ d.item }}</p> }
            @if (d.note) { <p><b>Note :</b> {{ d.note }}</p> }
            @if (d.voice) { <audio controls preload="none" [src]="'/api/site-requests/' + r.id + '/voice'" aria-label="Message vocal"></audio> }
            @if (d.voiceErased) { <p class="hint">Son supprimé, après le délai choisi par l'entreprise.</p> }
            <app-voice-origin [target]="r.id" />
            @if (d.photos.length) { <div class="photos">@for (p of d.photos; track p.id) { <a [href]="photo(p.id)" target="_blank" rel="noopener"><img [src]="photo(p.id)" alt="Photo de la demande" loading="lazy" /><small>{{ p.proof }}</small></a> }</div> }
            @if (d.answers.length) {
              <ul class="said" aria-label="Ce que HYDRA sait">@for (a of d.answers; track a.text) { <li [class.look]="a.tone === 'look'"><hydra-icon [name]="a.tone === 'look' ? 'late' : 'info'" /> {{ a.text }}</li> }</ul>
            }

            @if (d.may.explain) {
              <section class="todo"><h3>Pourquoi c'était urgent ?</h3>
                <textarea class="hy-input" rows="2" maxlength="500" aria-label="Pourquoi c'était urgent" [value]="words()" (input)="words.set($any($event.target).value)"></textarea>
                <hydra-button kind="main" icon="ok" label="Envoyer l'explication" [disabled]="words().trim().length < 3" why="Écrivez l'explication." [busy]="busy()" (press)="run('Explication envoyée', api.act(r.id, 'explain', { text: words().trim() }))" /></section>
            }
            @if (d.may.decide && d.visa; as v) {
              <section class="todo"><h3>{{ v.instead ? 'Décider à la place de cette personne' : 'À vous de décider' }}</h3>
                @if (v.instead) { <p class="hint">Cette demande attend une autre personne. Faites-le seulement si elle est absente.</p> }
                <div class="acts"><hydra-button kind="main" icon="approve" label="Accepter" [busy]="busy()" (press)="run('Demande acceptée', api.decide(v, true))" />
                  <hydra-reason-button inputId="need-no" icon="refused" label="Refuser" ask="Pourquoi ? La personne sur le chantier lira cette raison." [busy]="busy()" (confirmed)="run('Demande refusée', api.decide(v, false, $event))" /></div></section>
            }
            @if (d.may.give || d.may.order || d.may.plan || d.may.say) {
              <section class="todo"><h3>{{ r.stage ? 'La livraison est arrivée ?' : r.taken ? 'Écrire la sortie' : 'Servir la demande' }}</h3>
                @if (needsItem()) {
                  <hydra-field label="Quel matériel est-ce ?" for="need-item" help="La demande est écrite en mots : choisissez la ligne du dépôt.">
                    <hydra-pick inputId="need-item" [options]="items()" [chosen]="item()?.label ?? ''" placeholder="Choisir" (picked)="item.set($event)" /></hydra-field>
                }
                @if (d.may.give) {
                  <div class="two">
                    <hydra-field label="Depuis quel dépôt ?" for="need-store">
                      <select id="need-store" class="hy-input" (change)="store.set($any($event.target).value)">@for (s of d.stores; track s.id) { <option [value]="s.id" [selected]="s.id === store()">{{ storeText(s) }}</option> }</select></hydra-field>
                    <hydra-field label="Combien ?" for="need-give"><input id="need-give" class="hy-input" inputmode="decimal" [value]="quantity()" (input)="quantity.set($any($event.target).value)" /></hydra-field>
                  </div>
                  <div class="acts">
                    <hydra-button [kind]="far() && !r.taken ? 'plain' : 'main'" icon="stock" [label]="r.taken ? 'Écrire la sortie' : 'Donner'" [busy]="busy()" [disabled]="!store()" why="Choisissez le dépôt." (press)="give('give', 'Sortie du dépôt enregistrée')" />
                    @if (far() && !r.taken) { <hydra-button kind="main" icon="delivery" label="Envoyer au dépôt du chantier" [busy]="busy()" (press)="give('move', 'Envoi vers le chantier enregistré')" /> }
                    @if (d.may.toBuy) { <hydra-button icon="buy" label="Pas au dépôt : à commander" [busy]="busy()" (press)="run('L\\'acheteur a la demande', api.act(r.id, 'to-buy'))" /> }
                  </div>
                }
                @if (d.may.order) { <div class="acts"><hydra-button [kind]="d.may.give ? 'plain' : 'main'" icon="buy" label="Préparer la commande" [busy]="busy()" (press)="order()" /></div> }
                @if (d.may.plan) {
                  <div class="two"><hydra-field label="Prévu pour le" for="need-plan"><hydra-date-input inputId="need-plan" [value]="planned()" (valueChange)="planned.set($event)" /></hydra-field>
                    <hydra-field label="Précision" for="need-words" [optional]="true"><input id="need-words" class="hy-input" maxlength="500" placeholder="Avec son conducteur, à 7 h…" [value]="words()" (input)="words.set($any($event.target).value)" /></hydra-field></div>
                  <div class="acts"><hydra-button kind="main" icon="month" label="C'est prévu" [busy]="busy()" [disabled]="!planned()" why="Choisissez la date." (press)="plan()" /></div>
                }
                <div class="acts">
                  @if (d.may.say) { <hydra-reason-button inputId="need-done" icon="ok" label="Terminer avec un mot" ask="Ce qui a été fait" [busy]="busy()" (confirmed)="run('Demande terminée', api.act(r.id, 'say', { key: key, words: $event }))" /> }
                  @if (d.may.refuse) { <hydra-reason-button inputId="need-refuse" icon="refused" label="Refuser" ask="Pourquoi ? La personne sur le chantier lira cette raison." [busy]="busy()" (confirmed)="run('Demande refusée', api.act(r.id, 'refuse', { text: $event }))" /> }
                </div></section>
            }
            @if (d.draftId) { <div><hydra-button icon="buy" label="Ouvrir la commande" [link]="'/stock/commandes/' + d.draftId" /></div> }
            @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }

            @if (d.acts.length) {
              <section><h3>Ce qui a été fait</h3>
                <ul class="done">@for (a of d.acts; track a.at) { <li [class.off]="!a.live"><strong>{{ actText(a, r) }}</strong>@if (!a.live) { <em> annulé</em> }<small>{{ a.by }}, le {{ day(a.at) }}</small></li> }</ul>
                @if (ordered()) { <div><app-dossier-link kind="NEED" [id]="r.id" /></div> }</section>
            }
            @if (d.explanation) { <p><b>Pourquoi c'était urgent :</b> {{ d.explanation }}</p> }
            @if (d.may.cancel) { <div><hydra-button kind="quiet" icon="remove" label="Je n'en ai plus besoin" [busy]="busy()" (press)="cancel(r)" /></div> }
            <hydra-history kind="SITE_REQUEST" [id]="r.id" [mark]="d" />
          } @else if (r.kind !== 'MONEY') { <hydra-loading shape="small" /> }
        </div>
      } @else { <hydra-loading shape="small" /> }
    </hydra-panel>
  `,
  styles: `
    .all, section { display: grid; gap: var(--hy-3); }
    h3, p { margin: 0; }
    h3 { font-size: var(--hy-text); }
    .where { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); font-size: var(--hy-text-l); overflow-wrap: anywhere; }
    .clock { overflow-wrap: anywhere; }
    .hint, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    audio { width: 100%; }
    .photos { display: grid; grid-template-columns: repeat(auto-fill, minmax(120px, 1fr)); gap: var(--hy-2); }
    .photos img { display: block; width: 100%; height: 110px; object-fit: cover; border-radius: var(--hy-r); }
    .said, .done { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; }
    .said { padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); color: var(--hy-info); font-weight: 600; }
    .said .look { color: var(--hy-wait); }
    .todo { padding: var(--hy-3); border: 2px solid var(--hy-brand); border-radius: var(--hy-r-l); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); align-items: start; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .done small { display: block; }
    .off strong { text-decoration: line-through; }
    select { min-width: 0; text-overflow: ellipsis; }
    .bad { color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 480px) { .two { grid-template-columns: minmax(0, 1fr); } .acts { display: grid; } }
  `,
})
export class NeedPanelComponent {
  protected readonly api = inject(NeedApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly router = inject(Router);
  private readonly actions = inject(MyActionsService);
  private readonly gone = inject(DestroyRef);
  private readonly mayList = inject(AuthService).can(PERM.FIELD_CREATE);
  readonly changed = output<void>();

  protected readonly open = signal(false);
  protected readonly id = signal('');
  protected readonly d = signal<NeedDetail | null>(null);
  private readonly given = signal<NeedRow | null>(null);
  protected readonly row = computed(() => this.d()?.row ?? this.given());
  protected readonly failed = signal('');
  protected readonly problem = signal('');
  protected readonly busy = signal(false);
  protected readonly items = signal<PickOption[]>([]);
  protected readonly item = signal<PickOption | null>(null);
  protected readonly store = signal('');
  protected readonly quantity = signal('');
  protected readonly planned = signal('');
  protected readonly words = signal('');
  /** Of the next act: a second press, or a retry after a cut, is the same act. */
  protected key = '';

  protected readonly title = computed(() => { const r = this.row(); return !r ? 'Demande' : r.kind === 'MONEY' ? `${moneyText(r.amount)} TND` : needTitle(r); });
  protected readonly needsItem = computed(() => { const d = this.d(); return !!d && d.row.kind === 'MATERIAL' && !d.itemId && (d.may.give || d.may.order); });
  /** The chosen store is not the one of this chantier: the material can be sent there. */
  protected readonly far = computed(() => { const d = this.d(), s = d?.stores.find(x => x.id === this.store()); return !!d && !!s && s.projectId !== d.row.projectId; });
  /** From here the dossier leads to the delivery, the invoice and the payment (DO10). */
  protected readonly ordered = computed(() => !!this.d()?.acts.some(a => a.kind === 'ORDER' && a.live));
  protected readonly date = dateText;

  /** With the line when it is known (money has nothing more to show); by its id from a link. */
  show(id: string, row: NeedRow | null = null): void {
    this.id.set(id);
    this.given.set(row);
    this.d.set(null);
    this.open.set(true);
    if (row?.kind !== 'MONEY') this.load(); else this.failed.set('');
  }

  protected load(): void {
    this.failed.set(''); this.problem.set('');
    this.api.one(this.id()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: d => this.fill(d),
      error: e => this.failed.set(serverMessage(e, 'Impossible de lire cette demande.')),
    });
  }

  private fill(d: NeedDetail): void {
    this.key = crypto.randomUUID();
    this.d.set(d);
    this.item.set(null); this.words.set('');
    this.planned.set(d.row.neededOn && d.row.neededOn >= new Date().toISOString().slice(0, 10) ? d.row.neededOn : '');
    const enough = d.stores.find(s => s.quantity >= (d.left ?? 0) && s.quantity > 0) ?? d.stores.find(s => s.quantity > 0) ?? d.stores[0];
    this.store.set(enough?.id ?? '');
    this.quantity.set(d.left == null ? '' : count(enough && enough.quantity > 0 ? Math.min(d.left, enough.quantity) : d.left).replace(/\s/g, ''));
    if (this.needsItem() && this.mayList && !this.items().length) {
      this.api.start(d.row.projectId).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: s => this.items.set(s.items.map((i: NeedChoice) => ({ id: i.id, label: i.label, detail: i.unit ?? undefined }))), error: () => {} });
    }
  }

  protected look(r: NeedRow) { return NEED_STATES[r.late ? 'LATE' : r.stage ?? r.state]; }
  protected day(iso: string): string { return new Date(iso).toLocaleDateString('fr-FR'); }
  protected photo(doc: string): string { return `/api/site-requests/${this.id()}/photos/${doc}`; }
  protected storeText(s: NeedStore): string { return this.d()?.itemId ? `${s.name} (${count(s.quantity)})` : s.name; }
  protected actText(a: NeedAct, r: NeedRow): string {
    const q = a.quantity == null ? '' : `${count(a.quantity)} ${r.unit ?? ''}`.trim();
    switch (a.kind) {
      case 'EXIT': return [`Donné ${q}`, a.text].filter(Boolean).join(', ');
      case 'TRANSFER': return [`Envoyé ${q}`, a.text && `depuis ${a.text}`].filter(Boolean).join(', ');
      case 'ORDER': return [a.text, q].filter(Boolean).join(' : ');
      case 'DAY': return ['Prévu le ' + dateText(a.day ?? ''), a.text].filter(Boolean).join(' : ');
      default: return a.text ?? '';
    }
  }

  /** What was typed for an act of the store or of the buyer; null and a sentence when something is missing. */
  private serving(): object | null {
    const q = amountOf(this.quantity());
    this.problem.set(this.needsItem() && !this.item() ? 'Choisissez de quel matériel il s\'agit.' : !q ? 'Écrivez une quantité plus grande que 0.' : '');
    return this.problem() ? null : { key: this.key, itemId: this.item()?.id ?? null, quantity: q };
  }

  protected give(act: 'give' | 'move', said: string): void {
    const body = this.serving();
    if (body) this.run(said, this.api.act(this.id(), act, { ...body, locationId: this.store() }));
  }

  /** The order is prepared as a draft with this line: the buyer completes it on its page, where its own visa applies. */
  protected order(): void {
    const d = this.d();
    if (!d || this.busy()) return;
    let body: object | null = { key: this.key };
    if (d.row.kind === 'MATERIAL') {
      if (!this.d()?.may.give && !d.itemId && !this.quantity()) this.quantity.set(count(d.left ?? 1));
      body = d.itemId ? { key: this.key, quantity: d.left } : this.serving();
    }
    if (!body) return;
    this.busy.set(true);
    this.api.order(d.row.id, body).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: r => { this.busy.set(false); this.open.set(false); this.changed.emit(); void this.router.navigate(['/stock/commandes', r.orderId]); },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Rien n\'est préparé. Réessayez.')); },
    });
  }

  protected plan(): void { this.run('C\'est prévu', this.api.act(this.id(), 'plan', { key: this.key, day: this.planned(), words: this.words().trim() || null })); }

  protected async cancel(r: NeedRow): Promise<void> {
    if (await this.asker.ask({ title: 'Retirer cette demande', text: `« ${needTitle(r)} » : personne ne s'en occupera plus.`, yes: 'Oui, retirer', danger: true })) this.run('Demande retirée', this.api.act(r.id, 'cancel'));
  }

  protected run(said: string, call: Observable<unknown>): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.problem.set('');
    call.pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => {
        this.busy.set(false);
        this.actions.changed.update(n => n + 1);
        this.msgs.add({ severity: 'success', summary: said, detail: this.title() });
        this.changed.emit();
        this.load();
      },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Rien n\'a changé. Réessayez.')); },
    });
  }
}
