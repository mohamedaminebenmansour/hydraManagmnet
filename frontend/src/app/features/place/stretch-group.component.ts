import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { localDay } from '@app/core/models/payable.model';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { qty } from '../field/site-day-words';
import { SimpleStretch, StretchApi } from './stretch.api';

/** How long a photo stays on the screen before HYDRA says that it was seen. */
const LOOK_MS = 600;

/** T436 (docs/modules/line/verifier.md VF10 to VF12): the stretches without a difference, each with its photo, then one press. The server chose them; it checks them again at the press. */
@Component({
  selector: 'app-stretch-group',
  imports: [ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>{{ items().length }} morceaux simples, à accepter ensemble</h2>
    <p class="tip">Le chantier et le plan disent pareil, les articles sont connus, rien n'est déjà compté. Regardez chaque photo.</p>
    <ul>@for (s of items(); track s.entryId) { <li [class.off]="out().has(s.entryId)">
      <div class="photos">@for (p of s.photos; track p) { <img #photo [src]="p" [attr.data-photo]="p" [alt]="'Photo : ' + s.step + ', ' + s.where" (load)="watch(photo)" (error)="broken(s)" /> }</div>
      <div class="what"><strong>{{ s.step }}, {{ num(s.metres) }} m</strong><span><bdi>{{ s.line }}</bdi> : {{ s.where }}</span>
        <ul class="parts">@for (a of s.parts; track a.articleId) { <li><bdi>{{ a.label }}</bdi><b>{{ num(a.quantity) }} {{ a.unit }}</b></li> }</ul>
        <small>{{ s.who }}, le {{ day(s.at) }}{{ s.teamName ? ' · fait par ' + s.teamName + ', comme la dernière fois' : '' }}</small>
        <div class="acts"><label><input type="checkbox" [checked]="!out().has(s.entryId)" (change)="toggle(s.entryId)" /> Accepter</label><hydra-button kind="quiet" icon="count" label="Ouvrir" [link]="'/morceau/' + s.entryId" /></div>
      </div></li> }</ul>
    <div class="go"><hydra-button kind="main" icon="approve" [label]="label()" [busy]="busy()" [disabled]="!!why()" [why]="why()" (press)="accept()" /></div>
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); grid-template-columns: minmax(0, 1fr); } h2, p, ul { margin: 0; } h2 { font-size: var(--hy-text-l); } ul { padding: 0; list-style: none; } .tip, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    :host > ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(300px, 100%), 1fr)); gap: var(--hy-3); } :host > ul > li { display: grid; grid-template-rows: auto 1fr; overflow: hidden; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .off .photos, .off .parts { opacity: .55; } .photos { display: grid; gap: 2px; } img { display: block; width: 100%; height: 220px; object-fit: cover; background: var(--hy-info-soft); }
    .what { display: grid; align-content: start; gap: var(--hy-2); min-width: 0; padding: var(--hy-3); overflow-wrap: anywhere; } .parts li { display: flex; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-1) 0; border-top: 1px solid var(--hy-line); } .parts b { white-space: nowrap; }
    .acts { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-2); } label { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); font-weight: 600; cursor: pointer; } input { width: 22px; height: 22px; accent-color: var(--hy-brand); }
  `,
})
export class StretchGroupComponent {
  private readonly api = inject(StretchApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly items = input.required<SimpleStretch[]>();
  /** Some are accepted, or stay apart with a reason: read the page again. */
  readonly done = output<void>();
  /** The ones a person leaves out of this press. */
  protected readonly out = signal<ReadonlySet<string>>(new Set());
  private readonly seen = signal<ReadonlySet<string>>(new Set());
  protected readonly busy = signal(false);
  protected readonly num = qty;
  private readonly timers = new Map<Element, ReturnType<typeof setTimeout>>();
  private readonly eyes = typeof IntersectionObserver === 'undefined' ? null : new IntersectionObserver(all => all.forEach(e => this.look(e)), { threshold: 0.6 });

  private readonly chosen = computed(() => this.items().filter(s => !this.out().has(s.entryId)));
  private readonly left = computed(() => this.chosen().flatMap(s => s.photos).filter(p => !this.seen().has(p)).length);
  protected readonly label = computed(() => { const n = this.chosen().length; return n > 1 ? `Accepter les ${n} morceaux` : 'Accepter ce morceau'; });
  protected readonly why = computed(() => !this.chosen().length ? 'Cochez au moins un morceau.' : this.left() ? (this.left() > 1 ? `Regardez encore ${this.left()} photos.` : 'Regardez encore une photo.') : '');

  constructor() {
    effect(() => { this.items(); untracked(() => this.out.set(new Set())); });
    this.gone.onDestroy(() => { this.eyes?.disconnect(); this.timers.forEach(t => clearTimeout(t)); });
  }

  protected day(at: string): string { return dateText(localDay(new Date(at))); }
  protected toggle(id: string): void { this.out.update(o => { const n = new Set(o); if (!n.delete(id)) n.add(id); return n; }); }
  /** A photo that does not open was not seen: this one is checked alone. */
  protected broken(s: SimpleStretch): void { this.out.update(o => new Set(o).add(s.entryId)); }
  protected watch(img: HTMLImageElement): void { if (this.eyes) this.eyes.observe(img); else this.see(img); }

  private look(e: IntersectionObserverEntry): void {
    clearTimeout(this.timers.get(e.target));
    if (e.isIntersecting) this.timers.set(e.target, setTimeout(() => { this.eyes?.unobserve(e.target); this.see(e.target); }, LOOK_MS));
  }
  private see(img: Element): void { this.seen.update(s => new Set(s).add(img.getAttribute('data-photo')!)); }

  protected accept(): void {
    if (this.busy() || this.why()) return;
    this.busy.set(true);
    this.api.acceptGroup(this.chosen()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: r => {
        this.busy.set(false);
        if (r.accepted) this.msgs.add({ severity: 'success', summary: r.accepted > 1 ? `${r.accepted} morceaux acceptés` : 'Un morceau accepté' });
        if (r.apart.length) this.msgs.add({ severity: 'warn', summary: r.apart.length > 1 ? `${r.apart.length} morceaux restent à part` : 'Un morceau reste à part', detail: r.apart[0].why });
        this.done.emit();
      },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est accepté. Réessayez.') }); },
    });
  }
}
