package com.example.minibank.service;

import com.example.minibank.domain.TipoProdotto;
import com.example.minibank.exception.ErrorCode;
import com.example.minibank.repository.ProdottoRepository;
import com.example.minibank.repository.model.ProdottoDocument;
import com.example.minibank.service.dto.ProdottoDto;
import com.example.minibank.service.mapper.ProdottoMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Il service del catalogo si testa come quelli JPA: il repository Mongo è un'interfaccia, quindi un mock.
 * I test su un MongoDB vero arrivano nella lezione 13 (Testcontainers).
 */
@ExtendWith(MockitoExtension.class)
class ProdottoServiceTest {

    @Mock
    private ProdottoRepository prodottoRepository;

    private ProdottoService prodottoService;

    @BeforeEach
    void setUp() {
        prodottoService = new ProdottoService(prodottoRepository, Mappers.getMapper(ProdottoMapper.class));
    }

    private static ProdottoDocument carta(String codice, String circuito) {
        ProdottoDocument carta = new ProdottoDocument();
        carta.setCodice(codice);
        carta.setNome("Carta " + codice);
        carta.setTipo(TipoProdotto.CARTA);
        carta.setCanoneMensile(new BigDecimal("2.00"));
        carta.setCaratteristiche(Map.of("circuito", circuito));
        return carta;
    }

    @Test
    void catalogoCompletoOPerTipo() {
        when(prodottoRepository.findByAttivoTrueOrderByTipoAscNomeAsc()).thenReturn(List.of(carta("A", "VISA")));
        when(prodottoRepository.findByTipoAndAttivoTrueOrderByCanoneMensileAsc(TipoProdotto.CARTA))
                .thenReturn(List.of(carta("A", "VISA"), carta("B", "MASTERCARD")));

        assertThat(prodottoService.catalogo(null)).hasSize(1);
        assertThat(prodottoService.catalogo(TipoProdotto.CARTA)).hasSize(2);
    }

    @Test
    void carteDelCircuitoNormalizzaInMaiuscolo() {
        when(prodottoRepository.carteDelCircuito("VISA")).thenReturn(List.of(carta("A", "VISA")));

        assertThat(prodottoService.carteDelCircuito("visa"))
                .extracting(ProdottoDto::caratteristiche)
                .containsExactly(Map.of("circuito", "VISA"));
    }

    @Test
    void filtroPerCanone() {
        when(prodottoRepository.findByAttivoTrueAndCanoneMensileLessThanEqualOrderByCanoneMensileAsc(new BigDecimal("5")))
                .thenReturn(List.of(carta("A", "VISA")));

        assertThat(prodottoService.conCanoneFinoA(new BigDecimal("5"))).hasSize(1);
    }

    @Test
    void creaUnProdottoNuovoAttivo() {
        when(prodottoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        ProdottoDto nuovo = new ProdottoDto("CARTA-NEW", "Carta New", TipoProdotto.CARTA, null,
                BigDecimal.ONE, true, Map.of("circuito", "VISA"), null);

        assertThat(prodottoService.crea(nuovo).attivo()).isTrue();
    }

    @Test
    void codiceGiaEsistente() {
        when(prodottoRepository.existsByCodice("CARTA-GOLD")).thenReturn(true);
        ProdottoDto doppione = new ProdottoDto("CARTA-GOLD", "Doppione", TipoProdotto.CARTA, null,
                BigDecimal.ONE, true, Map.of(), null);

        assertThatThrownBy(() -> prodottoService.crea(doppione))
                .extracting("errorCode").isEqualTo(ErrorCode.PRODOTTO_GIA_ESISTENTE);
        verify(prodottoRepository, never()).save(any());
    }

    @Test
    void disattivaNonCancellaMaSpegne() {
        ProdottoDocument gold = carta("CARTA-GOLD", "MASTERCARD");
        when(prodottoRepository.findByCodice("CARTA-GOLD")).thenReturn(Optional.of(gold));

        prodottoService.disattiva("CARTA-GOLD");

        ArgumentCaptor<ProdottoDocument> salvato = ArgumentCaptor.forClass(ProdottoDocument.class);
        verify(prodottoRepository).save(salvato.capture());
        assertThat(salvato.getValue().isAttivo()).isFalse();
        verify(prodottoRepository, never()).delete(any());
    }

    @Test
    void prodottoInesistente() {
        when(prodottoRepository.findByCodice("NON-ESISTE")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> prodottoService.trova("NON-ESISTE"))
                .extracting("errorCode").isEqualTo(ErrorCode.PRODOTTO_NON_TROVATO);
    }
}
