package com.example.minibank.service;

import com.example.minibank.client.antiriciclaggio.AntiriciclaggioClient;
import com.example.minibank.client.antiriciclaggio.VerificaResponse;
import com.example.minibank.client.antiriciclaggio.VerificaResponse.Esito;
import com.example.minibank.config.MiniBankProperties;
import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.domain.Iban;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.repository.model.ContoEntity;
import com.example.minibank.service.dto.ClienteDto;
import com.example.minibank.service.mapper.ClienteMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * <b>Unit test</b> del service: nessun Spring, nessun database, nessuna rete. Velocissimo.
 * <p>
 * Le dipendenze esterne (repository, client HTTP) sono sostituite da <b>mock</b> Mockito:
 * oggetti finti a cui diciamo cosa rispondere ({@code when(...).thenReturn(...)}) e a cui poi
 * chiediamo cosa è successo ({@code verify(...)}). Il mapper invece è quello vero: è puro codice
 * generato, senza dipendenze, e usarlo rende il test più realistico.
 * <p>
 * Ogni test segue lo schema <b>Arrange / Act / Assert</b> (prepara, esegui, verifica).
 */
@ExtendWith(MockitoExtension.class)
class ClienteServiceTest {

    @Mock
    private ClienteRepository clienteRepository;

    @Mock
    private AntiriciclaggioClient antiriciclaggioClient;

    private ClienteService clienteService;

    /** La configurazione è un record: nei test la costruiamo direttamente, senza file YAML. */
    private static final MiniBankProperties PROPERTIES = new MiniBankProperties(
            new MiniBankProperties.Banca("MiniBank", "99999", "01600"),
            new MiniBankProperties.Clienti(18),
            new MiniBankProperties.Bonifici(new BigDecimal("50000.00")),
            new MiniBankProperties.Antiriciclaggio(URI.create("http://localhost:1080")),
                new MiniBankProperties.Resilienza(2, 10),
                new MiniBankProperties.Jwt("non-usata-in-questo-test", "minibank", java.time.Duration.ofMinutes(15)),
                new MiniBankProperties.Sso("http://sso.test", URI.create("http://sso.test/certs"), "minibank-api"),
                new MiniBankProperties.Cors(java.util.List.of()));

    @BeforeEach
    void setUp() {
        ClienteMapper mapper = Mappers.getMapper(ClienteMapper.class);
        // Dependency Injection via costruttore (lezione 00): nei test la facciamo noi, a mano
        clienteService = new ClienteService(clienteRepository, mapper, antiriciclaggioClient, PROPERTIES);
    }

    private static ClienteDto nuovoCliente(LocalDate dataNascita) {
        return new ClienteDto(null, "Mario", "Rossi", "RSSMRA90E14F205X",
                "mario.rossi@example.com", dataNascita, "Milano", null);
    }

    private static ClienteEntity entity(Long id) {
        ClienteEntity entity = new ClienteEntity();
        entity.setId(id);
        entity.setNome("Mario");
        entity.setCognome("Rossi");
        entity.setCodiceFiscale("RSSMRA90E14F205X");
        entity.setEmail("mario.rossi@example.com");
        entity.setDataNascita(LocalDate.of(1990, 5, 14));
        entity.setDataRegistrazione(LocalDateTime.of(2026, 1, 1, 9, 0));
        return entity;
    }

    @Nested
    @DisplayName("registra")
    class Registra {

        @Test
        @DisplayName("salva il cliente se tutti i controlli passano")
        void salvaIlCliente() {
            // Arrange
            when(antiriciclaggioClient.verifica("RSSMRA90E14F205X"))
                    .thenReturn(new VerificaResponse(Esito.CONSENTITO, "AML-1"));
            when(clienteRepository.save(any(ClienteEntity.class))).thenAnswer(invocazione -> {
                ClienteEntity daSalvare = invocazione.getArgument(0);
                daSalvare.setId(42L); // simuliamo l'id generato dal database
                return daSalvare;
            });

            // Act
            ClienteDto registrato = clienteService.registra(nuovoCliente(LocalDate.of(1990, 5, 14)));

            // Assert
            assertThat(registrato.id()).isEqualTo(42L);
            ArgumentCaptor<ClienteEntity> salvato = ArgumentCaptor.forClass(ClienteEntity.class);
            verify(clienteRepository).save(salvato.capture());
            assertThat(salvato.getValue().getCodiceFiscale()).isEqualTo("RSSMRA90E14F205X");
        }

