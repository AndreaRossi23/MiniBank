/**
 * Livello <b>controller</b>: riceve le richieste HTTP e restituisce le risposte.
 * <p>
 * È la "porta d'ingresso": legge l'input, lo passa al service e trasforma il risultato
 * in una risposta HTTP. Nessuna logica di business qui. Si riempie dalla lezione 01-mvc.
 * <p>
 * Flusso: <b>Controller → Service → Repository</b>; il {@code domain} è usato da tutti.
 */
package com.example.minibank.controller;
