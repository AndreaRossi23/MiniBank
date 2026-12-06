/**
 * Livello <b>service</b>: coordina le operazioni di business.
 * <p>
 * Il service orchestra: recupera i conti dal repository, chiama le regole del dominio
 * ({@code conto.addebita(...)}), salva il risultato. Non sa nulla di HTTP né di come
 * i dati sono memorizzati.
 */
package com.example.minibank.service;