        @Test
        @DisplayName("rifiuta un codice fiscale già registrato senza chiamare il servizio esterno")
        void codiceFiscaleDuplicato() {
            when(clienteRepository.existsByCodiceFiscale("RSSMRA90E14F205X")).thenReturn(true);

            assertThatThrownBy(() -> clienteService.registra(nuovoCliente(LocalDate.of(1990, 5, 14))))
                    .isInstanceOf(MiniBankException.class)
                    .extracting("errorCode").isEqualTo(ErrorCode.CODICE_FISCALE_GIA_REGISTRATO);
            verify(clienteRepository, never()).save(any());
            verifyNoInteractions(antiriciclaggioClient);
        }

        @Test
        @DisplayName("rifiuta un'email già registrata")
        void emailDuplicata() {
            when(clienteRepository.existsByEmail("mario.rossi@example.com")).thenReturn(true);

            assertThatThrownBy(() -> clienteService.registra(nuovoCliente(LocalDate.of(1990, 5, 14))))
                    .extracting("errorCode").isEqualTo(ErrorCode.EMAIL_GIA_REGISTRATA);
            verify(clienteRepository, never()).save(any());
        }

        @Test
        @DisplayName("non registra un cliente segnalato dal servizio antiriciclaggio")
        void clienteSegnalato() {
            when(antiriciclaggioClient.verifica(anyString()))
                    .thenReturn(new VerificaResponse(Esito.SEGNALATO, "AML-2"));

            assertThatThrownBy(() -> clienteService.registra(nuovoCliente(LocalDate.of(1990, 5, 14))))
                    .extracting("errorCode").isEqualTo(ErrorCode.CLIENTE_NON_AMMISSIBILE);
            verify(clienteRepository, never()).save(any());
        }

        @Test
        @DisplayName("propaga l'errore se il servizio esterno non è disponibile")
        void servizioEsternoNonDisponibile() {
            when(antiriciclaggioClient.verifica(anyString()))
                    .thenThrow(new MiniBankException(ErrorCode.SERVIZIO_ESTERNO_NON_DISPONIBILE, "antiriciclaggio"));

            assertThatThrownBy(() -> clienteService.registra(nuovoCliente(LocalDate.of(1990, 5, 14))))
                    .extracting("errorCode").isEqualTo(ErrorCode.SERVIZIO_ESTERNO_NON_DISPONIBILE);
            verify(clienteRepository, never()).save(any());
        }

        /**
         * Test parametrizzato: lo stesso test con dati diversi. I casi limite (il giorno del
         * diciottesimo compleanno, il giorno prima) sono dove si nascondono i bug.
         */
        @ParameterizedTest(name = "nato {0} anni e {1} giorni fa → ammesso: {2}")
        @CsvSource({
                "18, 0, true",    // compie 18 anni oggi
                "18, -1, false",  // li compie domani
                "40, 0, true",
                "10, 0, false"
        })
        void regolaDellaMaggioreEta(int anni, int giorni, boolean ammesso) {
            LocalDate nascita = LocalDate.now().minusYears(anni).minusDays(giorni);
            if (ammesso) {
                when(antiriciclaggioClient.verifica(anyString()))
                        .thenReturn(new VerificaResponse(Esito.CONSENTITO, "AML-1"));
                when(clienteRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            }

            if (ammesso) {
                assertThat(clienteService.registra(nuovoCliente(nascita))).isNotNull();
            } else {
                assertThatThrownBy(() -> clienteService.registra(nuovoCliente(nascita)))
                        .extracting("errorCode").isEqualTo(ErrorCode.CLIENTE_MINORENNE);
            }
        }
    }

    @Nested
    @DisplayName("lettura e ricerca")
    class Lettura {

        @Test
        void trovaUnClienteEsistente() {
            when(clienteRepository.findById(1L)).thenReturn(Optional.of(entity(1L)));

            assertThat(clienteService.trova(1L).cognome()).isEqualTo("Rossi");
        }

