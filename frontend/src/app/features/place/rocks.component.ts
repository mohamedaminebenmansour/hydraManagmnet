import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PlaceApi, PlacePage, RockMark } from './place.api';

/** T398 (docs/modules/place/rocher.md): the rock begun and not ended, and an end that finds no beginning. No metres here: nothing is assumed between two places. */
@Component({
  selector: 'app-rocks',
  imports: [ButtonComponent, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (marks().length) {
      <section aria-label="Rocher à finir">
        <h2>Rocher à finir ({{ marks().length }})</h2>
        <p>Rien n'est compté avant de savoir où il commence et où il finit. Le chantier le dit au téléphone, même un autre jour.</p>
        <ul>@for (m of marks(); track m.id) {
          <li>
            @if (m.photo) { <a [href]="m.photo" target="_blank" rel="noopener"><img [src]="m.photo" alt="Photo du rocher" loading="lazy" /></a> }
            <span class="what"><b>{{ m.state === 'OPEN' ? 'Commence' : 'Finit, sans début' }} {{ m.where }}</b><small><bdi>{{ m.line }}</bdi> · {{ m.who }}, {{ m.at | date: 'dd/MM, HH:mm' }}</small>@if (m.proof) { <small>{{ m.proof }}</small> }</span>
            @if (m.mine || page().mayPlan) { <hydra-button kind="quiet" icon="remove" label="Retirer" [busy]="busy() === m.id" (press)="remove(m)" /> }
          </li>
        }</ul>
      </section>
    }
  `,
  styles: `
    section { display: grid; gap: var(--hy-2); margin-top: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    h2, p, ul { margin: 0; } h2 { font-size: var(--hy-text-l); } p, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); } ul { display: grid; gap: var(--hy-3); padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; gap: var(--hy-3); align-items: center; padding-top: var(--hy-3); border-top: 1px solid var(--hy-line); }
    img { display: block; width: 72px; height: 72px; border-radius: var(--hy-r-s); object-fit: cover; }
    .what { flex: 1 1 220px; min-width: 0; } small { display: block; }
  `,
})
export class RocksComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly gone = inject(DestroyRef);
  readonly page = input.required<PlacePage>();
  readonly changed = output<void>();
  protected readonly marks = computed(() => this.page().rocks ?? []);
  protected readonly busy = signal('');

  protected async remove(m: RockMark): Promise<void> {
    if (!await this.asker.ask({ title: 'Retirer cette marque ?', text: 'Le téléphone ne la montre plus. Elle reste dans l\'historique.', yes: 'Oui, retirer', danger: true })) return;
    this.busy.set(m.id);
    this.api.removeRock(m.id).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(''); this.changed.emit(); },
      error: err => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est retiré. Réessayez.') }); },
    });
  }
}
