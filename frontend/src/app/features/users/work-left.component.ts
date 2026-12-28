import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MessageService } from 'primeng/api';
import { WorkLeft } from '@app/core/models/user.model';
import { UserService } from '@app/core/services/user.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';

const many = (n: number, one: string, more: string) => (n === 1 ? `1 ${one}` : `${n} ${more}`);

/** T336: what waits for a person who leaves, and to whom the gérant gives it. */
@Component({
  selector: 'app-work-left',
  imports: [ButtonComponent, FieldComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (left(); as l) {
      @if (l.tickets + l.steps) {
        <section>
          <p class="line"><hydra-icon name="todo" /><b>{{ text() }}</b></p>
          @if (l.people.length) {
            <hydra-field label="Confier à" for="wl-who" help="Chacun reçoit ce que son rôle permet. Ce qui reste sera encore à confier.">
              <select id="wl-who" class="hy-input" (change)="to.set($any($event.target).value)">
                @for (p of l.people; track p.id) { <option [value]="p.id" [selected]="p.id === to()">{{ p.name }}{{ p.role ? ', ' + p.role : '' }} ({{ p.takes }} sur {{ l.tickets + l.steps }})</option> }
              </select>
            </hydra-field>
            <hydra-button icon="person" label="Confier" [busy]="busy()" (press)="give()" />
          } @else { <p class="hint">Le gérant peut confier ce travail à une autre personne.</p> }
        </section>
      } @else if (done()) { <p class="ok" role="status"><hydra-icon name="ok" /> Tout son travail est confié.</p> }
    }
    @if (failed()) { <p class="bad" role="alert">{{ failed() }}</p> }
  `,
  styles: [`
    section { display: grid; gap: var(--hy-3); margin: 0 0 var(--hy-4); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); }
    p { margin: 0; }
    .line { display: flex; gap: var(--hy-2); }
    .hint { color: var(--hy-ink-2); }
    .ok { color: var(--hy-ok); margin-block-end: var(--hy-3); }
    .bad { color: var(--hy-bad); }
  `],
})
export class WorkLeftComponent {
  private readonly api = inject(UserService);
  private readonly msgs = inject(MessageService);

  readonly person = input.required<string>();
  protected readonly left = signal<WorkLeft | null>(null);
  protected readonly to = signal('');
  protected readonly busy = signal(false);
  protected readonly done = signal(false);
  protected readonly failed = signal('');
  protected readonly text = computed(() => {
    const l = this.left()!;
    return [l.tickets ? many(l.tickets, 'signalement ouvert', 'signalements ouverts') : '', l.steps ? many(l.steps, 'validation', 'validations') : ''].filter(Boolean).join(' et ')
      + (l.tickets + l.steps === 1 ? ' attend cette personne.' : ' attendent cette personne.');
  });

  constructor() {
    effect(onCleanup => {
      const id = this.person();
      const sub = untracked(() => this.api.workLeft(id).subscribe({ next: l => this.show(l), error: () => this.failed.set('Son travail en attente n\'a pas pu être lu.') }));
      onCleanup(() => sub.unsubscribe());
    });
  }

  private show(l: WorkLeft): void { this.left.set(l); this.to.set(l.people[0]?.id ?? ''); }

  protected give(): void {
    if (this.busy() || !this.to()) { return; }
    const name = this.left()!.people.find(p => p.id === this.to())?.name;
    this.busy.set(true);
    this.failed.set('');
    this.api.giveWork(this.person(), this.to()).subscribe({
      next: l => { this.busy.set(false); this.done.set(true); this.msgs.add({ severity: 'success', summary: `Confié à ${name}` }); this.show(l); },
      error: e => { this.busy.set(false); this.failed.set(e?.error?.message ?? 'Non enregistré. Réessayez.'); },
    });
  }
}
