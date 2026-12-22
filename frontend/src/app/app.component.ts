import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { AskComponent } from '@app/shared/ui/ask.component';
import { ToastModule } from 'primeng/toast'; // PHASE-B-DOC-ACTIONS

@Component({
    selector: 'app-root',
    imports: [RouterOutlet, ToastModule, AskComponent], // PHASE-B-DOC-ACTIONS
    templateUrl: './app.component.html',
    styleUrl: './app.component.scss'
})
export class AppComponent {
  title = 'hydra-web';
}
