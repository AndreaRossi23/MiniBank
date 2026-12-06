package com.example.minibank.integration;

import com.example.minibank.repository.ProdottoRepository;
import com.example.minibank.support.TestDiIntegrazione;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Il catalogo prodotti dall'API HTTP fino a MongoDB vero (lezione 13): nella lezione 11 era testato solo con i mock.
 */
@TestDiIntegrazione
@WithMockUser(roles = "OPERATORE") // lezione 14: le API usate richiedono un operatore
class CatalogoIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProdottoRepository prodottoRepository;

    @BeforeEach
    void catalogoVuoto() {
        prodottoRepository.deleteAll();
    }

    @Test
    void creaCercaEDisattivaUnProdotto() throws Exception {
        mockMvc.perform(post("/api/v1/prodotti").contentType(MediaType.APPLICATION_JSON).content("""
                        { "codice": "CARTA-TEST", "nome": "Carta Test", "tipo": "CARTA", "canoneMensile": 3.50,
                          "caratteristiche": { "circuito": "VISA", "plafondMensile": 2500 } }"""))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/prodotti/carte").param("circuito", "visa"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].codice").value("CARTA-TEST"))
                .andExpect(jsonPath("$[0].caratteristiche.plafondMensile").value(2500))
                .andExpect(jsonPath("$[0].canoneMensile").value(3.50));

        mockMvc.perform(delete("/api/v1/prodotti/CARTA-TEST")).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/prodotti")).andExpect(jsonPath("$.length()").value(0));
        assertThat(prodottoRepository.findByCodice("CARTA-TEST")).get()
                .extracting(p -> p.isAttivo()).isEqualTo(false);
    }

    @Test
    void codiceDuplicatoDa409() throws Exception {
        String prodotto = """
                { "codice": "CONTO-TEST", "nome": "Conto Test", "tipo": "CONTO", "canoneMensile": 0 }""";
        mockMvc.perform(post("/api/v1/prodotti").contentType(MediaType.APPLICATION_JSON).content(prodotto))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/prodotti").contentType(MediaType.APPLICATION_JSON).content(prodotto))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODOTTO_GIA_ESISTENTE"));
    }
}
