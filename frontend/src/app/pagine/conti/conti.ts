import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { BancaService } from '../../core/banca.service';
import { Conto, messaggioErrore, Movimento, Pagina, Profilo } from '../../core/modelli';

/** I miei conti e l'estratto conto paginato del conto selezionato (GET /me, /me/conti, /conti/{iban}/movimenti). */
@Component({
  selector: 'app-conti',
  imports: [CurrencyPipe, DatePipe, RouterLink],
  template: `
    @if (profilo(); as p) {
      <h1>Buongiorno, {{ p.cliente.nominativo }}</h1>
    }
    @if (errore()) {
      <p class="errore">{{ errore() }}</p>
    }

    <div class="griglia">
      @for (conto of conti(); track conto.iban) {
        <button class="scheda conto" [class.selezionato]="conto.iban === selezionato()" (click)="seleziona(conto.iban)">
          <span class="iban">{{ conto.iban }}</span>
          <span class="saldo">{{ conto.saldo | currency: 'EUR' }}</span>
        </button>
      } @empty {
        <p>Non hai ancora conti: rivolgiti a una filiale.</p>
      }
    </div>

    @if (movimenti(); as pagina) {
      <section class="scheda">
        <h2>Movimenti <small>({{ pagina.page.totalElements }})</small></h2>
        <table>
          <thead><tr><th>Data</th><th>Causale</th><th class="num">Importo</th><th class="num">Saldo</th></tr></thead>
          <tbody>
            @for (m of pagina.content; track m.riferimento + m.tipo) {
              <tr>
                <td>{{ m.dataOra | date: 'dd/MM/yyyy HH:mm' }}</td>
                <td>{{ m.causale }}</td>
                <td class="num" [class.negativo]="m.tipo === 'ADDEBITO'">
                  {{ m.tipo === 'ADDEBITO' ? '-' : '+' }}{{ m.importo | currency: 'EUR' }}
                </td>
                <td class="num">{{ m.saldoDopo | currency: 'EUR' }}</td>
              </tr>
            }
          </tbody>
        </table>
        <div class="paginazione">
          <button (click)="vaiAPagina(pagina.page.number - 1)" [disabled]="pagina.page.number === 0">‹ Precedenti</button>
          <span>Pagina {{ pagina.page.number + 1 }} di {{ pagina.page.totalPages || 1 }}</span>
          <button (click)="vaiAPagina(pagina.page.number + 1)" [disabled]="pagina.page.number + 1 >= pagina.page.totalPages">Successivi ›</button>
        </div>
        <a routerLink="/bonifico" [queryParams]="{ da: selezionato() }">Nuovo bonifico da questo conto</a>
      </section>
    }
  `,
})
export class Conti implements OnInit {
  private readonly banca = inject(BancaService);

  protected readonly profilo = signal<Profilo | null>(null);
  protected readonly conti = signal<Conto[]>([]);
  protected readonly selezionato = signal<string | null>(null);
  protected readonly movimenti = signal<Pagina<Movimento> | null>(null);
  protected readonly errore = signal<string | null>(null);

  ngOnInit(): void {
    this.banca.profilo().subscribe({ next: (p) => this.profilo.set(p), error: (e) => this.errore.set(messaggioErrore(e)) });
    this.banca.mieiConti().subscribe({
      next: (conti) => {
        this.conti.set(conti);
        if (conti.length > 0) {
          this.seleziona(conti[0].iban);
        }
      },
      error: (e) => this.errore.set(messaggioErrore(e)),
    });
  }

  seleziona(iban: string): void {
    this.selezionato.set(iban);
    this.vaiAPagina(0);
  }

  vaiAPagina(numero: number): void {
    const iban = this.selezionato();
    if (iban) {
      this.banca.movimenti(iban, numero).subscribe({
        next: (p) => this.movimenti.set(p),
        error: (e) => this.errore.set(messaggioErrore(e)),
      });
    }
  }
}