        @Test
        void clienteInesistenteDaNonTrovato() {
            when(clienteRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> clienteService.trova(99L))
                    .isInstanceOf(MiniBankException.class)
                    .hasMessage("Cliente con id 99 non trovato");
        }

        @Test
        void elencoConverteTutteLeEntity() {
            when(clienteRepository.findAll()).thenReturn(List.of(entity(1L), entity(2L)));

            assertThat(clienteService.elenco()).extracting(ClienteDto::id).containsExactly(1L, 2L);
        }

        @Test
        void conLaCittaCercaPerCitta() {
            when(clienteRepository.findByCittaIgnoreCase("milano")).thenReturn(List.of(entity(1L)));

            assertThat(clienteService.cerca("ignorato", "milano")).hasSize(1);
            verify(clienteRepository, never()).findByCognomeContainingIgnoreCaseOrderByCognomeAscNomeAsc(anyString());
        }

        @Test
        void senzaCittaCercaPerCognome() {
            when(clienteRepository.findByCognomeContainingIgnoreCaseOrderByCognomeAscNomeAsc("ross"))
                    .thenReturn(List.of(entity(1L)));

            assertThat(clienteService.cerca("ross", null)).hasSize(1);
        }
    }

    @Nested
    @DisplayName("aggiorna ed elimina")
    class Modifica {

        @Test
        void aggiornaICampiDellEntity() {
            ClienteEntity esistente = entity(1L);
            when(clienteRepository.findById(1L)).thenReturn(Optional.of(esistente));

            ClienteDto modificato = new ClienteDto(null, "Mario", "Rossi", "RSSMRA90E14F205X",
                    "nuova@example.com", LocalDate.of(1990, 5, 14), "Torino", null);
            ClienteDto risultato = clienteService.aggiorna(1L, modificato);

            assertThat(risultato.citta()).isEqualTo("Torino");
            assertThat(esistente.getEmail()).isEqualTo("nuova@example.com"); // dirty checking: niente save()
            verify(clienteRepository, never()).save(any());
        }

        @Test
        void nonAggiornaSeIlCodiceFiscaleEDiUnAltroCliente() {
            when(clienteRepository.findById(1L)).thenReturn(Optional.of(entity(1L)));
            when(clienteRepository.existsByCodiceFiscaleAndIdNot("RSSMRA90E14F205X", 1L)).thenReturn(true);

            assertThatThrownBy(() -> clienteService.aggiorna(1L, nuovoCliente(LocalDate.of(1990, 5, 14))))
                    .extracting("errorCode").isEqualTo(ErrorCode.CODICE_FISCALE_GIA_REGISTRATO);
        }

        @Test
        void nonAggiornaSeLEmailEDiUnAltroCliente() {
            when(clienteRepository.findById(1L)).thenReturn(Optional.of(entity(1L)));
            when(clienteRepository.existsByEmailAndIdNot("mario.rossi@example.com", 1L)).thenReturn(true);

            assertThatThrownBy(() -> clienteService.aggiorna(1L, nuovoCliente(LocalDate.of(1990, 5, 14))))
                    .extracting("errorCode").isEqualTo(ErrorCode.EMAIL_GIA_REGISTRATA);
        }

        @Test
        void eliminaUnClienteEsistente() {
            ClienteEntity esistente = entity(1L);
            when(clienteRepository.findById(1L)).thenReturn(Optional.of(esistente));

            clienteService.elimina(1L);

            verify(clienteRepository).delete(esistente);
        }

        @Test
        @DisplayName("non elimina un cliente che ha dei conti (lezione 09)")
        void nonEliminaUnClienteConConti() {
            ClienteEntity conConti = entity(1L);
            conConti.getConti().add(new ContoEntity(Iban.di("IT60X0542811101000000123456"), conConti));
            when(clienteRepository.findById(1L)).thenReturn(Optional.of(conConti));

            assertThatThrownBy(() -> clienteService.elimina(1L))
                    .extracting("errorCode").isEqualTo(ErrorCode.CLIENTE_CON_CONTI);
            verify(clienteRepository, never()).delete(any());
        }

        @Test
        void eliminareUnClienteInesistenteDaNonTrovato() {
            when(clienteRepository.findById(5L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> clienteService.elimina(5L))
                    .extracting("errorCode").isEqualTo(ErrorCode.CLIENTE_NON_TROVATO);
        }
    }
}
