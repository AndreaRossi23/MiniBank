package com.example.minibank.domain;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IbanTest {

    private static final String IBAN_VALIDO = "IT60X0542811101000000123456";

    @Test
    void accettaUnIbanValidoAncheConSpaziEMinuscole() {
        Iban iban = Iban.di("it60 x054 2811 1010 0000 0123 456");

        assertThat(iban.valore()).isEqualTo(IBAN_VALIDO);
        assertThat(iban.formattato()).isEqualTo("IT60 X054 2811 1010 0000 0123 456");
        assertThat(iban.abi()).isEqualTo("05428");
    }

    @Test
    void rifiutaCifreDiControlloSbagliate() {
        assertThatThrownBy(() -> Iban.di("IT61X0542811101000000123456"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cifre di controllo");
    }

    @Test
    void generaIbanItalianiValidi() {
        Iban generato = Iban.italiano('X', "99999", "01600", "000000000001");

        // Se il costruttore non ha lanciato eccezioni, il checksum calcolato è corretto
        assertThat(generato.valore()).startsWith("IT").hasSize(27).endsWith("000000000001");
    }

    @Test
    void lambdaStreamEOptionalSuUnaListaDiIban() {
        List<String> daValidare = List.of(IBAN_VALIDO, "IT00ERRATO", "DE89370400440532013000");

        Predicate<String> isValido = testo -> {
            try {
                Iban.di(testo);
                return true;
            } catch (IllegalArgumentException e) {
                return false;
            }
        };

        List<Iban> validi = daValidare.stream()
                .filter(isValido)
                .map(Iban::di)          // method reference: equivale a testo -> Iban.di(testo)
                .toList();

        Optional<Iban> primoDiUnaBanca = validi.stream()
                .filter(iban -> iban.abi().equals("99999"))
                .findFirst();

        assertThat(validi).hasSize(1);  // l'IBAN tedesco non è un IBAN italiano
        assertThat(primoDiUnaBanca).isEmpty();
    }
}
