import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { MyNotices, NoticeService, hour } from '@app/core/services/notice.service';

/** T81, MM7: « E-mail du matin » of « Mon compte »: I want it or not. Hidden when it cannot be read: the page stays usable. */
@Component({
  selector: 'app-notice-choice',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (mine(); as m) {
      <h2>E-mail du matin</h2>
      <label><input type="checkbox" [checked]="m.daily" [disabled]="busy()" (change)="choose(!m.daily)" /> Recevoir chaque matin ce qui attend mon action</label>
      <p>{{ m.companyOn ? 'Envoyé à ' + at(m) + ', sauf le dimanche et pendant vos absences. Rien ne vous attend : pas d\\'e-mail.'
        : 'Votre société ne l\\'a pas encore activé. Votre choix est gardé.' }}</p>
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    :host:empty { display: none; }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    label { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); font-weight: 600; cursor: pointer; }
    input { flex: none; width: 20px; height: 20px; margin: 0; accent-color: var(--hy-brand); }
    p { margin: 0; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
  `,
})
export class NoticeChoiceComponent {
  private readonly api = inject(NoticeService);
  private readonly msgs = inject(MessageService);
  protected readonly mine = signal<MyNotices | null>(null);
  protected readonly busy = signal(false);

  constructor() {
    this.api.mine().subscribe({ next: m => this.mine.set(m), error: () => this.mine.set(null) });
  }

  protected at(m: MyNotices): string { return hour(m.dailyAt); }

  protected choose(daily: boolean): void {
    this.busy.set(true);
    this.api.choose(daily).subscribe({
      next: m => { this.busy.set(false); this.mine.set(m); this.msgs.add({ severity: 'success', summary: daily ? 'Vous recevrez l\'e-mail du matin' : 'Vous ne recevrez plus l\'e-mail du matin' }); },
      error: err => {
        this.busy.set(false);
        this.mine.update(m => m && { ...m }); // the box goes back to what is saved
        this.msgs.add({ severity: 'error', summary: 'Choix non enregistré', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }
}
