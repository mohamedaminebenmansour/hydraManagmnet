import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { IconComponent } from './icon.component';
import { IconName } from './icons';

export type AlertTone = 'info' | 'wait' | 'bad' | 'ok';
const ICON: Record<AlertTone, IconName> = { info: 'info', wait: 'late', bad: 'refused', ok: 'approve' };

/**
 * What happened, then what to do, where the person looks. It never leaves by itself.
 * `<hydra-alert tone="bad" title="Paiement refusé" text="La caisse est vide. Choisissez une autre source." />`
 * `closable` adds the cross; a button goes inside the tag.
 */
@Component({
  selector: 'hydra-alert',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div [class]="'box ' + tone()" [attr.role]="tone() === 'bad' ? 'alert' : 'status'">
      <hydra-icon [name]="icon()" />
      <div class="said"><strong>{{ title() }}</strong>@if (text()) { <span>{{ text() }}</span> }<ng-content /></div>
      @if (closable()) { <button type="button" [attr.aria-label]="'Fermer : ' + title()" (click)="closed.emit()"><hydra-icon name="close" /></button> }
    </div>
  `,
  styles: `
    :host { display: block; }
    .box { display: flex; align-items: flex-start; gap: var(--hy-3); padding: var(--hy-3) var(--hy-4); border-radius: var(--hy-r); color: var(--hy-ink); }
    .box > hydra-icon { font-size: var(--hy-text-l); line-height: 1.4; }
    .said { flex: 1; min-width: 0; display: grid; gap: var(--hy-1); justify-items: start; overflow-wrap: anywhere; }
    .info { background: var(--hy-info-soft); } .info > hydra-icon, .info strong { color: var(--hy-info); }
    .wait { background: var(--hy-wait-soft); } .wait > hydra-icon, .wait strong { color: var(--hy-wait); }
    .bad { background: var(--hy-bad-soft); } .bad > hydra-icon, .bad strong { color: var(--hy-bad); }
    .ok { background: var(--hy-ok-soft); } .ok > hydra-icon, .ok strong { color: var(--hy-ok); }
    button { flex: none; display: grid; place-items: center; width: var(--hy-touch); height: var(--hy-touch); margin: calc(-1 * var(--hy-2)) calc(-1 * var(--hy-2)) 0 0;
      border: 0; border-radius: var(--hy-r-s); background: none; color: var(--hy-ink-2); cursor: pointer; }
    button:hover { background: var(--hy-surface); }
    button:focus-visible { outline: 2px solid var(--hy-focus); }
  `,
})
export class AlertComponent {
  readonly tone = input<AlertTone>('info');
  readonly title = input.required<string>();
  readonly text = input<string | undefined>('');
  readonly closable = input(false);
  readonly closed = output<void>();
  protected readonly icon = computed(() => ICON[this.tone()]);
}
