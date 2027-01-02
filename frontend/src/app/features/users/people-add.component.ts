import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { catchError, concatMap, from, map, of } from 'rxjs';
import { AccountService } from '@app/core/services/account.service';
import { RoleOption, UserService } from '@app/core/services/user.service';
import { ROLE_OPTIONS } from '@app/shared/hydra-design';
import { plain } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

export interface PersonRow { name: string; email: string; role: string; /** what the server answered */ code?: string; done?: boolean; refused?: string }

const empty = (role = ''): PersonRow => ({ name: '', email: '', role });
export const isBlank = (r: PersonRow) => !r.name.trim() && !r.email.trim();

/** Lines copied from Excel: name, e-mail, role. The role is read by its word or its code; an unknown word stays empty and is asked. */
export function readPasted(text: string, roles: { code: string; label: string }[]): PersonRow[] {
  return text.split(/\r?\n/).map(l => l.split('\t').map(c => c.trim())).filter(c => c.some(Boolean)).map(c => {
    const mail = c.find(x => x.includes('@')) ?? '';
    const rest = c.filter(x => x !== mail);
    const role = roles.find(o => rest.some(x => x && [plain(o.label), plain(o.code)].includes(plain(x))));
    return { name: rest.find(x => x && !(role && [plain(role.label), plain(role.code)].includes(plain(x)))) ?? '', email: mail, role: role?.code ?? '' };
  }).filter(r => r.email || r.role);
}

/** What is wrong with a line, before anything is sent. */
export function problemOf(r: PersonRow, all: PersonRow[]): string {
  if (isBlank(r) || r.done) return '';
  if (!r.name.trim()) return 'Écrivez le nom.';
  if (!/^\S+@\S+\.\S+$/.test(r.email.trim())) return 'Écrivez un e-mail comme nom@societe.tn.';
  if (all.some(o => o !== r && o.email.trim().toLowerCase() === r.email.trim().toLowerCase())) return 'Cet e-mail est écrit deux fois.';
  return r.role ? '' : 'Choisissez le rôle.';
}

