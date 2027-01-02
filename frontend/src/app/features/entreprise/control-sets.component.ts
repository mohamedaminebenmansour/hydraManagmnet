import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { ControlMode, ControlService, ControlSetLook } from '@app/core/services/control.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { ButtonComponent } from '@app/shared/ui/button.component';

const ICON: Record<string, ChoiceOption['icon']> = { PETITE: 'person', MOYENNE: 'team', GRANDE: 'site' };
const DOES: Record<ControlMode, string> = { OFF: 'ne rien dire', WARN: 'prévenir', REASON: 'demander un motif', SECOND: 'demander une deuxième personne', BLOCK: 'bloquer' };
const times = (n: number) => n === 0 ? 'pas une fois' : n === 1 ? '1 fois' : `${n} fois`;

/** T433 (controles.md CT8, CT9): three ready sets. Looking changes nothing: the gérant reads what the set would have done in the last 30 days, then presses. */
@Component({
  selector: 'app-control-sets',
  imports: [ButtonComponent, ChoiceComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (looks().length) {
      <section aria-label="Trois réglages prêts">
        <h2>Trois réglages prêts</h2>
        <p class="hint">Regardez, puis choisissez. Rien ne change avant votre choix, et chaque contrôle se change encore seul, plus bas.</p>
        <hydra-choice label="Taille de l'entreprise" [options]="options()" [value]="seen()" (valueChange)="seen.set($event)" />
        @if (look(); as l) {
          <div class="look">
            <p>{{ l.who }}</p>
            @if (!l.changes.length) { <p><strong>C'est votre réglage.</strong></p> }
            @else {
              <p role="status"><strong>{{ effect(l) }}</strong></p>
              <ul>
                @for (c of l.changes; track c.code) {
                  <li><span>{{ c.label }}</span><span>{{ does[c.now] }} → <b>{{ does[c.then] }}</b></span><span class="n">{{ times(c.times) }}</span></li>
                }
              </ul>
              <hydra-button kind="main" icon="ok" label="Choisir ce réglage" [busy]="busy()" (press)="choose(l)" />
            }
          </div>
        }
      </section>
    }
  `,
  styles: `
    section, .look { display: grid; gap: var(--hy-2); }
    h2, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .look { padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); justify-items: start; }
    ul { width: 100%; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) 90px; gap: var(--hy-3); padding: var(--hy-2) 0; border-top: 1px solid var(--hy-line); font-size: var(--hy-text-s); }
    .n { text-align: end; color: var(--hy-ink-2); }
    @media (max-width: 480px) { li { grid-template-columns: minmax(0, 1fr) auto; gap: 2px var(--hy-2); } li span:nth-child(2) { grid-row: 2; } }
  `,
})
export class ControlSetsComponent {
  private readonly api = inject(ControlService);
  private readonly msgs = inject(MessageService);
  readonly chosen = output<void>();
  protected readonly does = DOES;
  protected readonly times = times;
  protected readonly looks = signal<ControlSetLook[]>([]);
  protected readonly seen = signal('');
  protected readonly busy = signal(false);
  protected readonly options = computed<ChoiceOption[]>(() => this.looks().map(l => ({ value: l.code, label: l.label, icon: ICON[l.code] ?? 'site' })));
  protected readonly look = computed(() => this.looks().find(l => l.code === this.seen()));

  constructor() { this.load(); }

  /** Read again when a check was changed alone. */
  load(): void {
    this.api.sets().subscribe({ next: l => { this.looks.set(l); if (!this.seen()) this.seen.set(l.find(x => !x.changes.length)?.code ?? ''); }, error: () => this.looks.set([]) });
  }

  /** Counted on what HYDRA wrote down: a check that was silent left nothing to count. */
  protected effect(l: ControlSetLook): string {
    if (!l.asked && !l.stopped) return 'Sur les 30 derniers jours, ce réglage n\'aurait rien arrêté de plus.';
    const parts = [l.asked ? `demandé un motif ${times(l.asked)}` : '', l.stopped ? `refusé ${times(l.stopped)}` : ''].filter(Boolean);
    return `Sur les 30 derniers jours, HYDRA aurait ${parts.join(' et ')}.`;
  }

  protected choose(l: ControlSetLook): void {
    this.busy.set(true);
    this.api.choose(l.code).subscribe({
      next: () => { this.busy.set(false); this.msgs.add({ severity: 'success', summary: 'Enregistré', detail: `${l.label} : ${l.changes.length} contrôles changés.` }); this.load(); this.chosen.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}
