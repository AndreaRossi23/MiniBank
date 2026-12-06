package com.example.minibank.integration;

import com.example.minibank.domain.TipoProdotto;
import com.example.minibank.repository.ProdottoRepository;
import com.example.minibank.service.CambioValutaService;
import com.example.minibank.service.ProdottoService;
import com.example.minibank.service.dto.ProdottoDto;
import com.example.minibank.support.TestDiIntegrazione;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockserver.integration.ClientAndServer;
import org.mockserver.verify.VerificationTimes;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockserver.model.HttpRequest.request;
import static org.mockserver.model.HttpResponse.response;

/**
 * La cache (lezione 18) misurata: quante volte si chiama davvero il servizio esterno o il database?
 * Il profilo test spegne la cache; qui la riaccendiamo con Caffeine.
 */
@TestDiIntegrazione
@TestPropertySource(properties = "spring.cache.type=caffeine")
class CacheIntegrationTest {

    private static final ClientAndServer servizioTassi = ClientAndServer.startClientAndServer(0);

    @DynamicPropertySource
    static void indirizzoServizioTassi(DynamicPropertyRegistry registry) {
        registry.add("spring.http.serviceclient.cambi.base-url", () -> "http://localhost:" + servizioTassi.getLocalPort());
    }

    @AfterAll
    static void ferma() {
        servizioTassi.stop();
    }

    @Autowired
    private CambioValutaService cambioValutaService;

    @Autowired
    private ProdottoService prodottoService;

    @Autowired
    private CacheManager cacheManager;

    @MockitoSpyBean
    private ProdottoRepository prodottoRepository;

    @BeforeEach
    void pulisci() {
        servizioTassi.reset();
        servizioTassi.when(request().withPath("/api/v1/tassi/EUR/USD"))
                .respond(response().withHeader("Content-Type", "application/json")
                        .withBody("{ \"da\": \"EUR\", \"a\": \"USD\", \"tasso\": 1.0842, \"data\": \"2026-12-05\" }"));
        cacheManager.getCacheNames().forEach(nome -> cacheManager.getCache(nome).clear());
        prodottoRepository.deleteAll();
        clearInvocations(prodottoRepository);
    }

    @Test
    void ilTassoSiChiedeUnaVoltaSolaPerCoppiaDiValute() {
        cambioValutaService.converti("EUR", "USD", new BigDecimal("100"));
        cambioValutaService.converti("EUR", "USD", new BigDecimal("250"));
        cambioValutaService.converti("EUR", "USD", new BigDecimal("1"));

        // Tre conversioni, una sola chiamata al servizio esterno: le altre due dalla cache
        servizioTassi.verify(request().withPath("/api/v1/tassi/EUR/USD"), VerificationTimes.exactly(1));
        assertThat(cacheManager.getCache("tassi").get("EUR-USD")).isNotNull();
    }

    @Test
    void ilCatalogoInCacheSiSvuotaQuandoCambia() {
        prodottoService.catalogo(null);
        prodottoService.catalogo(null);
        verify(prodottoRepository, times(1)).findByAttivoTrueOrderByTipoAscNomeAsc(); // la seconda dalla cache

        prodottoService.crea(new ProdottoDto("CONTO-NUOVO", "Conto Nuovo", TipoProdotto.CONTO, null,
                BigDecimal.ZERO, true, Map.of(), null));

        // @CacheEvict ha svuotato la cache: il nuovo prodotto si vede subito
        assertThat(prodottoService.catalogo(null)).extracting(ProdottoDto::codice).contains("CONTO-NUOVO");
        verify(prodottoRepository, times(2)).findByAttivoTrueOrderByTipoAscNomeAsc();
    }
}
