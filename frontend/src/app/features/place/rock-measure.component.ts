import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { qty } from '../field/site-day-words';
import { PlaceApi, PlacePage, RockPiece } from './place.api';
import { Stretch, WhereComponent } from './where.component';

/** T399 (RC9): the office measures between two points of the plan. It opens on what the site said, to correct after the tape. */
@Component({
  selector: 'app-rock-measure',
  imports: [ButtonComponent, PanelComponent, WhereComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Mesurer le rocher" [(open)]="open" [dirty]="moved()">
      <div class="form">
        <p class="box">{{ of() ? 'Le chantier a dit ' + metres(of()!.said ?? of()!.metres) + ' m. Mesurez avec un ruban, entre les points du plan, puis corrigez ici.' : 'Mesurez avec un ruban, entre les points du plan.' }}</p>
        <app-where [lines]="lines()" [start]="start()" (said)="where.set($event)" />
        @if (length() > 0) { <p role="status"><strong>{{ metres(length()) }} m de rocher</strong></p> }
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer la mesure" [busy]="busy()" [disabled]="!(length() > 0)" why="Dites où il commence et où il finit." (press)="save()" />
    </hydra-panel>
  `,
  styleUrl: './place-form.scss',
})
export class RockMeasureComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly page = input.required<PlacePage>();
  readonly saved = output<void>();
  protected readonly open = signal(false);
  protected readonly of = signal<RockPiece | null>(null);
  protected readonly lines = signal<PlacePage['lines']>([]);
  protected readonly start = signal<Stretch | null>(null);
  protected readonly where = signal<Stretch | null | undefined>(null);
  protected readonly busy = signal(false);
  protected readonly metres = qty;
  protected readonly length = () => { const w = this.where(); return w ? Math.round((w.to - w.from) * 100) / 100 : 0; };
  protected readonly moved = () => { const w = this.where(), s = this.start(); return !!w && !!s && (w.from !== s.from || w.to !== s.to); };
  private id = '';

  show(r: RockPiece | null): void {
    this.id = crypto.randomUUID();
    const line = this.page().lines.find(l => l.id === r?.lineId);
    this.of.set(r);
    this.lines.set(line ? [line] : this.page().lines);
    const at = line && r ? { line, from: r.from, to: r.to } : null;
    this.start.set(at); this.where.set(at);
    this.open.set(true);
  }
  protected save(): void {
    const w = this.where();
    if (!w || this.busy()) return;
    this.busy.set(true);
    this.api.measureRock({ id: this.id, lineId: w.line.id, piece: this.of()?.id ?? null, from: w.from, to: w.to }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: `Mesuré : ${qty(this.length())} m. Le client peut signer.` }); this.saved.emit(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); },
    });
  }
}
