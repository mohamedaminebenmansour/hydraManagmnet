import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { IconComponent } from '@app/shared/ui/icon.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { SiteState } from './dashboard.api';
import { lookedText, problemLine, progressBars } from './site-state-words';

/** T72 (docs/modules/project/page-du-chantier.md): where the chantier is, and what is wrong on it. It only shows what the server sent. */
@Component({
  selector: 'app-site-state',
  imports: [IconComponent, ListRowComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section aria-labelledby="ss-p">
      <h2 id="ss-p">Avancement</h2>
      <div class="card bars">
        @for (b of bars(); track b.label) {
          <div class="bar">
            <span class="top"><span>{{ b.label }}</span><strong>{{ b.value }}</strong></span>
            @if (b.percent != null) { <span class="track" aria-hidden="true"><span [style.width.%]="b.percent > 100 ? 100 : b.percent"></span></span> }
            <span class="note">{{ b.note }}</span>
          </div>
        }
      </div>
    </section>
    @if (state().looked.length) {
      <section aria-labelledby="ss-x">
        <h2 id="ss-x">Problèmes</h2>
        <div class="card">
          @for (p of problems(); track p.code) {
            @if (p.link) { <hydra-list-row [icon]="p.icon" [title]="p.title" [detail]="p.detail" [late]="p.late" [link]="p.link" [params]="p.params" /> }
            @else { <p class="row"><span class="ic"><hydra-icon [name]="p.icon" /></span><span><strong>{{ p.title }}</strong><em>{{ p.detail }}</em></span></p> }
          } @empty { <p class="row good"><span class="ic"><hydra-icon name="ok" /></span><span><strong>Aucun problème trouvé</strong></span></p> }
          <p class="looked">{{ looked() }}</p>
        </div>
      </section>
    }
  `,
  styles: `
    :host { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: var(--hy-6) var(--hy-4); }
    section { display: grid; grid-template: auto 1fr / minmax(0, 1fr); gap: var(--hy-3); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    .card { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    .bars { display: grid; align-content: start; gap: var(--hy-4); padding: var(--hy-4); }
    .bar { display: grid; gap: var(--hy-1); }
    .top { display: flex; justify-content: space-between; gap: var(--hy-3); }
    strong { font-weight: 700; font-variant-numeric: tabular-nums; }
    .track { height: var(--hy-2); border-radius: var(--hy-r-s); background: var(--hy-line); overflow: hidden; }
    .track span { display: block; height: 100%; background: var(--hy-brand); }
    .note, em, .looked { font-size: var(--hy-text-s); font-style: normal; color: var(--hy-ink-2); }
    p { margin: 0; }
    .row { display: flex; align-items: center; gap: var(--hy-3); min-height: 64px; box-sizing: border-box; padding: var(--hy-3) var(--hy-4); border-bottom: 1px solid var(--hy-line); }
    .row em { display: block; }
    .ic { display: grid; place-items: center; flex: none; width: 40px; height: 40px; border-radius: var(--hy-r); background: var(--hy-brand-soft); color: var(--hy-brand-strong); }
    .good .ic { background: var(--hy-ok-soft); color: var(--hy-ok); }
    .looked { padding: var(--hy-3) var(--hy-4); }
    @media (max-width: 860px) { :host { grid-template-columns: minmax(0, 1fr); } }
  `,
})
export class SiteStateComponent {
  private readonly auth = inject(AuthService);
  readonly state = input.required<SiteState>();
  readonly siteId = input.required<string>();
  readonly today = input.required<string>();
  protected readonly bars = computed(() => progressBars(this.state().progress));
  protected readonly problems = computed(() => this.state().problems.map(p => problemLine(p, this.siteId(), this.today(), this.auth.can(PERM.FIELD_CREATE))));
  protected readonly looked = computed(() => lookedText(this.state().looked));
}
