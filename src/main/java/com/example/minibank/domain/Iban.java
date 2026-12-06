package com.example.minibank.domain;

import java.math.BigInteger;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Un IBAN italiano valido (27 caratteri, es. {@code IT60X0542811101000000123456}).
 * <p>
 * Struttura: {@code IT} + 2 cifre di controllo + CIN (1 lettera) + ABI (5 cifre, la banca)
 * + CAB (5 cifre, la filiale) + numero di conto (12 caratteri).
 * <p>
 * Le cifre di controllo si verificano con l'algoritmo <b>mod 97</b> (ISO 13616):
 * si spostano i primi 4 caratteri in fondo, si trasforma ogni lettera in un numero
 * (A=10, B=11, ..., Z=35) e il numero risultante diviso per 97 deve dare resto 1.
 */
public record Iban(String valore) {

    private static final Pattern FORMATO_IT = Pattern.compile("IT\\d{2}[A-Z]\\d{10}[0-9A-Z]{12}");

    /** Normalizza (toglie spazi, maiuscolo) e valida. Un Iban non valido non può esistere. */
    public Iban {
        Objects.requireNonNull(valore, "L'IBAN è obbligatorio");
        valore = valore.replace(" ", "").toUpperCase();
        if (!FORMATO_IT.matcher(valore).matches()) {
            throw new IllegalArgumentException("Formato IBAN non valido: " + valore);
        }
        if (!checksumValido(valore)) {
            throw new IllegalArgumentException("Cifre di controllo IBAN errate: " + valore);
        }
    }

    public static Iban di(String valore) {
        return new Iban(valore);
    }

    /**
     * Costruisce un IBAN italiano calcolando le cifre di controllo.
     * Usato da MiniBank per assegnare l'IBAN ai nuovi conti.
     */
    public static Iban italiano(char cin, String abi, String cab, String numeroConto) {
        String bban = cin + abi + cab + numeroConto;
        int controllo = 98 - restoMod97(bban + "IT00");
        return new Iban("IT" + "%02d".formatted(controllo) + bban);
    }

    /** IBAN a gruppi di 4 caratteri, come si stampa sugli estratti conto. */
    public String formattato() {
        return valore.replaceAll("(.{4})(?!$)", "$1 ");
    }

    public String abi() {
        return valore.substring(5, 10);
    }

    private static boolean checksumValido(String iban) {
        String riordinato = iban.substring(4) + iban.substring(0, 4);
        return restoMod97(riordinato) == 1;
    }

    /** Stream API sui caratteri: ogni carattere diventa la sua rappresentazione numerica. */
    private static int restoMod97(String testo) {
        String numerico = testo.chars()
                .mapToObj(c -> String.valueOf(Character.getNumericValue(c)))
                .collect(Collectors.joining());
        return new BigInteger(numerico).mod(BigInteger.valueOf(97)).intValue();
    }

    @Override
    public String toString() {
        return formattato();
    }
}
