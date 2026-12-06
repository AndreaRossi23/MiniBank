import { CurrencyPipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { BancaService } from '../../core/banca.service';
import { BonificoResponse, Conto, messaggioErrore } from '../../core/modelli';

/**
 * Nuovo bonifico (POST /api/v1/bonifici).
 * I controlli del form aiutano l'utente, ma le regole vere (saldo, massimale, conto proprio) le applica il server:
 * qui mostriamo il messaggio che arriva nel formato errore di MiniBank.
 */
@Component({
  selector: 'app-bonifico',
  imports: [ReactiveFormsModule, CurrencyPipe],
  template: `
    <section class="scheda stretta">
      <h1>Nuovo bonifico</h1>
      <form [formGroup]="form" (ngSubmit)="invia()">
        <label>Dal conto
          <select formControlName="ibanOrdinante">
            @for (conto of conti(); track conto.iban) {
              <option [value]="conto.iban">{{ conto.iban }} ({{ conto.saldo | currency: 'EUR' }})</option>
            }
          </select>
        </label>
        <label>IBAN beneficiario <input formControlName="ibanBeneficiario" placeholder="IT60X9999901600000000000001" /></label>
        <label>Importo (€) <input formControlName="importo" type="number" min="0.01" step="0.01" /></label>
        <label>Causale <input formControlName="causale" maxlength="140" /></label>
        <button type="submit" [disabled]="form.invalid || inCorso()">Esegui bonifico</button>
      </form>
      @if (esito(); as e) {
        <p class="ok">Bonifico di {{ e.importo | currency: 'EUR' }} eseguito. Nuovo saldo: {{ e.saldoOrdinante | currency: 'EUR' }}.
          <br /><small>Riferimento {{ e.riferimento }}</small></p>
      }
      @if (errore()) {
        <p class="errore">{{ errore() }}</p>
      }
    </section>
  `,
})
export class Bonifico implements OnInit {
  private readonly banca = inject(BancaService);
  private readonly contoIniziale = inject(ActivatedRoute).snapshot.queryParamMap.get('da');

  protected readonly conti = signal<Conto[]>([]);
  protected readonly inCorso = signal(false);
  protected readonly esito = signal<BonificoResponse | null>(null);
  protected readonly errore = signal<string | null>(null);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    ibanOrdinante: ['', Validators.required],
    ibanBeneficiario: ['', [Validators.required, Validators.pattern(/^IT\d{2}[A-Z]\d{10}[0-9A-Z]{12}$/)]],
    importo: [0, [Validators.required, Validators.min(0.01)]],
    causale: ['', [Validators.required, Validators.maxLength(140)]],
  });

  ngOnInit(): void {
    this.banca.mieiConti().subscribe((conti) => {
      this.conti.set(conti);
      this.form.controls.ibanOrdinante.setValue(this.contoIniziale ?? conti[0]?.iban ?? '');
    });
  }

  invia(): void {
    this.inCorso.set(true);
    this.esito.set(null);
    this.errore.set(null);
    this.banca.bonifico(this.form.getRawValue()).subscribe({
      next: (esito) => {
        this.esito.set(esito);
        this.inCorso.set(false);
        this.ngOnInit(); // saldi aggiornati
      },
      error: (e) => {
        this.errore.set(messaggioErrore(e));
        this.inCorso.set(false);
      },
    });
  }
}
