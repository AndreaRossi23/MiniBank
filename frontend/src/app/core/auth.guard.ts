import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

/**
 * Le pagine riservate si aprono solo dopo il login.
 * Attenzione: è una comodità per l'utente, NON una protezione. La sicurezza vera è sul server
 * (lezione 14): chiunque può modificare il JavaScript che gira nel proprio browser.
 */
export const soloAutenticati: CanActivateFn = () =>
  inject(AuthService).autenticato() ? true : inject(Router).createUrlTree(['/login']);
