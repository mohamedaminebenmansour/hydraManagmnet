import { Component, DOCUMENT, inject } from '@angular/core';
import { dotIsAComma } from '@app/shared/forms/decimal-dot';
import { NavigationEnd, Router, RouterOutlet } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AskComponent } from '@app/shared/ui/ask.component';
import { AskService } from '@app/shared/ui/ask.service';
import { Messages } from '@app/shared/ui/messages.service';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { AuthService } from '@app/core/auth.service';
import { LoginComponent } from '@app/features/login/login.component';
import { CornerComponent } from '@app/shared/ui/corner.component';

@Component({
    selector: 'app-root',
    imports: [RouterOutlet, CornerComponent, AskComponent, PanelComponent, LoginComponent],
    templateUrl: './app.component.html',
    styleUrl: './app.component.scss'
})
export class AppComponent {
  title = 'hydra-web';
  protected readonly messages = inject(Messages);
  protected readonly asker = inject(AskService);
  protected readonly auth = inject(AuthService);

  constructor() {
    dotIsAComma(inject(DOCUMENT));
    // The filters of a list are in the address too: only another page takes away an error already read.
    let page = '';
    inject(Router).events.pipe(takeUntilDestroyed()).subscribe(e => {
      if (!(e instanceof NavigationEnd)) return;
      const now = e.urlAfterRedirects.split(/[?#]/)[0];
      if (page && now !== page) this.messages.pageChanged();
      page = now;
    });
  }
}
