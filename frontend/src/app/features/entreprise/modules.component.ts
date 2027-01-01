import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { serverMessage } from '@app/core/services/bank.service';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { IconName } from '@app/shared/ui/icons';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { ModuleLine, ModulesApi } from './modules.api';

const PICTURE: Record<string, IconName> = {
  SITE: 'work', TICKET: 'problem', MACHINE: 'fuel', QUALITY: 'test', LETTER: 'document', MARKET: 'market', SUBCONTRACT: 'team', PURCHASE: 'buy', STOCK: 'stock', CASH: 'money', COST: 'price', CONTROLE: 'compare',
};

/** T411 « Ce que nous utilisons » (docs/modules/organization/modules.md): what the company does not use goes out of the menu, of « À faire » and of the phone. Nothing is deleted. */
@Component({
  selector: 'app-modules',
  imports: [ButtonComponent, ErrorComponent, IconComponent, LoadingComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Ce que nous utilisons" sub="Mettez de côté ce que votre entreprise n'utilise pas. Rien n'est effacé : vous pouvez le remettre quand vous voulez.">
      <hydra-button action kind="quiet" icon="back" label="Entreprise" link="/entreprise" />
      @if (failed()) { <hydra-error text="Impossible de lire ce que vous utilisez." (retry)="load()" /> }
      @else if (lines(); as all) {
        <p class="count" role="status">{{ used() }} sur {{ all.length }} utilisés</p>
        <ul>
          @for (m of all; track m.code) {
            <li [class.off]="!m.enabled" [attr.aria-label]="m.label">
              <span class="ic"><hydra-icon [name]="picture(m.code)" /></span>
              <div class="words">
                <strong>{{ m.label }}</strong>
                <span class="state" [class.on]="m.enabled"><hydra-icon [name]="m.enabled ? 'ok' : 'stop'" /> {{ m.enabled ? 'Utilisé' : 'Mis de côté' }}</span>
                <p>{{ m.holds }}</p>
                @if (m.enabled && m.waits) { <p class="wait">{{ m.waits === 1 ? '1 ligne attend' : m.waits + ' lignes attendent' }} une personne.</p> }
                @if (m.changedBy) { <p class="who">{{ m.enabled ? 'Remis' : 'Mis de côté' }} par {{ m.changedBy }}, le {{ day(m.changedAt) }}</p> }
              </div>
              @if (m.enabled) { <hydra-button kind="quiet" icon="stop" label="Mettre de côté" [busy]="busy() === m.code" [disabled]="!!busy()" why="Le changement d'avant s'enregistre." (press)="off(m)" /> }
              @else { <hydra-button icon="redo" label="Remettre" [busy]="busy() === m.code" [disabled]="!!busy()" why="Le changement d'avant s'enregistre." (press)="turn(m, true)" /> }
            </li>
          }
        </ul>
        <p class="base">Toujours là : les chantiers, les personnes et leurs droits, les documents, les fournisseurs et l'historique.</p>
      } @else { <hydra-loading /> }
    </hydra-page>
  `,
  styles: `
    .count { margin: 0 0 var(--hy-3); font-weight: 600; } ul { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: var(--hy-3); margin: 0; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: 40px minmax(0, 1fr); align-content: start; gap: var(--hy-2) var(--hy-3); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    li.off { background: var(--hy-ground); border-style: dashed; } li hydra-button { grid-column: 2; justify-self: start; }
    .ic { display: grid; place-items: center; width: 40px; height: 40px; border-radius: var(--hy-r); background: var(--hy-brand-soft); color: var(--hy-brand-strong); font-size: var(--hy-text-l); }
    .off .ic { background: var(--hy-surface); color: var(--hy-ink-2); } .words { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); } .words p { flex-basis: 100%; margin: 0; color: var(--hy-ink-2); }
    .state { display: inline-flex; align-items: center; gap: var(--hy-1); font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-ink-2); } .state.on { color: var(--hy-ok); }
    .words .wait { color: var(--hy-wait); font-weight: 600; } .words .who { font-size: var(--hy-text-s); } .base { margin: var(--hy-4) 0 0; color: var(--hy-ink-2); }
    @media (max-width: 860px) { ul { grid-template-columns: minmax(0, 1fr); } }
  `,
})
export class ModulesComponent {
  private readonly api = inject(ModulesApi);
  private readonly auth = inject(AuthService);
  private readonly asker = inject(AskService);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  protected readonly lines = signal<ModuleLine[] | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal('');
  protected readonly used = computed(() => (this.lines() ?? []).filter(m => m.enabled).length);

  constructor() { this.load(); }

  protected picture(code: string): IconName { return PICTURE[code] ?? 'settings'; }
  protected day(at: string | null): string { return at ? new Date(at).toLocaleDateString('fr-FR') : ''; }
  protected load(): void {
    this.failed.set(false);
    this.api.lines().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: l => this.lines.set(l), error: () => this.failed.set(true) });
  }

  /** The menu of everybody changes: what is lost is said before, never after. */
  protected async off(m: ModuleLine): Promise<void> {
    const waits = m.waits ? ` ${m.waits === 1 ? '1 ligne attend encore : elle ne sera' : m.waits + ' lignes attendent encore : elles ne seront'} plus dans « À faire ».` : '';
    if (await this.asker.ask({ title: `Mettre « ${m.label} » de côté ?`, text: `${m.loses}${waits} La page sort du menu de tout le monde. Rien n'est effacé.`, yes: 'Oui, mettre de côté' })) this.turn(m, false);
  }

  protected turn(m: ModuleLine, on: boolean): void {
    if (this.busy()) return;
    this.busy.set(m.code);
    this.api.turn(m.code, on).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: l => { this.busy.set(''); this.lines.set(l); this.auth.check().subscribe(); this.msgs.add({ severity: 'success', summary: `« ${m.label} » est ${on ? 'de retour' : 'mis de côté'}` }); },
      error: err => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'a changé. Réessayez.') }); },
    });
  }
}
