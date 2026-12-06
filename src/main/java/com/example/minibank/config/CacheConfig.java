package com.example.minibank.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.boot.cache.autoconfigure.CacheManagerCustomizer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cache di MiniBank (lezione 18), con <b>Caffeine</b>: cache in memoria, veloce, con scadenza e dimensione massima.
 * <p>
 * {@code @EnableCaching} attiva {@code @Cacheable} / {@code @CacheEvict}: come {@code @Transactional}, funzionano
 * tramite proxy. La prima chiamata esegue il metodo e salva il risultato; le successive con gli stessi parametri
 * restituiscono il valore salvato senza eseguire il metodo.
 * <p>
 * Ogni cache ha la sua durata, perché i dati invecchiano a velocità diverse.
 * La cache è <b>per istanza</b>: con più istanze dell'applicazione ognuna ha la sua copia
 * (per una cache condivisa si usa Redis, con le stesse annotazioni).
 */
@Configuration
@EnableCaching
public class CacheConfig {

    public static final String TASSI = "tassi";
    public static final String CATALOGO = "catalogo";

    @Bean
    public CacheManagerCustomizer<CaffeineCacheManager> cacheMiniBank(MiniBankProperties properties) {
        return manager -> {
            // I tassi di cambio cambiano poche volte al giorno: inutile chiamare il servizio esterno a ogni conversione
            manager.registerCustomCache(TASSI, Caffeine.newBuilder()
                    .expireAfterWrite(properties.cache().tassi())
                    .maximumSize(500)
                    .recordStats()
                    .build());
            // Il catalogo cambia di rado e lo svuotiamo noi a ogni modifica (@CacheEvict)
            manager.registerCustomCache(CATALOGO, Caffeine.newBuilder()
                    .expireAfterWrite(properties.cache().catalogo())
                    .maximumSize(50)
                    .recordStats()
                    .build());
        };
    }
}
