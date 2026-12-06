package com.example.minibank.controller;

import com.example.minibank.controller.api.ContoApi;
import com.example.minibank.controller.model.AperturaContoRequest;
import com.example.minibank.controller.model.ContoResponse;
import com.example.minibank.controller.model.MovimentoResponse;
import com.example.minibank.controller.model.VersamentoRequest;
import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.service.ContoService;
import com.example.minibank.service.dto.ContoDto;
import com.example.minibank.service.mapper.ContoMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.Set;

/**
 * API dei conti. Il controller converte i dati "grezzi" della request (stringhe, BigDecimal)
 * nei value object del dominio ({@link Iban}, {@link Importo}): il service lavora solo con dati validi.
 * <p>
 * Lezione 14: {@code @PreAuthorize} viene valutato <b>prima</b> del metodo. {@code #iban} è il parametro del metodo,
 * {@code @autorizzazioni} il bean {@code Autorizzazioni}: un cliente vede solo i propri conti.
 */
@RestController
@RequiredArgsConstructor
public class ContoController implements ContoApi {

    /** Campi per cui il client può ordinare (?sort=...): tutto il resto è rifiutato con 400. */
    private static final Set<String> ORDINAMENTI_CONTI = Set.of("iban", "saldo");
    private static final Set<String> ORDINAMENTI_MOVIMENTI = Set.of("dataOra", "importo");

    private final ContoService contoService;
    private final ContoMapper contoMapper;

    @Override
    public ResponseEntity<ContoResponse> apri(Long clienteId, AperturaContoRequest request) {
        Importo deposito = request == null || request.depositoIniziale() == null
                ? Importo.ZERO
                : new Importo(request.depositoIniziale());
        ContoDto conto = contoService.apriConto(clienteId, deposito);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/conti/{iban}")
                .buildAndExpand(conto.iban().valore())
                .toUri();
        return ResponseEntity.created(location).body(contoMapper.toResponse(conto));
    }

    @Override
    public List<ContoResponse> contiDelCliente(Long clienteId) {
        return contoService.contiDelCliente(clienteId).stream().map(contoMapper::toResponse).toList();
    }

    @Override
    public PagedModel<ContoResponse> elenco(Pageable pageable) {
        Ordinamento.verifica(pageable, ORDINAMENTI_CONTI);
        return new PagedModel<>(contoService.elenco(pageable).map(contoMapper::toResponse));
    }

    @Override
    @PreAuthorize("@autorizzazioni.puoAccedereAlConto(#iban, authentication)")
    public ContoResponse trova(String iban) {
        return contoMapper.toResponse(contoService.trova(Iban.di(iban)));
    }

    @Override
    public ResponseEntity<MovimentoResponse> versa(String iban, VersamentoRequest request) {
        MovimentoResponse movimento = contoMapper.toResponse(
                contoService.versa(Iban.di(iban), new Importo(request.importo()), request.causale()));
        return ResponseEntity.status(201).body(movimento);
    }

    @Override
    @PreAuthorize("@autorizzazioni.puoAccedereAlConto(#iban, authentication)")
    public PagedModel<MovimentoResponse> movimenti(String iban, Pageable pageable) {
        Ordinamento.verifica(pageable, ORDINAMENTI_MOVIMENTI);
        return new PagedModel<>(contoService.movimenti(Iban.di(iban), pageable).map(contoMapper::toResponse));
    }
}
