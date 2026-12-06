import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { messaggioErrore } from '../../core/modelli';

/** Pagina di login: POST /api/v1/auth/token, poi i miei conti. */
@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule],
  template: `
    <section class="scheda stretta">
      <h1>Accedi all'home banking</h1>
      @if (scaduto) {
        <p class="avviso">La sessione è scaduta: accedi di nuovo.</p>
      }
      <form [formGroup]="form" (ngSubmit)="accedi()">
        <label>Username <input formControlName="username" autocomplete="username" /></label>
        <label>Password <input formControlName="password" type="password" autocomplete="current-password" /></label>
        <button type="submit" [disabled]="form.invalid || inCorso()">Accedi</button>
      </form>
      @if (errore()) {
        <p class="errore">{{ errore() }}</p>
      }
      <p class="nota">Utenti demo: <code>lucia</code> / <code>Lucia#2026</code>, <code>paolo</code> / <code>Paolo#2026</code></p>
    </section>
  `,
})
export class Login {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly scaduto = inject(ActivatedRoute).snapshot.queryParamMap.has('scaduto');
  protected readonly inCorso = signal(false);
  protected readonly errore = signal<string | null>(null);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    username: ['', Validators.required],
    password: ['', Validators.required],
  });

  accedi(): void {
    this.inCorso.set(true);
    this.errore.set(null);
    const { username, password } = this.form.getRawValue();
    this.auth.login(username, password).subscribe({
      next: () => this.router.navigate(['/conti']),
      error: (e) => {
        this.errore.set(e.status === 401 ? 'Username o password non corretti' : messaggioErrore(e));
        this.inCorso.set(false);
      },
    });
  }
}
