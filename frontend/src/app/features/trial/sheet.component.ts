import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { catchError, of } from 'rxjs';
import { SHEETS, Said, sheetOf } from './sheets';
import { TrialApi } from './trial.api';

/** T189 (TR10 to TR12): one A4 page. « moi » in the address is the sheet of the person who is signed in. */
@Component({
  selector: 'app-role-sheet',
  imports: [ButtonComponent, EmptyComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (sheet(); as s) {
      <hydra-page [title]="s.title.fr" sub="Fiche de prise en main">
        <div action class="acts noprint">
          @if (s.title.ar) { <hydra-button [label]="arabic() ? 'Français' : 'العربية'" (press)="arabic.set(!arabic())" /> }
          <hydra-button kind="main" icon="document" label="Imprimer" (press)="print()" />
          <hydra-button kind="quiet" label="Toutes les fiches" link="/fiches-de-role" />
        </div>
        <article [class.phone]="s.phone" [attr.lang]="arabic() ? 'ar' : 'fr'" [attr.dir]="arabic() ? 'rtl' : 'ltr'">
          <header><img src="/img/hydra.svg" alt="" width="40" height="40" /><div><strong>{{ say(s.act) }}</strong><span>HYDRA, {{ say(s.title) }}</span></div>
            @if (arabic() && !read()?.read) { <em dir="ltr" lang="fr">À relire par une personne qui lit l'arabe</em> }</header>
          <ol>
            @for (step of s.steps; track $index) {
              <li><img [src]="'/fiches/' + s.role + '-' + ($index + 1) + '.webp'" alt="" [attr.width]="s.phone ? 585 : 1500" [attr.height]="s.phone ? 900 : 960" />
                <p><b>{{ $index + 1 }}</b>{{ say(step) }}</p></li>
            }
          </ol>
          <footer>
            @for (k of s.know; track $index) { <p>{{ say(k) }}</p> }
            <p>{{ arabic() ? 'مشكلة؟ المس « Un souci ? » في أسفل الصفحة.' : 'Un problème avec HYDRA ? Touchez « Un souci ? » en bas de la page.' }}</p>
            <small>{{ arabic() ? 'الصور بأسماء وأرقام مخترعة.' : 'Les images montrent des noms et des quantités inventés.' }}</small>
          </footer>
        </article>
      </hydra-page>
    } @else {
      <hydra-page title="Votre fiche"><hydra-empty icon="document" text="Aucune fiche pour vos droits. Regardez la liste." /><hydra-button label="Toutes les fiches" link="/fiches-de-role" /></hydra-page>
    }
  `,
  styles: `
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    article { max-width: 900px; padding: var(--hy-5); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    header { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); margin-bottom: var(--hy-4); }
    header div { display: grid; flex: 1 1 200px; } header strong { font-size: var(--hy-title); } header span { color: var(--hy-ink-2); }
    em { padding: var(--hy-1) var(--hy-3); border: 2px solid var(--hy-bad); border-radius: var(--hy-r); color: var(--hy-bad); font-style: normal; font-weight: 700; }
    ol { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(330px, 100%), 1fr)); gap: var(--hy-4); margin: 0; padding: 0; list-style: none; }
    li { display: grid; align-content: start; gap: var(--hy-2); }
    .phone li { grid-template-columns: minmax(0, 210px) minmax(140px, 1fr); }
    li img { display: block; width: 100%; height: auto; border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    li p { margin: 0; font-size: var(--hy-text-l); line-height: 1.4; }
    b { display: grid; place-items: center; width: 32px; height: 32px; margin-bottom: var(--hy-1); border-radius: 50%; background: var(--hy-brand); color: var(--hy-on-brand); }
    footer { display: grid; gap: var(--hy-1); margin-top: var(--hy-4); padding-top: var(--hy-3); border-top: 1px solid var(--hy-line); } footer p { margin: 0; font-weight: 600; } small { color: var(--hy-ink-2); }
    @page { size: A4; margin: 10mm; }
    @media print {
      .noprint { display: none; }
      article { max-width: none; padding: 0; border: 0; }
      ol { grid-template-columns: 1fr 1fr; gap: 6mm; } .phone li { grid-template-columns: 52mm minmax(0, 1fr); } li { break-inside: avoid; }
      b { print-color-adjust: exact; }
    }
  `,
})
export class RoleSheetComponent {
  private readonly auth = inject(AuthService);
  private readonly asked = toSignal(inject(ActivatedRoute).paramMap);
  protected readonly arabic = signal(false);
  protected readonly read = toSignal(inject(TrialApi).arabic().pipe(catchError(() => of(null))), { initialValue: null });
  protected readonly sheet = computed(() => {
    const role = this.asked()?.get('role');
    return SHEETS.find(s => s.role === (role === 'moi' ? sheetOf(p => this.auth.can(p), !!this.auth.me()?.isOwner) : role));
  });

  /** The word on a button stays with its « ». */
  protected say(s: Said): string { return (this.arabic() ? s.ar ?? s.fr : s.fr).replaceAll('« ', '«\u00a0').replaceAll(' »', '\u00a0»').replace(/ ([?:])/g, '\u00a0$1'); }
  protected print(): void { window.print(); }
}
