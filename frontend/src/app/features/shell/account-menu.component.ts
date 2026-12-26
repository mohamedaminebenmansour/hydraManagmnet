import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MenuEntry } from '@app/core/modules/menu';
import { initials } from '@app/shared/hydra-design';
import { IconComponent } from '@app/shared/ui/icon.component';
import { ArabicService } from '@app/core/arabic.service';

/** The person's name, top right: own account, the pages that are not a place of work, sign out. */
@Component({
  selector: 'app-account-menu',
  imports: [RouterLink, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:click)': 'outside($event)', '(keydown.escape)': 'close(true)' },
  template: `
    <details>
      <summary [attr.aria-label]="'Mon compte : ' + name()"><em>{{ name() }}</em><span class="face" aria-hidden="true">{{ letters() }}</span></summary>
      <div class="list">
        <a routerLink="/mon-compte" (click)="close()"><hydra-icon name="person" />Mon compte</a>
        @for (p of pages(); track p.path) {
          <a [routerLink]="p.path" (click)="close()"><hydra-icon name="history" />{{ p.tab.label }}</a>
        }
        <a routerLink="/fiche-de-role/moi" (click)="close()"><hydra-icon name="document" />Ma fiche</a>
        <button type="button" (click)="close(); trouble.emit()"><hydra-icon name="info" />Un souci ?</button>
        <button type="button" [attr.aria-pressed]="arabic.on()" (click)="arabic.change(!arabic.on())"><hydra-icon [name]="arabic.on() ? 'ok' : 'read'" /><span>Mots en arabe <bdi lang="ar">العربية</bdi></span></button>
        <button type="button" (click)="signOut.emit()"><hydra-icon name="signOut" />Se déconnecter</button>
      </div>
    </details>
  `,
  styles: `
    details { position: relative; }
    summary { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); list-style: none; cursor: pointer; border-radius: var(--hy-r); }
    summary::-webkit-details-marker { display: none; }
    em { font-style: normal; font-weight: 600; white-space: nowrap; }
    .face { display: grid; place-items: center; width: 36px; height: 36px; border-radius: 50%; background: var(--hy-brand-soft);
      color: var(--hy-brand-strong); font-size: var(--hy-text-s); font-weight: 700; }
    .list { position: absolute; right: 0; top: 100%; z-index: 1001; display: grid; min-width: 210px; margin-top: var(--hy-1); padding: var(--hy-1);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); box-shadow: var(--hy-shadow); }
    a, button { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 0;
      border-radius: var(--hy-r-s); background: none; color: var(--hy-ink); font: 500 var(--hy-text)/1.3 var(--hy-font); text-align: left;
      text-decoration: none; cursor: pointer; }
    a:hover, button:hover { background: var(--hy-ground); }
    :focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -2px; }
    @media (max-width: 860px) { em { display: none; } }
  `,
})
export class AccountMenuComponent {
  readonly name = input.required<string>();
  readonly pages = input<MenuEntry[]>([]);
  readonly signOut = output<void>();
  readonly trouble = output<void>();
  /** T230: for this device; the menu stays open, so the change is seen at once. */
  protected readonly arabic = inject(ArabicService);
  protected readonly letters = computed(() => initials(this.name()));
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  protected close(focus = false): void {
    const list = this.host.nativeElement.querySelector('details');
    if (!list?.open) return;
    list.open = false;
    if (focus) list.querySelector('summary')?.focus();
  }

  protected outside(e: Event): void {
    if (!this.host.nativeElement.contains(e.target as Node)) this.close();
  }
}
