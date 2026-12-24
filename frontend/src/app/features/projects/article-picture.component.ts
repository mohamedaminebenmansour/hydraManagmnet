import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { PhonePictureComponent, WORK_PICTURES } from '@app/shared/phone-picture.component';
import { PictureName } from '@app/shared/ui/picture.component';
import { ArticlePageApi, ArticlePicture } from './article-page.api';

/** T140 (IM3) « Image sur le téléphone » of one article: people who do not read know the work by it. */
@Component({
  selector: 'app-article-picture',
  imports: [PhonePictureComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (shown(); as s) {
      <section>
        <h2>Image sur le téléphone</h2>
        <app-phone-picture [words]="words" [byRule]="s.byRule" [chosen]="s.chosen" [locked]="!mayChange || busy()" (picked)="choose($event)" />
        <p>Sur le chantier, ceux qui ne lisent pas reconnaissent l'article à cette image.</p>
        @if (error()) { <p class="bad" role="alert">{{ error() }}</p> }
      </section>
    }
  `,
  styles: `
    section { display: grid; gap: var(--hy-2); max-width: 480px; }
    h2, p { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    p { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .bad { color: var(--hy-bad); font-weight: 600; }
  `,
})
export class ArticlePictureComponent {
  private readonly api = inject(ArticlePageApi);
  private readonly gone = inject(DestroyRef);
  readonly projectId = input.required<string>();
  readonly articleId = input.required<string>();
  protected readonly mayChange = inject(AuthService).can(PERM.PROJECT_WRITE);
  protected readonly words = WORK_PICTURES;
  protected readonly shown = signal<ArticlePicture | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  constructor() {
    // Without an answer the part is not shown: the figures of the page do not need it.
    effect(() => {
      this.api.picture(this.projectId(), this.articleId()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: s => this.shown.set(s), error: () => this.shown.set(null) });
    });
  }

  protected choose(picture: PictureName | null): void {
    this.busy.set(true);
    this.error.set('');
    this.api.choosePicture(this.projectId(), this.articleId(), picture).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: s => { this.busy.set(false); this.shown.set(s); },
      error: e => { this.busy.set(false); this.shown.update(s => s && { ...s }); this.error.set(serverMessage(e, 'Rien n\'est changé. Réessayez.')); },
    });
  }
}
