import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { AddedDays, CAUSES, DayCause, FactPage, FactsApi } from './facts.api';

/** T177 (contrat-faits.md CF9): where the contract is in its days, the order to start, and the days that do not count. */
@Component({
  selector: 'app-contract-days',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, ReasonButtonComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let p = page();
    @if (p.days) { <p class="days">{{ p.days }}</p> }
    @if (p.needsOrder && p.canWrite && (!p.orderOn || again())) {
      <div class="acts">
        <hydra-field label="Jour de l'ordre de commencer" for="cd-order"><hydra-date-input inputId="cd-order" [value]="order()" (valueChange)="order.set($event)" /></hydra-field>
        <hydra-button icon="ok" label="Noter ce jour" [busy]="busy()" [disabled]="!order()" why="Choisissez le jour de l'ordre." (press)="saveOrder()" />
      </div>
    } @else if (p.needsOrder && p.orderOn) {
      <p class="hint">Ordre de commencer du {{ day(p.orderOn) }}. @if (p.canWrite) { <button type="button" class="link" (click)="order.set(p.orderOn!); again.set(true)">Corriger</button> }</p>
    }
    @if (p.added.length) {
      <ul>
        @for (a of p.added; track a.id) {
          <li>
            <span><strong>{{ a.days }} {{ a.days === 1 ? 'jour' : 'jours' }}</strong>, {{ day(a.first) }}{{ a.last === a.first ? '' : ' au ' + day(a.last) }} · {{ cause(a) }} : {{ a.note }}</span>
            <span class="acts">
              <hydra-status [tone]="look[a.status][0]" [label]="look[a.status][1]" />
              <small>demandé par {{ a.by }}@if (a.decidedBy) {, décidé par {{ a.decidedBy }}}@if (a.decision) { : {{ a.decision }}}</small>
              @if (p.canValidate) {
                @if (a.status === 'ASKED') { <hydra-button icon="approve" label="Accepter" [busy]="busy()" (press)="decide(a, true, null)" /> }
                @if (a.status !== 'REFUSED') { <hydra-reason-button [inputId]="'cd-no-' + a.id" label="Refuser" ask="Pourquoi refuser ces jours ?" icon="refused" [busy]="busy()" (confirmed)="decide(a, false, $event)" /> }
                @else { <hydra-reason-button [inputId]="'cd-yes-' + a.id" label="Accepter finalement" ask="Pourquoi les accepter ?" icon="approve" [busy]="busy()" (confirmed)="decide(a, true, $event)" /> }
              }
            </span>
          </li>
        }
      </ul>
    }
    @if (p.canWrite) {
      @if (adding()) {
        <div class="form">
          <hydra-field label="Du" for="cd-first"><hydra-date-input inputId="cd-first" [value]="first()" (valueChange)="first.set($event); last() || last.set($event)" /></hydra-field>
          <hydra-field label="Au" for="cd-last"><hydra-date-input inputId="cd-last" [value]="last()" (valueChange)="last.set($event)" /></hydra-field>
          <hydra-field label="Pourquoi" for="cd-cause">
            <select id="cd-cause" class="hy-input" (change)="why.set($any($event.target).value)">@for (c of causes; track c.value) { <option [value]="c.value" [selected]="c.value === why()">{{ c.label }}</option> }</select>
          </hydra-field>
          <hydra-field label="Que s'est-il passé ?" for="cd-note"><input #n id="cd-note" class="hy-input" maxlength="300" [value]="note()" (input)="note.set(n.value)" /></hydra-field>
        </div>
        @if (warning(); as w) { <p class="hint wait">{{ w }}</p> }
        <div class="acts">
          <hydra-button icon="ok" [label]="p.canValidate ? 'Ajouter ces jours' : 'Demander ces jours'" [busy]="busy()" [disabled]="!first() || !last() || note().trim().length < 3" [why]="first() && last() ? 'Écrivez le motif.' : 'Choisissez les deux dates.'" (press)="add()" />
          <hydra-button kind="quiet" label="Annuler" (press)="adding.set(false)" />
        </div>
      } @else { <div><hydra-button kind="quiet" icon="add" label="Jours à ajouter à son délai" (press)="adding.set(true)" /></div> }
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    p, ul { margin: 0; }
    .days { font-size: var(--hy-text-l); font-weight: 600; }
    .hint, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .wait { color: var(--hy-wait); }
    ul { display: grid; padding: 0; list-style: none; }
    li { display: grid; gap: var(--hy-1); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); overflow-wrap: anywhere; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2) var(--hy-3); align-items: end; }
    li .acts { align-items: center; }
    .form { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: var(--hy-3); }
    .link { min-height: 0; padding: 0; border: 0; background: none; color: var(--hy-brand-strong); font: inherit; text-decoration: underline; cursor: pointer; }
    .link:focus-visible { outline: 3px solid var(--hy-focus); }
  `,
})
export class ContractDaysComponent {
  readonly contract = input.required<string>();
  readonly page = input.required<FactPage>();
  readonly changed = output<void>();
  private readonly api = inject(FactsApi);
  private readonly msgs = inject(MessageService);
  protected readonly day = dateText;
  protected readonly causes = CAUSES;
  protected readonly look = { ASKED: ['wait', 'À accepter'], ACCEPTED: ['ok', 'Ajoutés'], REFUSED: ['off', 'Refusés'] } as const;
  protected readonly busy = signal(false);
  protected readonly again = signal(false);
  protected readonly adding = signal(false);
  protected readonly order = signal('');
  protected readonly first = signal('');
  protected readonly last = signal('');
  protected readonly why = signal<DayCause>('WEATHER');
  protected readonly note = signal('');
  /** The contract does not say that these days do not count: a person may still accept them. */
  protected readonly warning = computed(() => {
    const said = this.page().facts.find(f => f.kind === 'DAYS_OFF')?.now, why = this.why();
    if (why === 'OTHER' || said?.choice?.split(',').includes(why)) return null;
    return 'Le contrat ne dit pas que ces jours ne comptent pas : celui qui valide décide.';
  });

  protected cause(a: AddedDays): string { return CAUSES.find(c => c.value === a.cause)!.label; }
  protected saveOrder(): void { this.run(this.api.order(this.contract(), this.order()), 'Jour noté', () => this.again.set(false)); }
  protected decide(a: AddedDays, accept: boolean, reason: string | null): void { this.run(this.api.decideDays(this.contract(), a.id, accept, reason), accept ? 'Jours ajoutés à son délai' : 'Jours refusés'); }

  protected add(): void {
    this.run(this.api.addDays(this.contract(), this.first(), this.last(), this.why(), this.note().trim()), this.page().canValidate ? 'Jours ajoutés à son délai' : 'Demande envoyée',
      () => { this.adding.set(false); this.first.set(''); this.last.set(''); this.note.set(''); });
  }

  private run(call: Observable<unknown>, done: string, after?: () => void): void {
    this.busy.set(true);
    call.subscribe({
      next: () => { this.busy.set(false); after?.(); this.msgs.add({ severity: 'success', summary: done }); this.changed.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}
