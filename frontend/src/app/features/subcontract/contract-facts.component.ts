import { ChangeDetectionStrategy, Component, ElementRef, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable, of, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { ControlPointsComponent } from '@app/shared/control-points.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { moneyText } from '@app/shared/ui/money.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { ContractDaysComponent } from './contract-days.component';
import { MaterialWaitsComponent } from './material-waits.component';
import { FactRowComponent } from './fact-row.component';
import { FactLine, FactPage, FactRequest, FactRow, FactsApi, requestOf, rowOf } from './facts.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** What is being typed: answers copied from the paper, one correction, or an avenant. */
type Mode = { is: 'COPY' } | { is: 'CORRECT'; line: FactLine } | { is: 'AMEND' };

/** T177 (docs/modules/subcontract/contrat-faits.md): « Ce que dit le contrat », beside the signed paper. The paper wins: nothing here changes it. */
@Component({
  selector: 'app-contract-facts',
  imports: [LoadingComponent, ButtonComponent, ContractDaysComponent, ControlPointsComponent, DateInputComponent, ErrorComponent, FactRowComponent, FieldComponent, MaterialWaitsComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Ce que dit le contrat</h2>
    @if (failed()) { <hydra-error text="Impossible de lire ce que dit le contrat." (retry)="load()" /> }
    @else if (page(); as p) {
      @if (!p.signed) { <p><hydra-status tone="wait" label="Projet" /> Rien de ceci ne compte avant la signature.</p> }
      @else if (!p.scan) { <p><hydra-status tone="wait" label="Papier absent" /> Le contrat est marqué signé, mais son papier n'est pas dans HYDRA. Ajoutez-le plus bas.</p> }
      @for (e of p.early; track e) { <p><hydra-status tone="wait" label="Avant la signature" /> {{ e }}</p> }

      @if (p.signed) { <app-contract-days [contract]="contract()" [page]="p" (changed)="after()" />
        <app-material-waits [contract]="contract()" [mark]="p" (changed)="after()" /> }
      @if (p.pay) { <p>{{ p.pay }}.</p> }
      @if (p.late; as l) {
        <div class="late" role="group" aria-label="Retard">
          <p>@if (l.amount) { <strong>{{ money(l.amount) }} TND</strong> pour son retard, d'après le contrat. } {{ l.words }}</p>
          @if (l.proposed) { <p class="hint">Ce retard est déjà dans « Déductions ».</p> }
          @else if (l.open && p.canValidate) { <div class="acts"><hydra-button icon="add" label="Proposer cette déduction" [busy]="busy()" (press)="late()" /> <small>Rien n'est déduit tant qu'une personne n'a pas décidé.</small></div> }
        </div>
      }

      @if (mode(); as m) {
        <section class="form" [attr.aria-label]="m.is === 'AMEND' ? 'Avenant' : 'Réponses'">
          <p class="hint">
            @switch (m.is) {
              @case ('COPY') { Recopiez le papier, ligne par ligne. Ce qui n'y est pas : « Rien n'est écrit ». Vous pouvez en laisser pour plus tard. }
              @case ('CORRECT') { Le papier est juste et la réponse est fausse : corrigez-la. L'ancienne reste visible. }
              @case ('AMEND') { Le contrat lui-même a changé. Changez seulement ce que dit l'avenant : il compte à partir de son jour, pas avant. }
            }
          </p>
          @if (m.is === 'AMEND') {
            <div class="two">
              <hydra-field label="Avenant signé le" for="cf-day"><hydra-date-input inputId="cf-day" [value]="signedOn()" (valueChange)="signedOn.set($event)" /></hydra-field>
              <hydra-field label="Objet" for="cf-object"><input #o id="cf-object" class="hy-input" maxlength="300" [value]="object()" (input)="object.set(o.value)" /></hydra-field>
              <hydra-field label="Papier de l'avenant" for="cf-file" [optional]="true"><input id="cf-file" type="file" accept="image/*,application/pdf" (change)="paper.set($any($event.target).files?.[0] ?? null)" /></hydra-field>
            </div>
          }
          @for (r of rows(); track r.kind; let i = $index) { <app-fact-row [row]="r" (rowChange)="change(i, $event)" /> }
          @if (m.is === 'CORRECT') { <hydra-field label="Pourquoi corriger ?" for="cf-why"><input #w id="cf-why" class="hy-input" maxlength="300" placeholder="Mal lu, page 4" [value]="why()" (input)="why.set(w.value)" /></hydra-field> }
          <div class="acts">
            <hydra-button kind="main" icon="ok" [label]="m.is === 'AMEND' ? 'Enregistrer l\\'avenant' : 'Enregistrer'" [busy]="busy()" [disabled]="!ready()" [why]="factsWhy()" (press)="save()" />
            <hydra-button kind="quiet" label="Annuler" (press)="mode.set(null); top()" />
          </div>
        </section>
      } @else {
        <ul>
          @for (l of shown(); track l.kind) {
            <li [class.none]="!l.now">
              <span class="what">{{ l.label }}</span>
              <span class="said">
                <strong [class.wait]="!l.now || l.now.nothing">{{ l.said ?? 'Pas encore répondu' }}</strong>
                @if (l.now; as f) {
                  <small>{{ f.page ? 'Page ' + pageOf(f.page) + ' · ' : '' }}{{ f.amendment ? 'avenant n° ' + f.amendment + ' · ' : '' }}saisi par {{ f.typedBy }}{{ f.readBy ? (f.samePerson ? ', relu par la même personne' : ', relu par ' + f.readBy) : '' }}</small>
                }
                @if (l.coming) { <small>Ensuite : {{ l.coming }}</small> }
                @if (l.before.length) { <details><summary>Avant</summary>@for (b of l.before; track $index) { <small>{{ b }}</small> }</details> }
              </span>
              <span class="acts">
                @if (l.waits) { <hydra-status tone="wait" label="À relire" /> }
                @if (l.waits && p.scan && p.canValidate) { <hydra-button icon="ok" label="C'est bien ça" [busy]="busy()" (press)="seen([l])" /> }
                @if (p.signed && l.now && p.canValidate) { <hydra-button kind="quiet" icon="sign" label="Corriger" (press)="correct(l)" /> }
              </span>
            </li>
          }
        </ul>
        @if (blank() && !all()) { <button type="button" class="link" (click)="all.set(true)">Voir les {{ blank() }} questions sans réponse</button> }
        @if (waiting().length) {
          <p class="hint">« À relire » : cette réponse change de l'argent. Elle compte quand une deuxième personne l'a lue à côté du papier signé.{{ p.scan ? '' : ' Ajoutez d\\'abord ce papier.' }}</p>
          @if (askWhy()) { <hydra-field label="Motif pour relire vous-même" for="cf-self"><input #s id="cf-self" class="hy-input" maxlength="300" [value]="why()" (input)="why.set(s.value)" /></hydra-field> }
        }
        @if (!p.signed && p.points.length) { <hydra-control-points title="Avant de signer" [points]="p.points" [reason]="'—'" /> }
        <div class="acts">
          @if (p.canWrite && (!p.signed || blank())) { <hydra-button icon="sign" [label]="p.signed ? 'Compléter d\\'après le papier' : 'Recopier le contrat'" (press)="copy()" /> }
          @if (waiting().length > 1 && p.scan && p.canValidate) { <hydra-button icon="ok" label="Tout relu" [busy]="busy()" (press)="seen(waiting())" /> }
          @if (p.signed && p.canValidate) { <hydra-button kind="quiet" icon="sign" label="Avenant : le contrat a changé" (press)="amend()" /> }
        </div>
      }
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { scroll-margin-top: 84px; display: grid; gap: var(--hy-3); max-width: 860px; }
    h2, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    .hint, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    ul { display: grid; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: 220px minmax(0, 1fr) auto; gap: var(--hy-1) var(--hy-3); align-items: start; padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    .what { color: var(--hy-ink-2); }
    .said { display: grid; gap: 2px; min-width: 0; overflow-wrap: anywhere; }
    .wait { color: var(--hy-wait); font-weight: 500; }
    details small { display: block; }
    summary { color: var(--hy-brand-strong); font-size: var(--hy-text-s); cursor: pointer; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2) var(--hy-3); align-items: center; }
    .late { display: grid; gap: var(--hy-2); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .form { display: grid; gap: var(--hy-3); }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--hy-3); }
    .link { justify-self: start; padding: 0; border: 0; background: none; color: var(--hy-brand-strong); font: inherit; text-decoration: underline; cursor: pointer; }
    .link:focus-visible, summary:focus-visible { outline: 3px solid var(--hy-focus); }
    @media (max-width: 640px) { li { grid-template-columns: minmax(0, 1fr); } }
  `,
})
export class ContractFactsComponent {
  readonly contract = input.required<string>();
  /** Read again when the page is read again (signed, scan added). */
  readonly mark = input<unknown>();
  readonly changed = output<void>();
  private readonly api = inject(FactsApi);
  private readonly msgs = inject(MessageService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  protected readonly money = moneyText;
  protected readonly page = signal<FactPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly all = signal(false);
  protected readonly mode = signal<Mode | null>(null);
  protected readonly rows = signal<FactRow[]>([]);
  protected readonly touched = signal<ReadonlySet<string>>(new Set());
  protected readonly why = signal('');
  protected readonly askWhy = signal(false);
  protected readonly signedOn = signal('');
  protected readonly object = signal('');
  protected readonly paper = signal<File | null>(null);
  protected readonly waiting = computed(() => (this.page()?.facts ?? []).filter(l => l.waits));
  protected readonly blank = computed(() => (this.page()?.facts ?? []).filter(l => !l.now).length);
  protected readonly shown = computed(() => (this.page()?.facts ?? []).filter(l => this.all() || l.now || l.coming));
  protected readonly factsWhy = computed(() => {
    if (!this.touched().size) return 'Changez une réponse pour enregistrer.';
    return this.mode()?.is === 'CORRECT' ? 'Écrivez pourquoi vous corrigez.' : 'Écrivez l\'objet et la date de signature de l\'avenant.';
  });
  protected readonly ready = computed(() => {
    const m = this.mode();
    return !!this.touched().size && (m?.is !== 'CORRECT' || this.why().trim().length >= 3) && (m?.is !== 'AMEND' || !!this.signedOn() && this.object().trim().length >= 2);
  });

  constructor() { effect(() => { this.contract(); this.mark(); untracked(() => this.load()); }); }

  protected load(): void {
    this.failed.set(false);
    this.api.read(this.contract()).subscribe({ next: p => this.page.set(p), error: () => this.failed.set(true) });
  }

  /** « p. 3 » and « 3 » are both typed: the word is said once. */
  protected pageOf(page: string): string { return page.replace(/^p(age|\.)?\s*/i, ''); }

  protected copy(): void { this.open({ is: 'COPY' }, l => !this.page()!.signed || !l.now); }
  protected correct(line: FactLine): void { this.open({ is: 'CORRECT', line }, l => l.kind === line.kind); }
  protected amend(): void { this.open({ is: 'AMEND' }, () => true); }

  private open(mode: Mode, which: (l: FactLine) => boolean): void {
    this.rows.set(this.page()!.facts.filter(which).map(rowOf));
    this.touched.set(new Set());
    this.why.set(''); this.object.set(''); this.signedOn.set(''); this.paper.set(null);
    this.mode.set(mode);
    this.top();
  }

  /** The form is long: opened or closed, the page shows its beginning. */
  protected top(): void { setTimeout(() => this.host.nativeElement.scrollIntoView({ block: 'start' })); }

  protected change(i: number, row: FactRow): void {
    this.rows.update(all => all.map((r, x) => (x === i ? row : r)));
    this.touched.update(t => new Set(t).add(row.kind));
  }

  protected save(): void {
    const m = this.mode()!, p = this.page()!, facts: FactRequest[] = [];
    for (const r of this.rows().filter(x => this.touched().has(x.kind))) {
      const q = requestOf(r);
      if (typeof q === 'string') { this.msgs.add({ severity: 'warn', summary: 'À compléter', detail: q, life: 10000 }); return; }
      if (q.answer || m.is === 'COPY') facts.push(q);
    }
    const id = this.contract(), file = this.paper();
    if (m.is === 'COPY') this.run(this.api.save(id, facts, p.rev), 'Réponses enregistrées');
    else if (m.is === 'CORRECT') this.run(this.api.correct(id, m.line.now!.id, facts[0], this.why().trim(), p.rev), 'Réponse corrigée');
    else this.run(this.api.amend(id, this.signedOn(), this.object().trim(), facts, p.rev).pipe(switchMap(a => (file ? this.api.amendmentPaper(id, a.id, file) : of(undefined)))), 'Avenant enregistré');
  }

  protected seen(lines: FactLine[]): void {
    this.busy.set(true);
    this.api.seen(this.contract(), lines.map(l => l.now!.id), this.why().trim() || null, this.page()!.rev).subscribe({
      next: () => { this.done('Relu'); this.askWhy.set(false); this.why.set(''); },
      error: e => { if (e?.error?.code === 'CONTROL_REASON_NEEDED') this.askWhy.set(true); this.wrong(e); },
    });
  }

  protected late(): void { this.run(this.api.late(this.contract()), 'Déduction proposée'); }
  protected after(): void { this.load(); this.changed.emit(); }

  private run(call: Observable<unknown>, words: string): void {
    this.busy.set(true);
    call.subscribe({ next: () => { this.mode.set(null); this.top(); this.done(words); }, error: e => this.wrong(e) });
  }

  private done(words: string): void { this.busy.set(false); this.msgs.add({ severity: 'success', summary: words }); this.after(); }
  private wrong(e: unknown): void { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); }
}
