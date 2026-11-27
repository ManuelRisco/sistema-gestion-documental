import { registerLocaleData } from '@angular/common';
import {
  provideHttpClient,
  withInterceptors,
  withNoXsrfProtection,
} from '@angular/common/http';
import localeEsPe from '@angular/common/locales/es-PE';
import {
  ApplicationConfig,
  LOCALE_ID,
  inject,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { routes } from './app.routes';
import { credentialsInterceptor } from './core/interceptors/credentials.interceptor';
import { csrfInterceptor } from './core/interceptors/csrf.interceptor';
import { httpErrorInterceptor } from './core/interceptors/http-error.interceptor';
import { AuthService } from './core/services/auth.service';

registerLocaleData(localeEsPe);

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    // En Angular 21.2.x, HttpClient utiliza HttpXhrBackend por defecto al omitir withFetch(),
    // lo cual habilita eventos reales de progreso (HttpEventType.UploadProgress) para subidas multipart.
    // withNoXsrfProtection() evita duplicar la lógica XSRF que gestiona csrfInterceptor para SpaCsrfTokenRequestHandler.
    provideHttpClient(
      withNoXsrfProtection(),
      withInterceptors([
        credentialsInterceptor,
        csrfInterceptor,
        httpErrorInterceptor,
      ]),
    ),
    provideAppInitializer(() =>
      firstValueFrom(inject(AuthService).initializeSession()),
    ),
    { provide: LOCALE_ID, useValue: 'es-PE' },
  ],
};
