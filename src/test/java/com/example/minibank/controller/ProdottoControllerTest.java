package com.example.minibank.controller;

import com.example.minibank.domain.TipoProdotto;
import com.example.minibank.service.ProdottoService;
import com.example.minibank.service.dto.ProdottoDto;
import com.example.minibank.service.mapper.ProdottoMapperImpl;
import com.example.minibank.security.RisposteErroreSicurezza;
import com.example.minibank.security.SecurityConfig;
import com.example.minibank.security.UtenteDetailsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AuthenticationManagerResolver;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ProdottoController.class)
@ActiveProfiles("test")
@Import({ProdottoMapperImpl.class, SecurityConfig.class, RisposteErroreSicurezza.class})
@WithMockUser(roles = "OPERATORE") // lezione 14: utente finto con ruolo operatore per tutti i test
class ProdottoControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UtenteDetailsService utenteDetailsService; // richiesto da SecurityConfig, non usato

    @MockitoBean
    private AuthenticationManagerResolver<HttpServletRequest> risolutoreEmittenti; // lezioni 15-16: non usato con @WithMockUser

    @MockitoBean
    private ProdottoService prodottoService;

    @Test
    void lecaratteristicheDiventanoUnOggettoJson() throws Exception {
        when(prodottoService.catalogo(TipoProdotto.CARTA)).thenReturn(List.of(new ProdottoDto("CARTA-GOLD", "Carta Gold",
                TipoProdotto.CARTA, null, new BigDecimal("8.00"), true, Map.of("circuito", "MASTERCARD"), null)));

        mockMvc.perform(get("/api/v1/prodotti").param("tipo", "CARTA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].caratteristiche.circuito").value("MASTERCARD"))
                .andExpect(jsonPath("$[0].canoneMensile").value(8.00));
    }

    @Test
    void conCanoneMassimoUsaIlFiltroPerCanone() throws Exception {
        mockMvc.perform(get("/api/v1/prodotti").param("canoneMassimo", "5"))
                .andExpect(status().isOk());

        verify(prodottoService).conCanoneFinoA(new BigDecimal("5"));
    }

    @Test
    void tipoInesistenteDa400() throws Exception {
        mockMvc.perform(get("/api/v1/prodotti").param("tipo", "BITCOIN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARAMETRO_NON_VALIDO"));
    }

    @Test
    void codiceNonValidoDa400() throws Exception {
        mockMvc.perform(post("/api/v1/prodotti").contentType(MediaType.APPLICATION_JSON).content("""
                        { "codice": "minuscolo", "nome": "X", "tipo": "CARTA", "canoneMensile": 1 }"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.dettagli[0].campo").value("codice"));
    }

    @Test
    void creaRisponde201() throws Exception {
        when(prodottoService.crea(any())).thenAnswer(inv -> inv.getArgument(0));

        mockMvc.perform(post("/api/v1/prodotti").contentType(MediaType.APPLICATION_JSON).content("""
                        { "codice": "CARTA-NEW", "nome": "Carta New", "tipo": "CARTA", "canoneMensile": 1,
                          "caratteristiche": { "circuito": "VISA", "plafondMensile": 2000 } }"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.caratteristiche.plafondMensile").value(2000));
    }

    @Test
    void disattivaRisponde204() throws Exception {
        mockMvc.perform(delete("/api/v1/prodotti/CARTA-GOLD"))
                .andExpect(status().isNoContent());

        verify(prodottoService).disattiva("CARTA-GOLD");
    }
}
