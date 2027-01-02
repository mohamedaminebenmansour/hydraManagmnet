import { ChangeDetectionStrategy, Component, DestroyRef, TemplateRef, computed, contentChild, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subscription } from 'rxjs';
import { serverCode, serverMessage } from '@app/core/services/bank.service';
import { Decision, DecisionPage, DecisionsService } from '@app/core/services/decisions.service';
import { roleLabel } from '@app/core/models/process.model';
import { DocumentService } from '@app/core/services/document.service';
import { MyActionsService } from '@app/core/services/my-actions.service';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { DecisionLookComponent } from './decision-look.component';
import { DecisionRowComponent } from './decision-row.component';
import { ACT, nameOf, said, sumText } from './decision-words';

/**
 * T69 « À décider »: the payments and orders that wait for me, decided in the line (Accueil, Mes actions). A decided line leaves and the next one
 * takes its place. No « Annuler »: a visa is a decision and stays in the history. The group button takes only the lines on the screen that the
 * server says are in order, and the server checks each one again.
 */
@Component({
  selector: 'app-decisions',
  imports: [ButtonComponent, ErrorComponent, StatusComponent, DecisionLookComponent, DecisionRowComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <p class="said" role="status">@if (said(); as s) { <hydra-status tone="ok" [label]="s" /> }</p>
    @for (t of gone(); track t) { <p role="alert"><hydra-status tone="wait" icon="info" [label]="t" /></p> }
    @if (error()) { <h2>À décider</h2> }
    @if (error()) { <hydra-error text="Impossible de charger ce qui attend votre décision." (retry)="load()" /> }
    @if (page(); as p) {
      @if (p.items.length) {
        @for (g of groups(); track g.title) {
          <h2>{{ g.title }} <span>{{ g.total }}</span></h2>
          @if (g.note) { <p class="group">{{ g.note }}</p> }
          <div class="card" [attr.aria-busy]="busy() !== null">
            @for (d of g.items; track d.stepInstanceId) {
              <hydra-decision-row [item]="d" [busy]="busy() === d.stepInstanceId || busy() === ALL" [error]="errors()[d.stepInstanceId] ?? ''"
                                  (approve)="approve(d)" [asksWord]="asked().has(d.stepInstanceId)" (approveWith)="approve(d, $event)" (refuse)="refuse(d, $event)" (paper)="open(d)"
                                  [peeks]="!!look() && d.subjectType === 'PURCHASE_ORDER'" (see)="seen.set(d)" />
            }
          </div>
        }
        @if (easy().length > 1) {
          <p class="group"><hydra-button icon="approve" [label]="'Valider les ' + easy().length + ' paiements en règle · ' + total()" [busy]="busy() === ALL"
                           [disabled]="busy() !== null" (press)="approveAll()" />
            @if (easy().length < p.items.length) { <span>Les autres se décident un par un.</span> }</p>
        }
        @if (p.total > p.items.length) {
          @if (more(); as link) { <hydra-button kind="quiet" icon="more" [label]="'Voir les ' + p.total + ' décisions'" [link]="link" /> }
          @else { <p class="group"><span>{{ p.items.length }} affichées sur {{ p.total }}. Les suivantes arrivent quand celles-ci sont traitées.</span></p> }
        }
      }
    }
    @defer (when seen()) {
      <hydra-decision-look [item]="seen()" [look]="look()" [busy]="busy() !== null" (closed)="seen.set(null)" (approve)="seen.set(null); approve($event)" />
    }
  `,
  styles: `
    :host { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    h2 span { color: var(--hy-ink-2); }
    .card { container-type: inline-size; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    p { margin: 0; }
    .group { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-3); color: var(--hy-ink-2); }
    .said:empty { display: none; }
    .said hydra-status { display: block; overflow: auto; }
  `,
})
export class DecisionsComponent {
  /** How many lines at once. */
  readonly size = input(20);
  /** PURCHASE_ORDER, CASH_MOVEMENT or SITE_REQUEST; empty: all. */
  readonly type = input('');
  /** The page with all of them, when this one shows the first ones only. */
  readonly more = input('');
  /** How many wait and how many of them are late; null while it is unknown (not loaded, or failed). */
  readonly waiting = output<{ total: number; late: number } | null>();

  /** T343: how to show an order, brought at the first « Voir » (the home page does not wait for it), given by the page: `<ng-template let-id><app-order-look [id]="id" /></ng-template>`. Without it, « Voir » opens its page. */
  protected readonly look = contentChild(TemplateRef);
  protected readonly seen = signal<Decision | null>(null);
  protected readonly ALL = 'all';
  private readonly api = inject(DecisionsService);
  private readonly documents = inject(DocumentService);
  private readonly actions = inject(MyActionsService);
  private readonly asker = inject(AskService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly page = signal<DecisionPage | null>(null);
  protected readonly error = signal(false);
  protected readonly busy = signal<string | null>(null);
  protected readonly errors = signal<Record<string, string>>({});
  /** The lines where the company wants a word with the yes (T431). */
  protected readonly asked = signal<ReadonlySet<string>>(new Set());
  protected readonly said = signal('');
  private readonly names = signal<Record<string, string>>({});
  /** T314: somebody else decided first and the line left: its sentence is said above the list, never lost with it. */
  protected readonly gone = computed(() => {
    const there = this.page()?.items.map(d => d.stepInstanceId) ?? [];
    return Object.entries(this.errors()).filter(([step]) => !there.includes(step)).map(([step, why]) => (this.names()[step] ? `${this.names()[step]} : ${why}` : why));
  });
  /** What is mine, then what the gérant may do in the place of somebody else: never mixed (DL8). */
  protected readonly groups = computed(() => {
    const p = this.page(), items = p?.items ?? [], others = p?.others ?? 0;
    return [
      { title: 'À décider', note: '', total: (p?.total ?? 0) - others, items: items.filter(d => !d.insteadOf) },
      { title: 'À la place d\'un autre', note: 'Ces étapes attendent une autre personne. Faites-les seulement si elle est absente.', total: others, items: items.filter(d => d.insteadOf) },
    ].filter(g => g.items.length);
  });
  protected readonly easy = computed(() => (this.page()?.items ?? []).filter(d => d.bulk));
  protected readonly total = computed(() => sumText(this.easy()));
  private request: Subscription | null = null;

  constructor() {
    effect(() => { this.type(); this.size(); untracked(() => { this.said.set(''); this.load(); }); });
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.request = this.api.list(this.size(), this.type()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.page.set(p); this.error.set(false); this.waiting.emit({ total: p.total, late: p.late }); },
      error: () => { this.page.set(null); this.error.set(true); this.waiting.emit(null); },
    });
  }

  protected async approve(d: Decision, word?: string): Promise<void> {
    if (this.busy()) return;                                    // a double click sends one request
    // The word is asked after this yes: the same question is not asked again with it (T440).
    if (d.insteadOf && d.act === 'EXECUTE' && !word && !(await this.asker.ask({ title: 'Dire que ce paiement est fait ?', yes: 'Oui, il est fait',
      text: `${nameOf(d)} : ${sumText([d])}. C'est l'étape de : ${roleLabel(d.insteadOf)}. L'argent sortira du compte dans HYDRA.` }) && !this.busy())) return;
    this.start(d.stepInstanceId);
    this.api.approve(d, word).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: r => this.finish([d.stepInstanceId], r.newStatus === 'PENDING' ? `Votre accord est noté pour ${nameOf(d)}. Une autre personne doit aussi valider.`
        : `${ACT[d.act].done} : ${said(d)}`),
      error: e => (serverCode(e) === 'CONTROL_REASON_NEEDED' && this.asked.update(a => new Set(a).add(d.stepInstanceId)), this.failed({ [d.stepInstanceId]: serverMessage(e, 'Pas validé. Vérifiez la connexion, puis réessayez.') })),
    });
  }

  protected refuse(d: Decision, reason: string): void {
    if (this.busy()) return;
    this.start(d.stepInstanceId);
    this.api.refuse(d, reason).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.finish([d.stepInstanceId], `Refusé : ${nameOf(d)}. ${d.askedBy ?? 'Le demandeur'} voit la raison : « ${reason} »`),
      error: e => this.failed({ [d.stepInstanceId]: serverMessage(e, 'Pas refusé. Vérifiez la connexion, puis réessayez.') }),
    });
  }

  protected async approveAll(): Promise<void> {
    const list = this.easy();
    if (this.busy() || list.length < 2) return;
    const yes = await this.asker.ask({ title: `Valider ${list.length} paiements ?`, yes: `Valider les ${list.length} paiements`,
      text: `${list.map(nameOf).join(', ')} : ${sumText(list)} en tout. Chaque validation est définitive et reste dans l'historique.` });
    if (!yes || this.busy()) return;
    this.start(this.ALL);
    this.api.approveMany(list.map(d => d.stepInstanceId)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: r => {
        const done = r.items.filter(x => x.done).map(x => x.stepInstanceId);
        this.finish(done, done.length ? `${done.length} ${done.length > 1 ? 'paiements validés' : 'paiement validé'} : ${sumText(list.filter(d => done.includes(d.stepInstanceId)))}` : '');
        this.errors.set(Object.fromEntries(r.items.filter(x => !x.done).map(x => [x.stepInstanceId, x.message ?? 'Pas validé.'])));
      },
      error: e => this.failed({ [list[0].stepInstanceId]: serverMessage(e, 'Rien n\'est confirmé. Rechargez la page avant de recommencer.') }),
    });
  }

  protected open(d: Decision): void {
    if (!d.paper) return;
    this.documents.openRevision(d.paper.documentId, d.paper.revisionId, d.paper.fileName).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      error: () => this.errors.set({ [d.stepInstanceId]: 'Le justificatif ne s\'ouvre pas. Réessayez.' }),
    });
  }

  private start(what: string): void {
    this.busy.set(what);
    this.errors.set({});
    this.names.set(Object.fromEntries((this.page()?.items ?? []).map(d => [d.stepInstanceId, nameOf(d)])));
    this.said.set('');
  }

  /** The lines leave at once; the list is asked again, so the next ones take their place. */
  private finish(steps: string[], text: string): void {
    this.busy.set(null);
    this.said.set(text);
    this.page.update(p => p && { ...p, items: p.items.filter(d => !steps.includes(d.stepInstanceId)), total: p.total - steps.length,
      others: (p.others ?? 0) - p.items.filter(d => d.insteadOf && steps.includes(d.stepInstanceId)).length });
    if (steps.length) this.actions.changed.update(n => n + 1);
    this.load();
  }

  /** Refused by the server: the line stays with the reason, and the list says how things are now. */
  private failed(errors: Record<string, string>): void {
    this.busy.set(null);
    this.errors.set(errors);
    this.load();
  }
}
