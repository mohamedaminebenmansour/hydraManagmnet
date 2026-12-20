import { MODULE_MANIFESTS } from './core/modules/menu';
import { MODULES } from './app.modules';
import { ApplicationConfig, provideZoneChangeDetection } from '@angular/core';
import { NavigationError, provideRouter, withNavigationErrorHandler } from '@angular/router';
import { provideHttpClient, withFetch, withInterceptors, withXsrfConfiguration } from '@angular/common/http';
import { provideAnimationsAsync } from '@angular/platform-browser/animations/async';
import { providePrimeNG } from 'primeng/config';
import { MessageService, Translation } from 'primeng/api';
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

// PrimeNG French translation (date pickers: day/month names, Monday first, buttons).
const PRIMENG_FR: Translation = {
  firstDayOfWeek: 1,
  dayNames: ['dimanche', 'lundi', 'mardi', 'mercredi', 'jeudi', 'vendredi', 'samedi'],
  dayNamesShort: ['dim.', 'lun.', 'mar.', 'mer.', 'jeu.', 'ven.', 'sam.'],
  dayNamesMin: ['D', 'L', 'M', 'M', 'J', 'V', 'S'],
  monthNames: ['janvier', 'février', 'mars', 'avril', 'mai', 'juin',
               'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'],
  monthNamesShort: ['janv.', 'févr.', 'mars', 'avr.', 'mai', 'juin',
                    'juil.', 'août', 'sept.', 'oct.', 'nov.', 'déc.'],
  today: "Aujourd'hui",
  clear: 'Effacer',
  dateFormat: 'dd/mm/yy',
  weekHeader: 'Sem.',
};

export const appConfig: ApplicationConfig = {
  providers: [
    // Since Angular 21 this must be asked for: without it, screens with plain fields (most forms) no longer refresh.
    provideZoneChangeDetection(),
    provideRouter(routes, withNavigationErrorHandler(reloadOnStaleChunk)),
    provideHttpClient(
      withXsrfConfiguration({ cookieName: 'XSRF-TOKEN' }),
      withFetch(),
      withInterceptors([apiInterceptor])
    ),
    provideAnimationsAsync(),
    // Light only: the default follows the computer, and gave dark fields on light pages.
    providePrimeNG({ theme: { preset: HydraPreset, options: { darkModeSelector: false } }, translation: PRIMENG_FR }),
    MessageService,
    { provide: MODULE_MANIFESTS, useValue: MODULES }
  ]
};
