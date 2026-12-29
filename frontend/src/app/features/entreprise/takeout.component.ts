import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { count, moment, size } from '@app/shared/hour-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

interface Past { id: string; by: string; askedAt: string; takenAt: string | null; lines: number | null; files: number | null; missing: number | null; bytes: number | null }
interface Inside { themes: { name: string; lists: number; lines: number }[]; lists: number; lines: number; files: number; past: Past[] }

/** T201 « Entreprise > Mes données »: the company takes everything with it, in one download. Nothing is erased. */
@Component({
  selector: 'app-takeout',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, FieldComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire vos données." (retry)="load()" /> }
    @else if (inside(); as i) {
      <section>
        <h2>Voulez-vous tout emporter ?</h2>
        <p>Un seul dossier : toutes vos listes en Excel et tous vos fichiers. Vos données sont à vous. Rien n'est effacé dans HYDRA.</p>
        @if (error()) { <hydra-error [text]="error()" [canRetry]="false" /> }
        <form (submit)="$event.preventDefault(); take(p.value); p.value = ''">
          <hydra-field label="Votre mot de passe" for="to-pass" help="Ce dossier contient aussi les RIB, les contrats et l'argent : gardez-le en lieu sûr.">
            <input #p id="to-pass" class="hy-input" type="password" autocomplete="current-password" (input)="typed.set(!!p.value)" />
          </hydra-field>
          <hydra-button kind="main" type="submit" icon="export" [label]="label()" [busy]="busy()" [disabled]="!typed()" why="Écrivez votre mot de passe." />
        </form>
        @if (started()) { <p class="ok" role="status">Le téléchargement commence. Laissez cette page ouverte jusqu'à la fin ; votre navigateur dit où est le dossier.</p> }
      </section>
      <section>
        <h2>Ce qu'il y a dedans</h2>
        <ul>
          @for (t of i.themes; track t.name) { <li><span class="name">{{ t.name }}</span><span>{{ n(t.lines, 'ligne') }}</span></li> }
          <li><span class="name">Fichiers : pièces, photos, sons</span><span>{{ n(i.files, 'fichier') }}</span></li>
        </ul>
        <p>N'y sont pas, exprès : les mots de passe, les codes et les clés des téléphones.</p>
      </section>
      @if (i.past.length) {
        <section>
          <h2>Déjà emportées</h2>
          <ul>
            @for (x of i.past; track x.id) {
              <li><span class="name">{{ at(x.takenAt ?? x.askedAt) }}, par {{ x.by }}
                  @if (x.takenAt) { <small>{{ n(x.lines ?? 0, 'ligne') }}, {{ n(x.files ?? 0, 'fichier') }}, {{ weight(x.bytes ?? 0) }}{{ x.missing ? ', ' + n(x.missing, 'fichier') + ' que le stockage n\\'a plus' : '' }}</small> }</span>
                <hydra-status [tone]="x.takenAt ? 'ok' : 'off'" [label]="x.takenAt ? 'Parti en entier' : 'Pas terminé'" /></li>
            }
          </ul>
        </section>
      }
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(320px, 100%), 1fr)); gap: var(--hy-5); align-items: start; }
    section, form { display: grid; gap: var(--hy-3); min-width: 0; }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: 0; color: var(--hy-ink-2); }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); border-bottom: 1px solid var(--hy-line); }
    .name { flex: 1; min-width: 180px; }
    small { display: block; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .ok { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-ok-soft); color: var(--hy-ok); }
  `,
})
export class TakeoutComponent {
  private readonly http = inject(HttpClient);
  protected readonly inside = signal<Inside | null>(null);
  protected readonly failed = signal(false);
  protected readonly typed = signal(false);
  protected readonly busy = signal(false);
  protected readonly started = signal(false);
  protected readonly error = signal('');
  protected readonly n = count;
  protected readonly at = moment;
  protected readonly weight = size;
  protected readonly label = computed(() => { const i = this.inside(); return i ? `Télécharger tout : ${count(i.lines, 'ligne')} et ${count(i.files, 'fichier')}` : ''; });
  /** The same demand sent twice is one demand (PA8). */
  private id = crypto.randomUUID();

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.http.get<Inside>('/api/company/takeout').subscribe({ next: i => this.inside.set(i), error: () => this.failed.set(true) });
  }

  protected take(password: string): void {
    if (this.busy() || !password) return;
    this.busy.set(true);
    this.error.set('');
    this.started.set(false);
    this.http.post('/api/company/takeout', { id: this.id, password }).subscribe({
      next: () => { this.save(`/api/company/takeout/${this.id}/file`); this.id = crypto.randomUUID(); this.busy.set(false); this.typed.set(false); this.started.set(true); },
      error: err => { this.busy.set(false); this.typed.set(false); this.error.set(serverMessage(err, 'Le téléchargement n\'a pas commencé. Réessayez.')); },
    });
  }

  /** The browser saves it while it comes: a large company does not have to fit in the memory of the page. */
  protected save(address: string): void {
    const a = document.createElement('a');
    a.href = address;
    a.download = '';
    a.click();
  }
}
