import { provideHttpClient, withInterceptors } from '@angular/common/http';
import {
  ApplicationConfig,
  LOCALE_ID,
  provideBrowserGlobalErrorListeners,
  provideZoneChangeDetection
} from '@angular/core';
import { provideRouter, withComponentInputBinding, withNavigationErrorHandler } from '@angular/router';
import { registerLocaleData } from '@angular/common';
import localeFr from '@angular/common/locales/fr';

import { routes } from './app.routes';
import { authInterceptor } from './core/auth/auth.interceptor';
import { operationInterceptor } from './core/operation/operation.interceptor';
import { erreurInterceptor } from './core/auth/erreur.interceptor';
import { rechargerSiEcranIntrouvable } from './core/rechargement-build';

registerLocaleData(localeFr);

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideZoneChangeDetection({ eventCoalescing: true }),
    provideRouter(routes, withComponentInputBinding(), withNavigationErrorHandler(rechargerSiEcranIntrouvable)),
    provideHttpClient(withInterceptors([authInterceptor, operationInterceptor, erreurInterceptor])),
    { provide: LOCALE_ID, useValue: 'fr' }
  ]
};
