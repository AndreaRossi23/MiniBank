package com.example.minibank.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Un importo in euro, sempre positivo o zero.
 * <p>
 * <b>Perché {@link BigDecimal} e non {@code double}?</b> I numeri in virgola mobile sono
 * approssimati: {@code 0.1 + 0.2} vale {@code 0.30000000000000004}. In banca un centesimo
 * sbagliato è un errore: per il denaro si usa sempre {@code BigDecimal}.
 * <p>
 * È un <b>record</b>: immutabile, con equals/hashCode/toString generati. Le operazioni
 * ({@link #piu}, {@link #meno}) non modificano l'oggetto ma ne restituiscono uno nuovo.
 */
public record Importo(BigDecimal valore) implements Comparable<Importo> {

    public static final Importo ZERO = new Importo(BigDecimal.ZERO);

    /** Costruttore compatto: valida e normalizza a 2 decimali, una volta per tutte. */
    public Importo {
        Objects.requireNonNull(valore, "Il valore dell'importo è obbligatorio");
        if (valore.signum() < 0) {
            throw new IllegalArgumentException("Un importo non può essere negativo: " + valore);
        }
        valore = valore.setScale(2, RoundingMode.HALF_EVEN);
    }

    /** Factory leggibile: {@code Importo.di("150.25")}. Da stringa per non passare da un double. */
    public static Importo di(String valore) {
        return new Importo(new BigDecimal(valore));
    }

    public Importo piu(Importo altro) {
        return new Importo(valore.add(altro.valore));
    }

    /** Lancia eccezione se il risultato sarebbe negativo: un importo non va mai sotto zero. */
    public Importo meno(Importo altro) {
        return new Importo(valore.subtract(altro.valore));
    }

    public boolean isMaggioreDi(Importo altro) {
        return compareTo(altro) > 0;
    }

    public boolean isZero() {
        return valore.signum() == 0;
    }

    @Override
    public int compareTo(Importo altro) {
        return valore.compareTo(altro.valore);
    }

    @Override
    public String toString() {
        return valore.toPlainString() + " EUR";
    }
}
