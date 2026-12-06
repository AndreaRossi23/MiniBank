/**
 * I tipi TypeScript delle risposte JSON di MiniBank: corrispondono ai record *Response del backend.
 * (Con la specifica OpenAPI della lezione 05 si potrebbero anche generare in automatico.)
 */

export interface TokenResponse {
  access_token: string;
  token_type: string;
  expires_in: number;
}

export interface Cliente {
  id: number;
  nominativo: string;
  codiceFiscale: string;
  email: string;
  clienteDal: string;
}

export interface Profilo {
  username: string;
  ruolo: 'CLIENTE' | 'OPERATORE';
  cliente: Cliente;
}

export interface Conto {
  iban: string;
  intestatario: string;
  saldo: number;
  dataApertura: string | null;
}

export interface Movimento {
  tipo: 'ACCREDITO' | 'ADDEBITO';
  importo: number;
  causale: string;
  riferimento: string;
  saldoDopo: number;
  dataOra: string;
}

/** Il formato PagedModel di Spring Data (lezione 09). */
export interface Pagina<T> {
  content: T[];
  page: { size: number; number: number; totalElements: number; totalPages: number };
}

export interface BonificoRequest {
  ibanOrdinante: string;
  ibanBeneficiario: string;
  importo: number;
  causale: string;
}

export interface BonificoResponse {
  riferimento: string;
  beneficiario: string;
  importo: number;
  saldoOrdinante: number;
}

export interface Prodotto {
  codice: string;
  nome: string;
  tipo: 'CONTO' | 'CARTA' | 'MUTUO' | 'INVESTIMENTO';
  descrizione: string | null;
  canoneMensile: number;
  caratteristiche: Record<string, unknown>;
}

/** Il formato unico degli errori di MiniBank (lezione 04). */
export interface ErroreApi {
  status: number;
  code: string;
  message: string;
  dettagli?: { campo: string; messaggio: string }[];
  correlationId?: string;
}

/** Messaggio leggibile da un errore HTTP: usa il formato di MiniBank quando c'è. */
export function messaggioErrore(errore: { status: number; error?: unknown }): string {
  const api = errore.error as ErroreApi | undefined;
  if (api?.dettagli?.length) {
    return api.dettagli.map((d) => d.messaggio).join('; ');
  }
  if (api?.message) {
    return api.message;
  }
  return errore.status === 0
    ? 'Server non raggiungibile (è avviato? CORS configurato?)'
    : `Errore ${errore.status}`;
}
