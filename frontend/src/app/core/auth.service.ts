import { HttpClient } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { API_URL } from './config';
import { TokenResponse } from './modelli';

const CHIAVE_TOKEN = 'minibank.token';

/**
 * Login e token JWT (lezione 15) lato browser.
 *
 * - `@Injectable({ providedIn: 'root' })` è l'equivalente di un bean singleton di Spring:
 *   Angular crea un'unica istanza e la inietta dove serve con `inject(AuthService)`.
 * - Un `signal` è un valore osservabile: quando cambia, l'interfaccia che lo usa si aggiorna da sola.
 *
 * Dove tenere il token? Qui in `sessionStorage`: sopravvive al refresh della pagina e sparisce chiudendo la scheda.
 * Qualunque storage leggibile da JavaScript è esposto a un attacco XSS: per questo il token dura poco (15 minuti).
 * L'alternativa più sicura è un cookie HttpOnly gestito dal server (pattern "BFF"), fuori dallo scopo del corso.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);

  private readonly tokenCorrente = signal<string | null>(sessionStorage.getItem(CHIAVE_TOKEN));

  readonly token = this.tokenCorrente.asReadonly();
  readonly autenticato = computed(() => this.tokenCorrente() !== null);

  login(username: string, password: string): Observable<TokenResponse> {
    return this.http
      .post<TokenResponse>(`${API_URL}/auth/token`, { username, password })
      .pipe(tap((risposta) => this.salva(risposta.access_token)));
  }

  logout(): void {
    sessionStorage.removeItem(CHIAVE_TOKEN);
    this.tokenCorrente.set(null);
  }

  private salva(token: string): void {
    sessionStorage.setItem(CHIAVE_TOKEN, token);
    this.tokenCorrente.set(token);
  }
}