/** T454 (ME-12): the whole team in one table, typed or pasted from Excel. Each line is created alone: one that is refused says why and stops none of the others. */
@Component({
  selector: 'app-people-add',
  imports: [ButtonComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Ajouter des personnes" [(open)]="open" [dirty]="!sent() && filled().length > 0">
      @if (!sent()) {
        <p>Une ligne par personne. Vous avez une liste dans Excel ? Copiez les trois colonnes (nom, e-mail, rôle) et collez-les dans la première case.</p>
        <div class="rows">
          @for (r of rows(); track $index; let i = $index) {
            <div class="row" [class.bad]="tried() && problem(r)">
              <input class="hy-input" [id]="'pa-name-' + i" [value]="r.name" placeholder="Nom complet" [attr.aria-label]="'Nom, ligne ' + (i + 1)" autocomplete="off" (input)="set(i, { name: $any($event.target).value })" (paste)="paste($event, i)" />
              <input class="hy-input" type="email" [value]="r.email" placeholder="E-mail" [attr.aria-label]="'E-mail, ligne ' + (i + 1)" autocomplete="off" (input)="set(i, { email: $any($event.target).value })" />
              <select class="hy-input" [attr.aria-label]="'Rôle, ligne ' + (i + 1)" (change)="set(i, { role: $any($event.target).value })">
                <option value="" [selected]="!r.role">Rôle…</option>
                @for (o of roles(); track o.code) { <option [value]="o.code" [selected]="o.code === r.role">{{ o.label }}</option> }
              </select>
              @if (tried() && problem(r)) { <small role="alert">{{ problem(r) }}</small> }
            </div>
          }
        </div>
        <hydra-button kind="quiet" icon="add" label="Une ligne de plus" (press)="more()" />
      } @else {
        <p role="status"><strong>{{ made().length }} {{ made().length > 1 ? 'personnes ajoutées' : 'personne ajoutée' }}.</strong>
          @if (codes()) { Donnez à chacun son mot de passe de la première fois, en main propre ou par téléphone. Cette liste ne sera plus affichée. } @else { Chacun reçoit un e-mail pour choisir son mot de passe. }</p>
        <table>
          <tbody>
            @for (r of filled(); track r.email) {
              <tr><td><strong>{{ r.name }}</strong><small>{{ r.email }}</small></td>
                <td>@if (r.code) { <code>{{ r.code }}</code> } @else if (r.done) { <hydra-icon name="ok" /> Invité } @else { <span class="no" role="alert">{{ r.refused }}</span> }</td></tr>
            }
          </tbody>
        </table>
      }
      <div foot class="foot">
        @if (!sent()) { <hydra-button kind="main" icon="add" [label]="filled().length > 1 ? 'Ajouter ' + filled().length + ' personnes' : 'Ajouter'" [busy]="busy()" [disabled]="!filled().length" why="Écrivez au moins une personne." (press)="save()" /> }
        @else {
          @if (codes()) { <hydra-button icon="copy" label="Copier la liste" (press)="copy()" /> }
          @if (refused().length) { <hydra-button icon="redo" label="Corriger les lignes refusées" (press)="again()" /> }
          <hydra-button kind="main" icon="ok" [label]="codes() ? 'Mots de passe transmis' : 'Terminé'" (press)="open.set(false)" />
        }
      </div>
    </hydra-panel>
  `,
  styles: `
    .foot { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--hy-2); }
    p { margin: 0 0 var(--hy-3); color: var(--hy-ink-2); }
    p strong { color: var(--hy-ink); }
    .rows { display: grid; gap: var(--hy-2); margin-bottom: var(--hy-2); }
    .row { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1.3fr) minmax(0, 1fr); gap: var(--hy-2); }
    .row small { grid-column: 1 / -1; color: var(--hy-bad); }
    table { width: 100%; border-collapse: collapse; }
    td { padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); vertical-align: top; overflow-wrap: anywhere; }
    td small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    code { font-size: var(--hy-text); font-weight: 700; user-select: all; }
    .no { color: var(--hy-bad); }
    @media (max-width: 640px) { .row { grid-template-columns: minmax(0, 1fr); padding-bottom: var(--hy-3); border-bottom: 1px solid var(--hy-line); } }
  `,
})
export class PeopleAddComponent {
  private readonly users = inject(UserService);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly open = model(false);
  /** One line ready for each of these roles. */
  readonly missing = input<string[]>([]);
  readonly added = output<void>();

  protected readonly rows = signal<PersonRow[]>([]);
  protected readonly roles = signal<Pick<RoleOption, 'code' | 'label'>[]>(ROLE_OPTIONS);
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly sent = signal(false);
  private mail = false;
  protected readonly filled = computed(() => this.rows().filter(r => !isBlank(r)));
  protected readonly made = computed(() => this.rows().filter(r => r.done));
  protected readonly refused = computed(() => this.rows().filter(r => r.refused));
  protected readonly codes = computed(() => this.rows().some(r => r.code));
  protected readonly problem = (r: PersonRow) => problemOf(r, this.filled());

  constructor() {
    inject(AccountService).mailStatus().pipe(takeUntilDestroyed()).subscribe({ next: s => this.mail = s.enabled, error: () => undefined });
    effect(() => {
      const on = this.open();
      untracked(() => {
        // A password of the first time never stays in memory once the window is closed.
        this.rows.set(on ? (this.missing().length ? this.missing() : ['', '', '']).map(r => empty(r)) : []);
        this.tried.set(false); this.sent.set(false);
        if (on) this.users.roleOptions().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: all => this.roles.set(all), error: () => undefined });
      });
    });
  }

  protected set(i: number, part: Partial<PersonRow>): void { this.rows.update(all => all.map((r, n) => n === i ? { ...r, ...part } : r)); }
  protected more(): void { this.rows.update(all => [...all, empty()]); }

  protected paste(e: ClipboardEvent, i: number): void {
    const text = e.clipboardData?.getData('text') ?? '';
    if (!/[\t\n]/.test(text.trim())) return;
    e.preventDefault();
    const read = readPasted(text, this.roles());
    this.rows.update(all => [...all.slice(0, i), ...read, ...all.slice(i).filter(r => !isBlank(r))]);
    if (!read.length) this.rows.update(all => all.length ? all : [empty()]);
  }

  protected save(): void {
    this.tried.set(true);
    if (this.busy() || this.filled().some(r => this.problem(r))) return;
    this.busy.set(true);
    const list = this.filled();
    from(list).pipe(
      concatMap(r => this.users.create({ fullName: r.name.trim(), email: r.email.trim(), password: '', roleCodes: [r.role], sendInvitation: this.mail }).pipe(
        map((u): PersonRow => ({ ...r, done: true, code: u.temporaryPassword ?? undefined, refused: undefined })),
        catchError(err => of<PersonRow>({ ...r, refused: err?.error?.message ?? 'Pas ajoutée. Réessayez.' })))),
      takeUntilDestroyed(this.gone),
    ).subscribe({
      next: r => this.rows.update(all => all.map(o => o.email === r.email ? r : o)),
      complete: () => { this.busy.set(false); this.sent.set(true); if (this.made().length) this.added.emit(); },
    });
  }

  protected again(): void { this.rows.update(all => all.filter(r => r.refused).map(r => ({ name: r.name, email: r.email, role: r.role }))); this.sent.set(false); this.tried.set(false); }

  protected copy(): void {
    void navigator.clipboard.writeText(this.made().filter(r => r.code).map(r => `${r.name}\t${r.email}\t${r.code}`).join('\n'))
      .then(() => this.msgs.add({ severity: 'info', summary: 'Liste copiée' }));
  }
}
