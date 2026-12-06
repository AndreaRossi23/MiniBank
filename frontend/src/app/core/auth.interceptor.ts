import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { AuthService } from './auth.service';
import { API_URL } from './config';

/**
 * Un interceptor è il "filtro" lato client: tutte le chiamate HTTP ci passano.
 * È l'equivalente del filtro di Spring Security, ma dall'altra parte del filo:
 *  - aggiunge `Authorization: Bearer <token>` alle chiamate verso MiniBank (e solo verso MiniBank:
 *    il token non deve finire a servizi di terze parti);
 *  - se il server risponde 401 (token scaduto o non valido), esegue il logout e torna al login.
 */
export const authInterceptor: HttpInterceptorFn = (richiesta, prossimo) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  const token = auth.token();

  const conToken =
    token && richiesta.url.startsWith(API_URL)
      ? richiesta.clone({ setHeaders: { Authorization: `Bearer ${token}` } })
      : richiesta;

  return prossimo(conToken).pipe(
    catchError((errore: HttpErrorResponse) => {
      if (errore.status === 401 && token) {
        auth.logout();
        router.navigate(['/login'], { queryParams: { scaduto: true } });
      }
      return throwError(() => errore);
    }),
  );
};
