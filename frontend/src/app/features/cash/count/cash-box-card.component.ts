import { ChangeDetectionStrategy, Component, effect, inject, input, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { InputNumberModule } from 'primeng/inputnumber';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CashPot, formatAmount, formatDate } from '@app/core/models/cash.model';
import { BoxState } from '@app/core/models/cash-count.model';
import { UserOptionDto } from '@app/core/models/user.model';
import { serverMessage } from '@app/core/services/bank.service';
import { CashCountService } from '@app/core/services/cash-count.service';
import { UserService } from '@app/core/services/user.service';
import { CountDialogComponent } from './count-dialog.component';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';

/**
 * V1.4 (D144) — on the page of a cash box: last count, « Compter la caisse », what brings it back to its fixed float,
 * and for who manages the boxes: float, frequency, surprise count. Opens the count directly with ?compter=1.
 */
@Component({
    selector: 'app-cash-box-card',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [ButtonComponent, FormsModule, RouterLink, ButtonModule, DialogModule, InputNumberModule, InputTextModule, NumberInputComponent, SelectModule,
        CountDialogComponent],
    template: `
    @if (box(); as b) {
      <section class="cbc" aria-label="Comptage de la caisse">
        <div class="line">
          <span [class.late]="b.overdue">
            <i class="pi" [class]="b.overdue ? 'pi-exclamation-triangle' : 'pi-calculator'" aria-hidden="true"></i>
            @if (b.lastCountAt) { Dernier comptage : <strong>{{ date(b.lastCountAt) }}</strong> ({{ b.lastNumber }}) }
            @else if (b.untouched) { &ngsp;<strong>Quel était l'argent au départ ?</strong> Comptez-le : HYDRA l'écrit comme solde de départ. }
            @else { Cette caisse n'a jamais été comptée }
            @if (b.overdue) { — à compter maintenant }
          </span>
          @if (b.floatAmount != null) {
            <span>Fonds fixe : <strong>{{ fmt(b.floatAmount) }}</strong></span>
            @if (b.balance == null) {} @else if (b.balance > b.floatAmount) {
              <span class="late"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> Au-dessus du fonds fixe</span>
            } @else if (b.balance < b.floatAmount * 0.2) {
              <span class="late"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> Presque vide</span>
            }
          }
          @if (b.openGaps > 0) {
            <a [routerLink]="'/tresorerie/ecarts'" [queryParams]="{ state: 'OPEN', potId: b.potId }">
              <i class="pi pi-hourglass" aria-hidden="true"></i> {{ b.openGaps }} {{ b.openGaps === 1 ? 'écart' : 'écarts' }} à décider</a>
          }
        </div>
        @if (!b.holderName) {
          <p class="hint"><i class="pi pi-info-circle" aria-hidden="true"></i>
            Cette caisse n'a pas de détenteur : personne ne confirme l'argent reçu. Choisissez-en un dès que possible.</p>
        }
        <div class="line">
          @if (b.canCount) {
            <hydra-button [label]="b.untouched ? 'Compter pour le départ' : 'Compter la caisse'" icon="count" kind="main" (press)="countVisible.set(true)" />
          }
          @if (canDraft && (b.toRefill ?? 0) > 0) {
            <hydra-button label="Réapprovisionner" icon="more" [params]="{ type: 'TRANSFER', toPotId: b.potId, amount: b.toRefill, label: 'Réapprovisionnement de la caisse' }" link="/tresorerie/operations/new" />
          }
          <hydra-button label="Comptages" icon="todo" kind="quiet" [params]="{ potId: b.potId }" link="/tresorerie/comptages" />
          @if (canManage) {
            <hydra-button label="Comptage surprise" icon="read" kind="quiet" (press)="openSurprise()" />
            <hydra-button label="Réglages" icon="settings" kind="quiet" (press)="openSettings(b)" />
          }
        </div>
      </section>
      <app-count-dialog [potId]="b.potId" [requestId]="b.requestId" [(visible)]="countVisible" (counted)="afterCount()" />
    }

    <p-dialog header="Réglages de la caisse" [(visible)]="settingsVisible" [modal]="true" [style]="{ width: 'min(440px, 96vw)' }">
      <div class="field">
        <label for="cbc-float">Fonds fixe (TND)</label>
        <p-inputnumber locale="fr-FR" inputId="cbc-float" [(ngModel)]="floatAmount" mode="decimal" [min]="0" [maxFractionDigits]="3"
                       placeholder="Aucun" />
        <small>Le montant que la caisse doit contenir après chaque réapprovisionnement.</small>
      </div>
      <div class="field">
        <label for="cbc-days">À compter tous les … jours</label>
        <hydra-number-input #days inputId="cbc-days" [decimals]="0" placeholder="Pas de rappel" [(value)]="everyDays" />
        <small>Après deux fois ce délai sans comptage, la caisse ne reçoit plus d'argent. Vide : aucun rappel.</small>
      </div>
      <div class="actions">
        <hydra-button label="Fermer" kind="quiet" (press)="settingsVisible.set(false)" />
        <hydra-button label="Enregistrer" icon="save" kind="main" [busy]="busy()" [disabled]="days.wrong()" why="Corrigez le nombre de jours." (press)="saveSettings()" />
      </div>
    </p-dialog>

    <p-dialog header="Demander un comptage surprise" [(visible)]="surpriseVisible" [modal]="true" [style]="{ width: 'min(440px, 96vw)' }">
      <p class="hint">La personne choisie le reçoit dans « Mes actions ». Le détenteur n'est pas prévenu.</p>
      <div class="field">
        <label for="cbc-who">Qui compte ?</label>
        <p-select inputId="cbc-who" [options]="others()" optionLabel="fullName" optionValue="id" [(ngModel)]="who"
                  placeholder="Moi-même" [showClear]="true" [filter]="true" appendTo="body" />
      </div>
      <div class="field">
        <label for="cbc-note">Message (facultatif)</label>
        <input id="cbc-note" pInputText [(ngModel)]="surpriseNote" maxlength="200" />
      </div>
      <div class="actions">
        <hydra-button label="Fermer" kind="quiet" (press)="surpriseVisible.set(false)" />
        <hydra-button label="Demander" icon="send" kind="main" [busy]="busy()" (press)="askSurprise()" />
      </div>
    </p-dialog>
  `,
    styles: [`
    .cbc { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: 10px 14px; margin: 0 0 var(--hy-3);
           display: flex; flex-direction: column; gap: var(--hy-2); }
    .line { display: flex; flex-wrap: wrap; gap: var(--hy-2) 18px; align-items: center; }
    .line a:not([pButton]) { color: var(--hy-wait); font-weight: 600; }
    .late { color: var(--hy-wait); font-weight: 600; }
    .hint { color: var(--hy-ink-2); margin: 0; font-size: var(--hy-text-s); }
    .field { display: flex; flex-direction: column; gap: var(--hy-1); margin: 10px 0; }
    .field label { font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-ink-2); }
    .field small { color: var(--hy-ink-2); }
    .actions { display: flex; justify-content: flex-end; gap: var(--hy-2); margin-top: var(--hy-3); }
  `]
})
export class CashBoxCardComponent {
  private svc = inject(CashCountService);
  private msgs = inject(MessageService);
  private userService = inject(UserService);
  private auth = inject(AuthService);
  private route = inject(ActivatedRoute);

