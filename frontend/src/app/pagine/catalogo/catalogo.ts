import { CurrencyPipe, KeyValuePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { BancaService } from '../../core/banca.service';
import { messaggioErrore, Prodotto } from '../../core/modelli';

/** Catalogo prodotti (GET /api/v1/prodotti): pubblico, visibile anche senza login. Dati da MongoDB (lezione 11). */
@Component({
  selector: 'app-catalogo',
  imports: [CurrencyPipe, KeyValuePipe],
  template: `
    <h1>I nostri prodotti</h1>
    @if (errore()) {
      <p class="errore">{{ errore() }}</p>
    }
    <div class="griglia">
      @for (p of prodotti(); track p.codice) {
        <article class="scheda">
          <span class="etichetta">{{ p.tipo }}</span>
          <h2>{{ p.nome }}</h2>
          <p>{{ p.descrizione }}</p>
          <p class="saldo">{{ p.canoneMensile === 0 ? 'Canone zero' : (p.canoneMensile | currency: 'EUR') + ' al mese' }}</p>
          <ul>
            @for (c of p.caratteristiche | keyvalue; track c.key) {
              <li><strong>{{ c.key }}</strong>: {{ c.value }}</li>
            }
          </ul>
        </article>
      }
    </div>
  `,
})
export class Catalogo implements OnInit {
  private readonly banca = inject(BancaService);
  protected readonly prodotti = signal<Prodotto[]>([]);
  protected readonly errore = signal<string | null>(null);

  ngOnInit(): void {
    this.banca.catalogo().subscribe({
      next: (p) => this.prodotti.set(p),
      error: (e) => this.errore.set(messaggioErrore(e)),
    });
  }
}
