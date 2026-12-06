package com.example.minibank.controller;

import com.example.minibank.controller.api.ProdottoApi;
import com.example.minibank.controller.model.ProdottoRequest;
import com.example.minibank.controller.model.ProdottoResponse;
import com.example.minibank.domain.TipoProdotto;
import com.example.minibank.service.ProdottoService;
import com.example.minibank.service.dto.ProdottoDto;
import com.example.minibank.service.mapper.ProdottoMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class ProdottoController implements ProdottoApi {

    private final ProdottoService prodottoService;
    private final ProdottoMapper prodottoMapper;

    @Override
    public List<ProdottoResponse> catalogo(TipoProdotto tipo, BigDecimal canoneMassimo) {
        List<ProdottoDto> prodotti = canoneMassimo != null
                ? prodottoService.conCanoneFinoA(canoneMassimo)
                : prodottoService.catalogo(tipo);
        return prodotti.stream().map(prodottoMapper::toResponse).toList();
    }

    @Override
    public List<ProdottoResponse> carte(String circuito) {
        return prodottoService.carteDelCircuito(circuito).stream().map(prodottoMapper::toResponse).toList();
    }

    @Override
    public ProdottoResponse trova(String codice) {
        return prodottoMapper.toResponse(prodottoService.trova(codice));
    }

    @Override
    public ResponseEntity<ProdottoResponse> crea(ProdottoRequest request) {
        ProdottoDto creato = prodottoService.crea(prodottoMapper.toDto(request));
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{codice}").buildAndExpand(creato.codice()).toUri();
        return ResponseEntity.created(location).body(prodottoMapper.toResponse(creato));
    }

    @Override
    public ResponseEntity<Void> disattiva(String codice) {
        prodottoService.disattiva(codice);
        return ResponseEntity.noContent().build();
    }
}
