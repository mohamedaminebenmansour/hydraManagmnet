import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { Need, PlaceApi, Special } from './place.api';
import { arrivalSay, specialState, specialTone } from './problem-words';

/** T271: the difficult places of one line, the nearest first, with what must be ready. The site ticks, the office plans. */
@Component({
  selector: 'app-specials',
  imports: [ArabicComponent, ButtonComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (s of specials(); track s.id) {
      <section [attr.aria-label]="s.kind">
        <header><h3>{{ s.kind }}<hydra-ar [of]="s.kind" /><small>{{ s.where }}{{ s.note ? ' · ' + s.note : '' }}</small></h3><hydra-status [tone]="tone(s)" [label]="state(s)" />
          @if (mayPlan()) { <hydra-button kind="quiet" icon="sign" label="Modifier" (press)="edit.emit(s)" /> }</header>
        <p>{{ arrival(s) }}</p>
        <div>@for (n of s.needs; track n.id) { <label><input type="checkbox" [checked]="n.ready" [disabled]="!maySay() || busy() === n.id" (change)="tick(n)" /> <span>{{ n.label }}@if (n.ready && n.who) { <small>prêt, dit par {{ n.who }}</small> }</span></label> }</div>
      </section>
    }
  `,
  styles: `
    section { padding: var(--hy-3) var(--hy-4); border-top: 1px solid var(--hy-line); }
    header { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-3); }
    h3 { flex: 1 1 200px; margin: 0; font-size: var(--hy-text); } p { margin: var(--hy-1) 0; color: var(--hy-ink-2); }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    div { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 0 var(--hy-4); }
    label { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); }
    input { flex: none; width: 22px; height: 22px; } input:focus-visible { outline: 3px solid var(--hy-focus); }
  `,
})
export class SpecialsComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly specials = input.required<Special[]>();
  readonly mayPlan = input(false);
  readonly maySay = input(false);
  readonly edit = output<Special>();
  readonly changed = output<void>();
  protected readonly busy = signal('');
  protected readonly tone = specialTone;
  protected readonly state = specialState;
  protected readonly arrival = arrivalSay;

  protected tick(n: Need): void {
    this.busy.set(n.id);
    this.api.ready(n.id, !n.ready).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(''); this.changed.emit(); },
      error: err => { this.busy.set(''); this.changed.emit(); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); },
    });
  }
}
