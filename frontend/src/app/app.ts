import { Component, inject } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from './core/auth.service';

/** La cornice dell'app: barra di navigazione e area in cui il router mostra la pagina corrente. */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  template: `
    <header>
      <span class="logo">MiniBank</span>
      <nav>
        <a routerLink="/catalogo" routerLinkActive="attivo">Prodotti</a>
        @if (auth.autenticato()) {
          <a routerLink="/conti" routerLinkActive="attivo">I miei conti</a>
          <a routerLink="/bonifico" routerLinkActive="attivo">Bonifico</a>
          <button class="link" (click)="esci()">Esci</button>
        } @else {
          <a routerLink="/login" routerLinkActive="attivo">Accedi</a>
        }
      </nav>
    </header>
    <main>
      <router-outlet />
    </main>
  `,
})
export class App {
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  esci(): void {
    this.auth.logout();
    this.router.navigate(['/login']);
  }
}
