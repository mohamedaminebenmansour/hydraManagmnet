import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { AppComponent } from './app/app.component';
import { listenToShares } from './app/core/shared-files';

bootstrapApplication(AppComponent, appConfig)
  .then(listenToShares)
  .catch((err) => console.error(err));
