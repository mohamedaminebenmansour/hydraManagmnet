import { MODULE_MANIFESTS } from './core/modules/menu';
import { MODULES } from './app.modules';
import { ApplicationConfig, provideZoneChangeDetection } from '@angular/core';
import { NavigationError, provideRouter, withNavigationErrorHandler, withRouterConfig } from '@angular/router';
import { provideHttpClient, withFetch, withInterceptors, withXsrfConfiguration } from '@angular/common/http';
import { provideAnimationsAsync } from '@angular/platform-browser/animations/async';
import { providePrimeNG } from 'primeng/config';
import { MessageService } from 'primeng/api';
import { Messages } from '@app/shared/ui/messages.service';
import { PRIMENG_FR } from './core/primeng-fr';
import { routes } from './app.routes';
import { apiInterceptor } from './core/api.interceptor';
import { HydraPreset } from './core/theme';

const CHUNK_RELOAD_KEY = 'hydra.chunkReloadAt';
const CHUNK_RELOAD_WINDOW_MS = 10_000;

// After a deploy, an old tab may ask for chunks that no longer exist: reload once on the target URL.
function reloadOnStaleChunk(event: NavigationError): void {
  const message = String(event.error?.message ?? event.error ?? '');
  if (!message.includes('Failed to fetch dynamically imported module')
      && !message.includes('Importing a module script failed')) {
    return;
  }
  try {
    const last = Number(sessionStorage.getItem(CHUNK_RELOAD_KEY) ?? 0);
    if (Date.now() - last < CHUNK_RELOAD_WINDOW_MS) {
      return;
    }
    sessionStorage.setItem(CHUNK_RELOAD_KEY, String(Date.now()));
  } catch {
    // sessionStorage unavailable: no loop guard possible, so do not reload
    return;
  }
  window.location.assign(event.url);
}

export const appConfig: ApplicationConfig = {
  providers: [
    // Since Angular 21 this must be asked for: without it, screens with plain fields (most forms) no longer refresh.
    provideZoneChangeDetection(),
    provideRouter(routes, withNavigationErrorHandler(reloadOnStaleChunk),
      // T317: a refused « back » leaves the history as it was; the second « back » does not jump over a page.
      withRouterConfig({ canceledNavigationResolution: 'computed' })),
    provideHttpClient(
      withXsrfConfiguration({ cookieName: 'XSRF-TOKEN' }),
      withFetch(),
      withInterceptors([apiInterceptor])
    ),
    provideAnimationsAsync(),
    // Light only: the default follows the computer, and gave dark fields on light pages.
    providePrimeNG({ theme: { preset: HydraPreset, options: { darkModeSelector: false } }, translation: PRIMENG_FR }),
    // Every page asks for `MessageService` and gets ours: an error stays (T138).
    { provide: MessageService, useExisting: Messages },
    { provide: MODULE_MANIFESTS, useValue: MODULES }
  ]
};
