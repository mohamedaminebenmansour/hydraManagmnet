import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription, timer, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { SiteEntryService } from '@app/core/services/site-entry.service';
import { ControlPointsComponent, mayGoOn } from '@app/shared/control-points.component';
import { localDay } from '@app/core/models/payable.model';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { pkOf } from '@app/shared/forms/stretch-words';
import { Refusal, RefusalComponent } from '@app/shared/refusal.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { qty } from '../field/site-day-words';
import { AskLine, Measure, Stretch, StretchApi, StretchAsk, StretchRow } from './stretch.api';

/** T379 (docs/modules/line/verifier.md): one page to accept or correct a stretch, with all its articles. Usual case: nothing to type, one press. Every figure comes from the server. */
@Component({
  selector: 'app-stretch-check',
  imports: [ButtonComponent, ControlPointsComponent, ErrorComponent, FieldComponent, IconComponent, LoadingComponent, NumberInputComponent, PageComponent, PickComponent, RefusalComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Vérifier un morceau" sub="Tous ses articles en une fois. Le chantier dit, le plan calcule, vous gardez le bon chiffre.">
      @if (failed()) { <hydra-error [text]="failed()" (retry)="start()" /><hydra-button icon="back" label="Ce qui attend" link="/avancement" [params]="{ vue: 'verifier' }" /> }
      @else if (data(); as d) {
        <section class="said">
          @if (d.photos.length) { <div class="photos">@for (p of d.photos; track p) { <a [href]="p" target="_blank" rel="noopener"><img [src]="p" alt="Photo du chantier" /></a> }</div> }
          <div><h2>{{ d.step }}, {{ num(d.metres) }} m</h2><p><bdi>{{ d.line }}</bdi> : {{ d.where }}</p><p class="tip">Dit par {{ d.who }}, le {{ day(d.at) }}.@if (d.fromPk !== d.saidFrom || d.toPk !== d.saidTo) { Le chantier avait dit {{ num(d.saidTo - d.saidFrom) }} m. }</p>
            @if (d.rock; as r) { <p class="rock"><hydra-icon name="line" /> Rocher : <b>{{ num(r.metres) }} m</b>{{ r.volume === null ? '' : ', ' + num(r.volume) + ' m³' }}, {{ r.where.join(' ; ') }}.@if (!r.paid) { Aucun article ne le paie ici : il est gardé à part. }</p> }
            <hydra-button kind="quiet" icon="line" [label]="moving() ? 'Garder l\\'endroit du chantier' : 'Corriger l\\'endroit'" (press)="move(d)" />
          </div>
        </section>
        @if (moving()) {
          <section class="place"><hydra-field label="Depuis le point" for="sc-from"><select #f id="sc-from" class="hy-input" (change)="from.set(f.value); moved(d)">@for (x of d.points; track x.label) { <option [value]="x.label" [selected]="x.label === from()">{{ x.label }}</option> }</select></hydra-field>
            <hydra-field label="Et après (m)" for="sc-fm" [optional]="true"><hydra-number-input inputId="sc-fm" [decimals]="2" [value]="fromMore()" (valueChange)="fromMore.set($event); moved(d)" /></hydra-field>
            <hydra-field label="Jusqu'au point" for="sc-to"><select #t id="sc-to" class="hy-input" (change)="to.set(t.value); moved(d)">@for (x of d.points; track x.label) { <option [value]="x.label" [selected]="x.label === to()">{{ x.label }}</option> }</select></hydra-field>
            <hydra-field label="Et après (m)" for="sc-tm" [optional]="true"><hydra-number-input inputId="sc-tm" [decimals]="2" [value]="toMore()" (valueChange)="toMore.set($event); moved(d)" /></hydra-field>
            @if (backwards()) { <p class="bad" role="status">La fin doit être plus loin que le début.</p> }</section>
        }
        <section [attr.aria-busy]="reading()">
          <h2>Articles</h2>
          @for (r of d.rows; track r.articleId) {
            <article><header><strong><bdi>{{ r.label }}</bdi></strong><hydra-button kind="quiet" icon="close" label="Enlever" (press)="remove(d, r)" /></header>
              @if (r.full) { <p class="bad">Déjà compté en entier ici{{ r.heldBy ? ' (' + r.heldBy + ')' : '' }} : il ne se compte pas deux fois.</p> }
              @else {
                <div class="nums"><hydra-field label="Cet article paie" [for]="'sc-m-' + $index"><select #m [id]="'sc-m-' + $index" class="hy-input" (change)="change(d, r, { measure: $any(m.value), quantity: null })">@for (k of d.kinds; track k.key) { <option [value]="k.key" [selected]="k.key === r.measure">{{ k.label }}</option> }</select></hydra-field>
                  <p class="fig"><small>Chantier</small>{{ r.said === null ? 'pas dit' : num(r.said) + ' ' + (r.unit ?? '') }}</p><p class="fig"><small>Plan</small>{{ r.planned === null ? 'pas connu' : num(r.planned) + ' ' + (r.unit ?? '') }}</p>
                  <hydra-field [label]="'Accepté' + (r.unit ? ' (' + r.unit + ')' : '')" [for]="'sc-q-' + $index"><hydra-number-input [inputId]="'sc-q-' + $index" [value]="typed()[r.articleId] !== undefined ? typed()[r.articleId]! : r.quantity" (valueChange)="type(d, r, $event)" /></hydra-field></div>
                @if (r.planned === 0 && r.quantity === null) { <p class="tip">Il n'y en a pas sur ce morceau : rien ne sera compté.</p> } @else if (r.formula) { <p class="tip">Plan : {{ r.formula }}</p> }
                @if (r.held) { <p class="warn">{{ num(r.held) }} m sont déjà comptés ({{ r.heldBy }}) : seuls les mètres nouveaux sont proposés.</p> }
                @if (r.outside) { <p class="warn">Pas dans le contrat de {{ teamName(d) }} : compté pour notre équipe.</p> }
              }</article>
          } @empty { <p class="tip">Quel article paie ce travail ? Choisissez-le une fois : HYDRA le proposera pour les prochains morceaux.</p> }
          @if (twice(d)) { <p class="warn">Le rocher est aussi compris dans « toute la fouille ». Si le contrat paie les deux séparément, choisissez « La fouille, sans le rocher ».</p> }
          <hydra-field label="Ajouter un article" for="sc-add"><hydra-pick inputId="sc-add" [options]="choices()" chosen="" placeholder="Chercher dans le bordereau" emptyText="Aucun article : importez le bordereau." (picked)="add(d, $event)" /></hydra-field>
          @if (d.missing.length) { <p class="warn">Pas de m³ : il manque {{ d.missing.join(', ') }}. Écrivez la quantité mesurée, ou complétez le plan de la ligne.</p> }
        </section>
        @if (d.teamAsked) {
          <section><h2>Fait par</h2><div role="radiogroup" aria-label="Fait par" class="teams">@for (t of d.teams; track t.id) { <button type="button" role="radio" [attr.aria-checked]="t.id === d.team" [class.on]="t.id === d.team" (click)="team(d, t.id)">{{ t.name }}</button> }</div>
            @if (d.teamAgain) { <p class="tip">Proposé comme la dernière fois sur cette étape. Changez si ce n'est pas lui.</p> }</section>
        }
        @if (refusing()) { <section><app-refusal to="entry" [busy]="busy()" (refused)="refuse(d, $event)" (back)="refusing.set(false)" /></section> }
        @else {
          <hydra-control-points [points]="d.controls" [(reason)]="reason" />
          <div class="acts"><hydra-button kind="main" icon="approve" [label]="label(d)" [busy]="busy()" [disabled]="!!why()" [why]="why()" (press)="accept(d)" /><hydra-button icon="close" label="Refuser…" [disabled]="busy()" (press)="refusing.set(true)" /></div>
        }
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
  `,
  styles: `
    section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); margin-bottom: var(--hy-3); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); } h2, p { margin: 0; } h2 { font-size: var(--hy-text-l); }
    .said > div { display: grid; gap: var(--hy-1); justify-items: start; } .photos { display: flex; gap: var(--hy-2); overflow-x: auto; } img { display: block; width: 200px; height: 140px; border-radius: var(--hy-r-s); object-fit: cover; }
    .tip, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); } .bad { color: var(--hy-bad); } .warn, .rock { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); }
    .place { grid-template-columns: repeat(auto-fit, minmax(min(160px, 100%), 1fr)); align-items: end; } .place p { grid-column: 1 / -1; } select { width: 100%; }
    article { display: grid; gap: var(--hy-2); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); } header { display: flex; align-items: center; justify-content: space-between; gap: var(--hy-2); } header strong { min-width: 0; overflow-wrap: anywhere; }
    .nums { display: grid; grid-template-columns: minmax(200px, 2fr) repeat(2, minmax(90px, 1fr)) minmax(130px, 1fr); gap: var(--hy-3); align-items: end; } .fig { display: grid; gap: var(--hy-1); min-height: var(--hy-touch); align-content: space-between; font-variant-numeric: tabular-nums; }
    .teams, .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); } .acts { margin-top: var(--hy-3); } .teams button { min-height: var(--hy-touch); padding: 0 var(--hy-4); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text) var(--hy-font); cursor: pointer; } .teams .on { border-color: var(--hy-brand); background: var(--hy-brand); color: var(--hy-on-brand); }
    button:focus-visible, a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    @media (max-width: 720px) { .nums { grid-template-columns: 1fr 1fr; } .nums > hydra-field { grid-column: 1 / -1; } }
  `,
  host: { '(document:keydown.control.enter)': 'quick()' },
})
export class StretchCheckComponent {
  private readonly api = inject(StretchApi);
  private readonly entries = inject(SiteEntryService);
  private readonly msgs = inject(MessageService);
  private readonly router = inject(Router);
  private readonly gone = inject(DestroyRef);
  private request?: Subscription;
  private id = '';
  protected readonly data = signal<Stretch | null>(null);
  protected readonly failed = signal('');
  protected readonly reading = signal(false);
  protected readonly busy = signal(false);
  protected readonly refusing = signal(false);
  protected readonly reason = signal('');
  /** What the person wrote in « Accepté »; an article that is not here keeps the figure proposed. */
  protected readonly typed = signal<Record<string, number | null>>({});
  protected readonly moving = signal(false);
  protected readonly from = signal(''); protected readonly fromMore = signal<number | null>(null);
  protected readonly to = signal(''); protected readonly toMore = signal<number | null>(null);
  protected readonly backwards = signal(false);
  protected readonly num = qty;
  protected readonly choices = computed<PickOption[]>(() => { const d = this.data(); return !d ? [] : d.articles.filter(a => !d.rows.some(r => r.articleId === a.id)).map(a => ({ id: a.id, label: a.label })); });
  /** Why « Accepter » waits; empty: it can go. */
  protected readonly why = computed(() => {
    const d = this.data();
    if (!d || this.reading()) return 'Le calcul arrive.';
    const live = d.rows.filter(r => !r.full);
    if (this.backwards()) return 'La fin doit être plus loin que le début.';
    if (!d.rows.length) return 'Choisissez l\'article qui paie ce travail.';
    if (!live.length) return 'Tout est déjà compté ici : refusez cette saisie.';
    if (live.some(r => this.typed()[r.articleId] === null || (this.typed()[r.articleId] === undefined && r.quantity === null && r.planned !== 0))) return 'Écrivez la quantité, ou enlevez l\'article.';
    if (live.every(r => r.quantity === null)) return 'Aucune quantité à compter : enlevez, ajoutez ou écrivez.';
    if (d.teamAsked && !d.team) return 'Dites qui a fait ce travail.';
    return mayGoOn(d.controls, this.reason()) ? '' : d.controls.some(c => c.mode === 'BLOCK') ? 'Votre entreprise bloque ce cas.' : 'Écrivez le motif demandé.';
  });

  constructor() { inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed()).subscribe(p => { this.id = p.get('id')!; this.start(); }); }

  protected start(): void {
    this.data.set(null); this.failed.set(''); this.reason.set(''); this.typed.set({}); this.moving.set(false); this.backwards.set(false); this.refusing.set(false); this.busy.set(false);
    this.read({});
  }
  protected day(at: string): string { return dateText(localDay(new Date(at))); }
  protected teamName(d: Stretch): string { return d.teams.find(t => t.id === d.team)?.name ?? 'cette équipe'; }
  protected twice(d: Stretch): boolean { const live = d.rows.filter(r => !r.full && r.planned !== 0); return live.some(r => r.measure === 'TRENCH') && live.some(r => r.measure === 'ROCK'); }
  protected label(d: Stretch): string { const n = d.rows.filter(r => !r.full && r.quantity !== null).length; return n > 1 ? `Accepter les ${n} articles` : 'Accepter'; }

  /** The server calculates again; what is on the page stays until the answer. wait: while a person types. */
  private read(ask: StretchAsk, wait = 0): void {
    this.request?.unsubscribe();
    this.reading.set(true);
    this.request = timer(wait).pipe(switchMap(() => this.api.look(this.id, ask)), takeUntilDestroyed(this.gone)).subscribe({
      next: d => { this.reading.set(false); this.data.set(d); },
      error: err => { this.reading.set(false); const text = serverMessage(err, 'Impossible de lire ce morceau.'); if (this.data()) this.msgs.add({ severity: 'error', summary: text }); else this.failed.set(text); },
    });
  }
  /** What is on the page, as the server asks for it. */
  private body(d: Stretch, lines = this.lines(d.rows)): StretchAsk { return { fromPk: d.fromPk, toPk: d.toPk, team: d.team, lines, reason: this.reason().trim() || null }; }
  private lines(rows: StretchRow[]): AskLine[] { return rows.map(r => ({ articleId: r.articleId, measure: r.measure, quantity: this.typed()[r.articleId] ?? null })); }

  protected change(d: Stretch, row: StretchRow, next: Partial<AskLine>): void { this.forget(row.articleId); this.read(this.body(d, this.lines(d.rows).map(l => l.articleId === row.articleId ? { ...l, ...next } : l))); }
  protected type(d: Stretch, row: StretchRow, quantity: number | null): void {
    if (quantity === (this.typed()[row.articleId] !== undefined ? this.typed()[row.articleId] : row.quantity)) return;
    this.typed.update(t => ({ ...t, [row.articleId]: quantity }));
    if (quantity !== null) this.read(this.body(d), 400);
  }
  protected remove(d: Stretch, row: StretchRow): void { this.forget(row.articleId); this.read(this.body(d, this.lines(d.rows.filter(r => r !== row)))); }
  protected add(d: Stretch, a: PickOption | null): void {
    if (!a) return;
    const taken = new Set(d.rows.map(r => r.measure)), order: Measure[] = d.rock ? ['TRENCH', 'ROCK', 'SAND', 'FILL', 'PIPE'] : ['TRENCH', 'SAND', 'FILL', 'PIPE'];
    const length = /^m\.?l?\.?$/i.test(d.articles.find(x => x.id === a.id)?.unit?.trim() ?? '');
    this.read(this.body(d, [...this.lines(d.rows), { articleId: a.id, measure: length ? 'PIPE' : order.find(m => !taken.has(m)) ?? 'FILL', quantity: null }]));
  }
  protected team(d: Stretch, team: string): void { this.read({ ...this.body(d), team }); }
  private forget(article: string): void { this.typed.update(t => { const { [article]: _, ...rest } = t; return rest; }); }

  protected move(d: Stretch): void {
    if (this.moving()) { this.moving.set(false); this.backwards.set(false); this.typed.set({}); this.read({ ...this.body(d), fromPk: d.saidFrom, toPk: d.saidTo }); return; }
    const near = (pk: number) => d.points.filter(p => p.pk <= pk + 0.005).at(-1) ?? d.points[0], a = near(d.fromPk), b = near(d.toPk), more = (pk: number, p: { pk: number }) => Math.round((pk - p.pk) * 100) / 100 || null;
    this.from.set(a.label); this.fromMore.set(more(d.fromPk, a)); this.to.set(b.label); this.toMore.set(more(d.toPk, b));
    this.moving.set(true);
  }
  protected moved(d: Stretch): void {
    const text = (v: number | null) => v === null ? '' : String(v), fromPk = pkOf(d.points, this.from(), text(this.fromMore())), toPk = pkOf(d.points, this.to(), text(this.toMore()));
    this.backwards.set(fromPk === null || toPk === null || toPk <= fromPk);
    if (this.backwards() || (fromPk === d.fromPk && toPk === d.toPk)) return;
    this.typed.set({});                                                        // other metres: the figures written were for the old place
    this.read({ ...this.body(d, this.lines(d.rows)), fromPk: fromPk!, toPk: toPk! }, 300);
  }

  protected quick(): void { const d = this.data(); if (d && !this.why() && !this.refusing()) this.accept(d); }
  protected accept(d: Stretch): void {
    if (this.busy() || this.why()) return;
    this.busy.set(true);
    this.api.accept(d.entryId, this.body(d)).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: r => this.then(d, r.next, 'Morceau accepté'), error: err => this.stays(err, 'Rien n\'est accepté. Réessayez.') });
  }
  protected refuse(d: Stretch, answer: Refusal): void {
    this.busy.set(true);
    this.entries.refuse(d.entryId, answer).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: () => this.then(d, d.next, 'Saisie refusée'), error: err => this.stays(err, 'Rien n\'est refusé. Réessayez.') });
  }
  /** The next one opens by itself; the last one goes back to the list. */
  private then(d: Stretch, next: string | null, said: string): void {
    this.busy.set(false);
    this.msgs.add({ severity: 'success', summary: next ? said + '. Voici le suivant.' : said + '. Rien d\'autre n\'attend.' });
    void (next ? this.router.navigate(['/morceau', next]) : this.router.navigate(['/avancement'], { queryParams: { chantier: d.projectId, vue: 'verifier' } }));
  }
  private stays(err: unknown, text: string): void { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, text) }); }
}
