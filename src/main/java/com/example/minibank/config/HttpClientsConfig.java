package com.example.minibank.config;

import com.example.minibank.client.cambi.TassiCambioClient;
import org.springframework.context.annotation.Configuration;
import org.springframework.resilience.annotation.EnableResilientMethods;
import org.springframework.web.service.registry.ImportHttpServices;

/**
 * Lezione 12 - configurazione dei client HTTP.
 * <ul>
 *   <li>{@code @ImportHttpServices}: registra i client dichiarativi ({@code @HttpExchange}) come bean.
 *       Il gruppo "cambi" prende indirizzo e timeout da {@code spring.http.serviceclient.cambi.*}.</li>
 *   <li>{@code @EnableResilientMethods}: attiva {@code @Retryable} e {@code @ConcurrencyLimit} di Spring Framework 7.
 *       Come {@code @Transactional}, funzionano tramite proxy: vanno su metodi pubblici chiamati da un altro bean.</li>
 * </ul>
 */
@Configuration
@EnableResilientMethods
@ImportHttpServices(group = "cambi", types = TassiCambioClient.class)
public class HttpClientsConfig {
}
