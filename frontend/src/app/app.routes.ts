import { Routes } from '@angular/router';
import { soloAutenticati } from './core/auth.guard';
import { Bonifico } from './pagine/bonifico/bonifico';
import { Catalogo } from './pagine/catalogo/catalogo';
import { Conti } from './pagine/conti/conti';
import { Login } from './pagine/login/login';

/** Le "pagine" dell'app: il router mostra il componente giusto in base all'URL, senza ricaricare la pagina. */
export const routes: Routes = [
  { path: 'login', component: Login },
  { path: 'catalogo', component: Catalogo },
  { path: 'conti', component: Conti, canActivate: [soloAutenticati] },
  { path: 'bonifico', component: Bonifico, canActivate: [soloAutenticati] },
  { path: '', pathMatch: 'full', redirectTo: 'conti' },
  { path: '**', redirectTo: 'conti' },
];