  pot = input.required<CashPot>();
  changed = output<void>();

  canManage = this.auth.can(PERM.CASH_POT_MANAGE);
  canDraft = this.auth.can(PERM.CASH_DRAFT);
  box = signal<BoxState | null>(null);
  countVisible = signal(false);
  settingsVisible = signal(false);
  surpriseVisible = signal(false);
  busy = signal(false);
  others = signal<UserOptionDto[]>([]);
  floatAmount: number | null = null;
  everyDays: number | null = null;
  who: string | null = null;
  surpriseNote = '';
  fmt = (a: number) => formatAmount(a);
  date = (d: string) => formatDate(d);

  constructor() {
    effect(() => {
      const id = this.pot().id;
      untracked(() => this.load(id, this.route.snapshot.queryParamMap.get('compter') === '1'));
    }, { allowSignalWrites: true });
  }

  private load(potId: string, thenCount = false): void {
    this.svc.box(potId).subscribe({
      next: b => {
        this.box.set(b);
        if (thenCount && b.canCount) this.countVisible.set(true);
      },
      error: () => this.box.set(null),
    });
  }

  afterCount(): void {
    this.load(this.pot().id);
    this.changed.emit();
  }

  openSettings(b: BoxState): void {
    this.floatAmount = b.floatAmount;
    this.everyDays = b.countEveryDays;
    this.settingsVisible.set(true);
  }

  saveSettings(): void {
    this.busy.set(true);
    this.svc.configure(this.pot().id, { floatAmount: this.floatAmount || null, countEveryDays: this.everyDays || null }).subscribe({
      next: b => {
        this.busy.set(false);
        this.box.set(b);
        this.settingsVisible.set(false);
        this.msgs.add({ severity: 'success', summary: 'Réglages enregistrés' });
      },
      error: err => this.failed('Réglages non enregistrés', err),
    });
  }

  openSurprise(): void {
    this.who = null;
    this.surpriseNote = '';
    this.surpriseVisible.set(true);
    this.userService.options().subscribe({
      next: list => this.others.set(list.filter(u => u.id !== this.pot().holderId)),
      error: () => this.others.set([]),
    });
  }

  askSurprise(): void {
    this.busy.set(true);
    this.svc.askSurprise(this.pot().id, this.who, this.surpriseNote.trim() || null).subscribe({
      next: () => {
        this.busy.set(false);
        this.surpriseVisible.set(false);
        this.load(this.pot().id);
        this.msgs.add({ severity: 'success', summary: 'Comptage surprise demandé' });
      },
      error: err => this.failed('Demande non envoyée', err),
    });
  }

  private failed(summary: string, err: unknown): void {
    this.busy.set(false);
    this.msgs.add({ severity: 'error', summary, detail: serverMessage(err, 'Réessayez.') });
  }
}
