import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { serverMessage } from '@app/core/services/bank.service';
import { dateText } from '@app/shared/forms/date-text';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { SHEETS } from './sheets';
import { ArabicRead, TrialApi } from './trial.api';

/** T189 (TR11, TR12): the sheets of every role, and who said that the Arabic was read. */
@Component({
  selector: 'app-role-sheets',
  imports: [ButtonComponent, ListRowComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Une fiche par rôle" sub="Une page à imprimer. Une personne qui n'a jamais vu HYDRA fait son travail principal avec cette page seule.">
      @for (s of sheets; track s.role) { <hydra-list-row icon="person" [title]="s.title.fr" [detail]="s.act.fr" [link]="'/fiche-de-role/' + s.role" /> }
      @if (arabic(); as a) {
        <p>@if (a.read) { Texte arabe relu, dit par {{ a.by }} le {{ day(a.at!.slice(0, 10)) }}. }
          @else { <strong>Le texte arabe est à relire</strong> par une personne qui lit l'arabe. Avant cela, « À relire » est imprimé sur la fiche. }</p>
        @if (gerant) { <hydra-button [icon]="a.read ? 'redo' : 'ok'" [label]="a.read ? 'Remettre à relire' : 'Le texte arabe a été relu'" [busy]="busy()" (press)="mark(!a.read)" /> }
      }
    </hydra-page>
  `,
  styles: `p { margin: var(--hy-4) 0 var(--hy-2); }`,
})
export class RoleSheetsComponent {
  private readonly api = inject(TrialApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly gone = inject(DestroyRef);
  protected readonly sheets = SHEETS;
  protected readonly day = dateText;
  protected readonly gerant = !!inject(AuthService).me()?.isOwner;
  protected readonly arabic = signal<ArabicRead | null>(null);
  protected readonly busy = signal(false);

  constructor() { this.load(); }

  private load(): void { this.api.arabic().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: a => this.arabic.set(a), error: () => this.arabic.set(null) }); }

  protected async mark(read: boolean): Promise<void> {
    if (read && !await this.asker.ask({ title: 'Le texte arabe a été relu ?', text: "Une personne qui lit l'arabe a lu les trois fiches du chantier, ligne par ligne. Votre nom et la date sont gardés.", yes: 'Oui, relu' })) return;
    this.busy.set(true);
    this.api.arabicRead(read).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.load(); }, error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Essayez encore.') }); },
    });
  }
}
