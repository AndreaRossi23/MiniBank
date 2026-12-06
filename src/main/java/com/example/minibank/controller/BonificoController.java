package com.example.minibank.controller;

import com.example.minibank.controller.api.BonificoApi;
import com.example.minibank.controller.model.BonificoRequest;
import com.example.minibank.controller.model.BonificoResponse;
import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.service.BonificoService;
import com.example.minibank.service.dto.EsitoBonifico;
import com.example.minibank.service.mapper.ContoMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class BonificoController implements BonificoApi {

    private final BonificoService bonificoService;
    private final ContoMapper contoMapper;

    @Override
    public ResponseEntity<BonificoResponse> esegui(BonificoRequest request) {
        EsitoBonifico esito = bonificoService.esegui(
                Iban.di(request.ibanOrdinante()),
                Iban.di(request.ibanBeneficiario()),
                new Importo(request.importo()),
                request.causale());
        return ResponseEntity.status(HttpStatus.CREATED).body(contoMapper.toResponse(esito));
    }
}
