import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { API_URL } from './config';
import { BonificoRequest, BonificoResponse, Conto, Movimento, Pagina, Prodotto, Profilo } from './modelli';

/**
 * Le chiamate alle API di MiniBank, in un solo posto: i componenti non conoscono gli URL.
 * Nessun token qui: lo aggiunge l'interceptor.
 */
@Injectable({ providedIn: 'root' })
export class BancaService {
  private readonly http = inject(HttpClient);

  profilo(): Observable<Profilo> {
    return this.http.get<Profilo>(`${API_URL}/me`);
  }

  mieiConti(): Observable<Conto[]> {
    return this.http.get<Conto[]>(`${API_URL}/me/conti`);
  }

  movimenti(iban: string, pagina = 0, dimensione = 10): Observable<Pagina<Movimento>> {
    const params = new HttpParams().set('page', pagina).set('size', dimensione).set('sort', 'dataOra,desc');
    return this.http.get<Pagina<Movimento>>(`${API_URL}/conti/${iban}/movimenti`, { params });
  }

  bonifico(richiesta: BonificoRequest): Observable<BonificoResponse> {
    return this.http.post<BonificoResponse>(`${API_URL}/bonifici`, richiesta);
  }

  catalogo(): Observable<Prodotto[]> {
    return this.http.get<Prodotto[]>(`${API_URL}/prodotti`);
  }
}
