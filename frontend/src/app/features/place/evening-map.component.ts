import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { Evening, EveningSite } from './place.api';
import { alertLine, count, newsSay, waitSay, workSay } from './place-words';
import { Marker, SiteMapComponent } from './site-map.component';

/** T275 (docs/modules/place/carte.md CA8): the control tower. One sign for each chantier: something to look at, no news, or news. */
export function siteSign(s: EveningSite): { look: Marker['look']; icon: Marker['icon']; say: string } {
  const n = s.alerts.length + s.waiting.length + s.more;
  if (n) return { look: 'bad', icon: 'problem', say: `${s.name} : ${count(n, 'chose à regarder', 'choses à regarder')}` };
  return s.news ? { look: 'info', icon: 'site', say: `${s.name} : des nouvelles, rien de spécial` } : { look: 'old', icon: 'waiting', say: `${s.name} : pas de nouvelle` };
}

@Component({
  selector: 'app-evening-map',
  imports: [ButtonComponent, IconComponent, RouterLink, SiteMapComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (markers().length) { <app-site-map [markers]="markers()" [background]="background()" [chosen]="chosen()" (pick)="shown.set([$event])" (several)="shown.set($event)" />
      <p class="key"><span><i class="bad"></i> quelque chose à regarder</span><span><i class="info"></i> des nouvelles</span><span><i class="old"></i> pas de nouvelle</span></p> }
    @for (s of cards(); track s.projectId) {
      <section class="card" [attr.aria-label]="s.name"><h2><bdi>{{ s.name }}</bdi></h2>
        <ul>
          @if (quiet(s)) { <li><hydra-icon name="waiting" /> {{ quiet(s) }}</li> }
          @for (a of alerts(s); track $index) { <li><hydra-icon [name]="a.icon" /> <a [routerLink]="a.link">{{ a.title }}</a>, {{ a.say }}</li> }
          @for (w of s.waiting; track w.id) { <li><hydra-icon name="team" /> {{ w.who }} : {{ w.what }} ({{ wait(w) }})</li> }
          @for (w of s.works; track $index) { <li><hydra-icon name="read" /> {{ work(w) }}</li> }
        </ul>
        <footer><hydra-button icon="map" label="Voir le chantier" link="/avancement" [params]="{ chantier: s.projectId, vue: 'carte' }" /><hydra-button kind="quiet" icon="close" label="Fermer" (press)="shown.set([])" /></footer></section>
    }
    @if (nowhere().length) { <section class="card" aria-label="Sans position"><h2>Pas encore sur la carte</h2><ul>@for (s of nowhere(); track s.projectId) { <li><a routerLink="/avancement" [queryParams]="{ chantier: s.projectId, vue: 'carte' }">{{ s.name }}</a>, {{ sign(s).look === 'bad' ? 'quelque chose à regarder' : s.news ? 'des nouvelles' : 'pas de nouvelle' }}</li> }</ul></section> }
  `,
  styles: `
    :host { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .key { display: flex; flex-wrap: wrap; gap: var(--hy-1) var(--hy-4); margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); } .key span { display: inline-flex; align-items: center; gap: var(--hy-1); }
    i { width: 14px; height: 14px; border-radius: 3px; background: var(--hy-bad); } .info { background: var(--hy-info); } .old { border: 2px solid var(--hy-field-line); border-radius: 50%; background: var(--hy-surface); }
    .card { padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2 { margin: 0 0 var(--hy-2); font-size: var(--hy-text-l); overflow-wrap: anywhere; }
    ul { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; } li { overflow-wrap: anywhere; } li hydra-icon { margin-right: var(--hy-2); color: var(--hy-ink-2); }
    a { color: var(--hy-brand-strong); } a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    footer { display: flex; flex-wrap: wrap; gap: var(--hy-2); margin-top: var(--hy-3); }
  `,
})
export class EveningMapComponent {
  readonly evening = input.required<Evening>();
  readonly background = input(false);
  protected readonly shown = signal<string[]>([]);
  protected readonly chosen = computed(() => this.shown()[0] ?? '');
  protected readonly markers = computed<Marker[]>(() => this.evening().sites.filter(s => s.lat != null && s.lng != null).map(s => ({ id: s.projectId, lat: s.lat!, lng: s.lng!, ...siteSign(s) })));
  protected readonly nowhere = computed(() => this.evening().sites.filter(s => s.lat == null || s.lng == null));
  protected readonly cards = computed(() => this.evening().sites.filter(s => this.shown().includes(s.projectId)));
  protected readonly sign = siteSign;
  protected readonly quiet = (s: EveningSite) => newsSay(s, this.evening().day);
  protected readonly alerts = (s: EveningSite) => s.alerts.map(alertLine);
  protected readonly wait = waitSay;
  protected readonly work = workSay;
}
