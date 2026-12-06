package com.example.minibank.service;

/**
 * Evento applicativo: "è stato richiesto un estratto conto" (lezione 18).
 * <p>
 * Chi crea la richiesta non sa chi la elaborerà: pubblica l'evento e basta. È lo stesso disaccoppiamento
 * che nella lezione 20 porteremo fuori dall'applicazione con Kafka.
 */
public record EstrattoRichiesto(String idRichiesta) {
}
