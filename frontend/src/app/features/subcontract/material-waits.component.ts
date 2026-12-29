import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';
import { WaitLine, WaitPage, WaitProposal, WaitSheet, WaitState, WaitsApi } from './waits.api';

const LOOK: Record<WaitState, [Tone, string]> = {
  HIS: ['off', 'À lui'], ASK: ['off', 'Non dit'], SILENT: ['off', 'Pas de préavis'], WAITING: ['wait', 'À apporter'], OVERDUE: ['bad', 'En retard'], BROUGHT: ['ok', 'À temps'], LATE: ['bad', 'Notre retard'],
};
const FIRST = 5;

/** T178: « Qui attend qui ». Each request made for him, our last day, the day it came; the days we were late are proposed with the sheets of these days. */
@Component({
  selector: 'app-material-waits',
  imports: [ButtonComponent, DateInputComponent, ErrorComponent, FieldComponent, ReasonButtonComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire qui attend qui." (retry)="load()" /> }
    @else if (page(); as p) {
      @if (p.lines.length) {
        <h3>Qui attend qui</h3>
        <ul>
          @for (l of shown(); track l.asked.requestId) {
            <li>
              <span class="head"><strong>{{ l.asked.what }}</strong> <hydra-status [tone]="look[l.asked.state][0]" [label]="look[l.asked.state][1]" /></span>
              <span>{{ l.asked.says }}</span>
              @if (l.answerText) { <span class="hint">{{ l.answerText }}</span> }
              @if (l.changed) { <span class="wait">Les jours ont changé depuis cette décision : vérifiez, puis corrigez-la plus haut.</span> }
              @if (l.proposal; as q) {
                <div class="ask" role="group" [attr.aria-label]="'Jours à ajouter, ' + l.asked.what">
                  <strong>{{ days(q.days) }} à ajouter à son délai ?</strong>
                  @if (q.counted) { <span>{{ q.counted === q.days ? 'Tous sont déjà comptés' : days(q.counted) + ' déjà compté' + (q.counted > 1 ? 's' : '') }} pour une autre raison : un jour ne compte qu'une fois.</span> }
                  <ul class="sheets" aria-label="Feuilles du jour">@for (s of q.sheets; track s.day) { <li><b>{{ date(s.day) }}</b> {{ said(s) }}</li> }</ul>
                  @if (p.workers && q.idle) { <span>{{ q.idle }} {{ q.idle > 1 ? 'journées' : 'journée' }} d'ouvrier à l'arrêt, à payer d'après son contrat. Le prix n'est pas écrit : à décider avec lui.</span> }
                  @if (!p.added) { <span class="hint">Son contrat ne dit pas que ces jours sont ajoutés : celui qui valide décide.</span> }
                  @if (p.canDecide) {
                    @if (part() === l.asked.requestId) {
                      <div class="two">
                        <hydra-field label="Du" for="mw-first"><hydra-date-input inputId="mw-first" [value]="first()" (valueChange)="first.set($event)" /></hydra-field>
                        <hydra-field label="Au" for="mw-last"><hydra-date-input inputId="mw-last" [value]="last()" (valueChange)="last.set($event)" /></hydra-field>
                      </div>
                      <div class="acts"><hydra-button kind="main" icon="ok" label="Ajouter ces jours" [busy]="busy()" [disabled]="!first() || !last()" why="Choisissez les deux dates." (press)="yes(l, first(), last())" />
                        <hydra-button kind="quiet" label="Annuler" (press)="part.set('')" /></div>
                    } @else {
                      <div class="acts">
                        <hydra-button kind="main" icon="ok" [label]="'Ajouter ' + days(q.days)" [busy]="busy()" (press)="yes(l, q.first, q.last)" />
                        @if (q.days > 1) { <hydra-button label="Seulement une partie" (press)="choose(l, q)" /> }
                        <hydra-reason-button [inputId]="'mw-no-' + l.asked.requestId" label="Ne pas ajouter" ask="Pourquoi ? Par exemple : l'équipe posait ailleurs." icon="refused" [busy]="busy()" (confirmed)="no(l, $event)" />
                      </div>
                    }
                  }
                </div>
              }
            </li>
          }
        </ul>
        @if (p.lines.length > shown().length) { <button type="button" class="link" (click)="all.set(true)">Voir les {{ p.lines.length }} demandes</button> }
      }
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-2); }
    :host:empty { display: none; }
    h3, ul { margin: 0; }
    h3 { font-size: var(--hy-text); }
    ul { display: grid; padding: 0; list-style: none; }
    li { display: grid; gap: var(--hy-1); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); overflow-wrap: anywhere; }
    .head, .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2) var(--hy-3); align-items: center; }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .wait { color: var(--hy-wait); font-weight: 500; }
    .ask { display: grid; gap: var(--hy-2); margin-top: var(--hy-1); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .sheets li { display: block; padding: 2px 0; border: 0; font-size: var(--hy-text-s); font-variant-numeric: tabular-nums; }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: var(--hy-3); max-width: 420px; }
    .link { justify-self: start; padding: 0; border: 0; background: none; color: var(--hy-brand-strong); font: inherit; text-decoration: underline; cursor: pointer; }
    .link:focus-visible { outline: 3px solid var(--hy-focus); }
  `,
})
export class MaterialWaitsComponent {
  readonly contract = input.required<string>();
  /** Read again when the contract is read again. */
  readonly mark = input<unknown>();
  readonly changed = output<void>();
  private readonly api = inject(WaitsApi);
  private readonly msgs = inject(MessageService);
  protected readonly look = LOOK;
  protected readonly date = dateText;
  protected readonly page = signal<WaitPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly all = signal(false);
  protected readonly part = signal('');
  protected readonly first = signal('');
  protected readonly last = signal('');
  /** What waits for a person is always shown, whatever its place. */
  protected readonly shown = computed(() => (this.page()?.lines ?? []).filter((l, i) => this.all() || i < FIRST || !!l.proposal || l.changed));

  constructor() { effect(() => { this.contract(); this.mark(); untracked(() => this.load()); }); }

  protected load(): void {
    this.failed.set(false);
    this.api.read(this.contract()).subscribe({ next: p => this.page.set(p), error: () => this.failed.set(true) });
  }

  protected days(n: number): string { return n + (n === 1 ? ' jour' : ' jours'); }

  /** What the sheet says of his people that day. */
  protected said(s: WaitSheet): string {
    const people = (n: number) => String(n).replace('.', ',') + (n > 1 ? ' personnes' : ' personne');
    const text = s.present == null ? 'il n\'est pas sur la feuille' : s.stopped === s.present ? `${people(s.present)} à l'arrêt${s.why ? ' (' + s.why + ')' : ''}`
      : s.stopped ? `${people(s.present)}, dont ${String(s.stopped).replace('.', ',')} à l'arrêt${s.why ? ' (' + s.why + ')' : ''}` : `${people(s.present)} au travail`;
    return text + (s.counted ? ', jour déjà compté' : '');
  }

  protected choose(l: WaitLine, q: WaitProposal): void { this.first.set(q.first); this.last.set(q.last); this.part.set(l.asked.requestId); }
  protected yes(l: WaitLine, first: string, last: string): void { this.send(l, true, first, last, null, 'Jours ajoutés à son délai'); }
  protected no(l: WaitLine, reason: string): void { this.send(l, false, null, null, reason, 'Jours refusés'); }

  private send(l: WaitLine, accept: boolean, first: string | null, last: string | null, reason: string | null, words: string): void {
    this.busy.set(true);
    this.api.decide(this.contract(), l.asked.requestId, accept, first, last, reason).subscribe({
      next: () => { this.busy.set(false); this.part.set(''); this.msgs.add({ severity: 'success', summary: words }); this.load(); this.changed.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); this.load(); },
    });
  }
}
