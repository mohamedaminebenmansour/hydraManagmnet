import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, viewChild } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component';
import { dateText } from '@app/shared/forms/date-text';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { qtyText } from './market-words';
import { ProofsApi, TestArticle, TestPage, TestReport } from './proofs.api';
import { TestFormComponent } from './test-form.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * « Essais » of a market (docs/modules/market/preuves-avant-facturation.md PF1, PF2): which test each article needs, and the reports.
 * HYDRA proposes from the words of the company's list; a proposal counts only once a person says yes.
 */
@Component({
  selector: 'app-tests',
  imports: [LoadingComponent, ButtonComponent, DocumentFileActionsComponent, ErrorComponent, ReasonButtonComponent, StatusComponent, TestFormComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire les essais." (retry)="load()" /> }
    @else if (page(); as p) {
      @if (p.canWrite) { <div class="bar"><hydra-button icon="add" label="Ajouter un PV" (press)="add()" /></div> }
      @if (proposed().length) {
        <div class="ask">
          <p><strong>{{ proposed().length }} {{ proposed().length === 1 ? 'essai proposé' : 'essais proposés' }} d'après le nom des articles.</strong> Rien ne compte avant votre réponse.</p>
          @if (p.canWrite) { <hydra-button icon="approve" label="Tout accepter" [busy]="busy()" (press)="acceptAll()" /> }
        </div>
      }
      <h2>Essais demandés par article</h2>
      @if (!p.articles.length) { <p class="hint">Le bordereau actif de ce chantier n'a pas d'article.</p> }
      <ul>
        @for (a of shown(); track a.id) {
          <li>
            <span class="what">@if (a.articleNo) { <b>{{ a.articleNo }}</b> } {{ a.designation }} <small>{{ qty(a.quantity) }} {{ a.unit }}</small></span>
            <span class="needs">
              @for (n of a.needs; track n.testId) {
                @if (n.state === 'NEEDED') {
                  <span class="need"><hydra-status [tone]="cover(a, n.testId).tone" [label]="name(n.testId) + ' : ' + cover(a, n.testId).label" />
                    @if (p.canWrite) {
                      @if (cover(a, n.testId).tone !== 'ok') { <button type="button" class="link" (click)="add(a.id, n.testId)">Ajouter le PV</button> }
                      <button type="button" class="link" (click)="say(a.id, n.testId, false)">Pas nécessaire</button>
                    }</span>
                } @else if (n.state === 'PROPOSED') {
                  <span class="need"><hydra-status tone="info" [label]="name(n.testId) + ' : proposé'" />
                    @if (p.canWrite) { <button type="button" class="link" (click)="say(a.id, n.testId, true)">Oui, demandé</button> <button type="button" class="link" (click)="say(a.id, n.testId, false)">Non</button> }</span>
                }
              }
              @if (p.canWrite && free(a).length) {
                <select #s class="hy-input more" [attr.aria-label]="'Demander un essai pour ' + a.designation" (change)="say(a.id, s.value, true)">
                  <option value="">Demander un essai…</option>
                  @for (t of free(a); track t.id) { <option [value]="t.id">{{ t.label }}</option> }
                </select>
              }
            </span>
          </li>
        }
      </ul>
      @if (rest(); as n) { <hydra-button kind="quiet" [label]="all() ? 'Montrer seulement les articles avec un essai' : 'Montrer les ' + n + ' autres articles'" (press)="all.set(!all())" /> }
      <h2>PV reçus</h2>
      @if (!p.reports.length) { <p class="hint">Aucun PV. « Ajouter un PV » le jour de l'essai, avec la photo du papier signé.</p> }
      <ul>
        @for (r of p.reports; track r.id) {
          <li>
            <span class="what">{{ r.test }} · {{ r.article }}
              <small>{{ day(r.testedOn) }}{{ r.reference ? ' · ' + r.reference : '' }} · {{ r.quantity == null ? 'tout l\\'article' : qty(r.quantity) + ' ' + r.unit }}{{ r.by ? ' · ' + r.by : '' }}</small>
              @if (r.note) { <small>{{ r.note }}</small> }</span>
            <span class="needs">
              <hydra-status [tone]="r.conform ? 'ok' : 'bad'" [label]="r.conform ? 'Conforme' : 'Non conforme'" />
              @if (r.documentId) { <app-document-file-actions [documentId]="r.documentId" [autoLoadLatest]="true" /> }
              @else if (p.canWrite) { <label class="link">Ajouter le fichier<input type="file" accept="image/*,application/pdf" (change)="file(r, $event)" /></label> }
              @if (p.canWrite) { <hydra-reason-button [inputId]="'why-' + r.id" label="Annuler ce PV" [busy]="busy()" (confirmed)="cancel(r, $event)" /> }
            </span>
          </li>
        }
      </ul>
      <p class="hint">Un essai non conforme ne couvre rien tant qu'un essai conforme n'est pas ajouté. La liste des essais se règle dans Entreprise, « Contrôles ».</p>
    } @else { <hydra-loading shape="small" /> }
    <app-test-form (saved)="load()" />
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    h2, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    ul { display: grid; gap: var(--hy-2); padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 2fr) minmax(0, 3fr); gap: var(--hy-2) var(--hy-4); align-items: center; padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    .what { font-weight: 600; }
    .what b { color: var(--hy-ink-2); }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    .needs, .need { display: flex; flex-wrap: wrap; gap: var(--hy-2) var(--hy-3); align-items: center; }
    .more { width: auto; max-width: 100%; }
    .ask { display: flex; flex-wrap: wrap; gap: var(--hy-3); align-items: center; padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); }
    .ask p { flex: 1 1 260px; }
    .link { position: relative; padding: 0; border: 0; background: none; color: var(--hy-brand-strong); font: inherit; text-decoration: underline; cursor: pointer; }
    .link input { position: absolute; width: 1px; height: 1px; opacity: 0; }
    .link:focus-visible, .link:focus-within { outline: 3px solid var(--hy-focus); }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    @media (max-width: 760px) { li { grid-template-columns: minmax(0, 1fr); } }
  `,
})
export class TestsComponent {
  readonly project = input.required<string>();
  readonly today = input.required<string>();
  private readonly api = inject(ProofsApi);
  private readonly msgs = inject(MessageService);
  private readonly form = viewChild.required(TestFormComponent);
  protected readonly page = signal<TestPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly all = signal(false);
  protected readonly day = dateText;
  protected readonly qty = qtyText;
  protected readonly proposed = computed(() => (this.page()?.articles ?? []).flatMap(a => a.needs.filter(n => n.state === 'PROPOSED').map(n => ({ articleId: a.id, testId: n.testId, needed: true }))));
  private readonly concerned = computed(() => (this.page()?.articles ?? []).filter(a => a.needs.some(n => n.state === 'NEEDED' || n.state === 'PROPOSED')));
  protected readonly rest = computed(() => (this.page()?.articles.length ?? 0) - this.concerned().length);
  protected readonly shown = computed(() => (this.all() || !this.concerned().length ? this.page()?.articles ?? [] : this.concerned()));

  constructor() { effect(() => { if (this.project()) this.load(); }); }

  protected load(): void {
    this.failed.set(false);
    this.api.tests(this.project()).subscribe({ next: p => this.page.set(p), error: () => this.failed.set(true) });
  }

  protected name(testId: string): string { return this.page()?.tests.find(t => t.id === testId)?.label ?? 'Essai'; }
  protected free(a: TestArticle) {
    const used = new Set(a.needs.filter(n => n.state === 'NEEDED' || n.state === 'PROPOSED').map(n => n.testId));
    return (this.page()?.tests ?? []).filter(t => !t.stopped && !used.has(t.id));
  }

  /** Words only; the bill's own check is on the server. */
  protected cover(a: TestArticle, testId: string): { tone: 'ok' | 'wait' | 'bad'; label: string } {
    const mine = (this.page()?.reports ?? []).filter(r => r.articleId === a.id && r.testId === testId), good = mine.filter(r => r.conform);
    if (!good.length) return mine.length ? { tone: 'bad', label: 'non conforme' } : { tone: 'wait', label: 'PV à recevoir' };
    if (good.some(r => r.quantity == null)) return { tone: 'ok', label: 'PV reçu' };
    const sum = good.reduce((n, r) => n + (r.quantity ?? 0), 0);
    return { tone: sum >= a.quantity ? 'ok' : 'wait', label: `PV pour ${qtyText(sum)} ${a.unit}` };
  }

  protected add(article = '', test = ''): void { this.form().show(this.project(), this.page()!, this.today(), article, test); }
  protected say(articleId: string, testId: string, needed: boolean): void { if (testId) this.send([{ articleId, testId, needed }]); }
  protected acceptAll(): void { this.send(this.proposed()); }

  private send(changes: { articleId: string; testId: string; needed: boolean }[]): void {
    this.busy.set(true);
    this.api.needs(this.project(), changes).subscribe({ next: () => { this.busy.set(false); this.load(); }, error: e => this.fail(e) });
  }

  protected file(r: TestReport, e: Event): void {
    const f = (e.target as HTMLInputElement).files?.[0];
    if (f) this.api.testFile(r.id, f).subscribe({ next: () => this.load(), error: x => this.fail(x) });
  }

  protected cancel(r: TestReport, reason: string): void {
    this.busy.set(true);
    this.api.cancelTest(r.id, reason).subscribe({ next: () => { this.busy.set(false); this.load(); }, error: e => this.fail(e) });
  }

  private fail(e: unknown): void {
    this.busy.set(false);
    this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 });
  }
}
