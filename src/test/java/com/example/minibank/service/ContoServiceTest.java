package com.example.minibank.service;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.domain.TipoMovimento;
import com.example.minibank.exception.ErrorCode;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.ContoRepository;
import com.example.minibank.repository.MovimentoRepository;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.repository.model.ContoEntity;
import com.example.minibank.repository.model.ContoRiepilogo;
import com.example.minibank.service.dto.ContoDto;
import com.example.minibank.service.dto.MovimentoDto;
import com.example.minibank.service.mapper.ContoMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContoServiceTest {

    private static final Iban IBAN = Iban.italiano('X', "99999", "01600", "000000000001");

    @Mock
    private ContoRepository contoRepository;

    @Mock
    private MovimentoRepository movimentoRepository;

    @Mock
    private ClienteRepository clienteRepository;

    @Mock
    private GeneratoreIban generatoreIban;

    private ContoService contoService;
    private ClienteEntity mario;

    @BeforeEach
    void setUp() {
        contoService = new ContoService(contoRepository, movimentoRepository, clienteRepository,
                generatoreIban, Mappers.getMapper(ContoMapper.class));
        mario = new ClienteEntity();
        mario.setId(1L);
        mario.setNome("Mario");
        mario.setCognome("Rossi");
    }

    @Test
    void apreUnContoConDepositoIniziale() {
        when(clienteRepository.findById(1L)).thenReturn(Optional.of(mario));
        when(generatoreIban.nuovoIban()).thenReturn(IBAN);
        when(contoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(movimentoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ContoDto conto = contoService.apriConto(1L, Importo.di("1000"));

        assertThat(conto.iban()).isEqualTo(IBAN);
        assertThat(conto.saldo()).isEqualTo(Importo.di("1000"));
        assertThat(conto.intestatario()).isEqualTo("Mario Rossi");
        verify(movimentoRepository).save(any());
    }

    @Test
    void senzaDepositoNonCreaMovimenti() {
        when(clienteRepository.findById(1L)).thenReturn(Optional.of(mario));
        when(generatoreIban.nuovoIban()).thenReturn(IBAN);
        when(contoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(contoService.apriConto(1L, Importo.ZERO).saldo()).isEqualTo(Importo.ZERO);
        verify(movimentoRepository, never()).save(any());
    }

    @Test
    void seLIbanEGiaUsatoNeGeneraUnAltro() {
        Iban altro = Iban.italiano('X', "99999", "01600", "000000000002");
        when(clienteRepository.findById(1L)).thenReturn(Optional.of(mario));
        when(generatoreIban.nuovoIban()).thenReturn(IBAN, altro);
        when(contoRepository.existsByIban(IBAN)).thenReturn(true);
        when(contoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(contoService.apriConto(1L, Importo.ZERO).iban()).isEqualTo(altro);
    }

    @Test
    void clienteInesistente() {
        when(clienteRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> contoService.apriConto(9L, Importo.ZERO))
                .extracting("errorCode").isEqualTo(ErrorCode.CLIENTE_NON_TROVATO);
    }

    @Test
    void contiDelCliente() {
        when(clienteRepository.existsById(1L)).thenReturn(true);
        when(contoRepository.findByClienteIdOrderByDataAperturaAsc(1L))
                .thenReturn(List.of(new ContoEntity(IBAN, mario)));

        assertThat(contoService.contiDelCliente(1L)).hasSize(1);
    }

    @Test
    void contiDiUnClienteInesistente() {
        when(clienteRepository.existsById(9L)).thenReturn(false);

        assertThatThrownBy(() -> contoService.contiDelCliente(9L))
                .extracting("errorCode").isEqualTo(ErrorCode.CLIENTE_NON_TROVATO);
    }

    @Test
    void versamentoAccreditaIlConto() {
        ContoEntity conto = new ContoEntity(IBAN, mario);
        when(contoRepository.findByIban(IBAN)).thenReturn(Optional.of(conto));
        when(movimentoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        MovimentoDto movimento = contoService.versa(IBAN, Importo.di("50"), "Contanti");

        assertThat(movimento.tipo()).isEqualTo(TipoMovimento.ACCREDITO);
        assertThat(conto.getSaldo()).isEqualTo(Importo.di("50"));
    }

    @Test
    void trovaContoInesistente() {
        when(contoRepository.findByIban(IBAN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> contoService.trova(IBAN))
                .extracting("errorCode").isEqualTo(ErrorCode.CONTO_NON_TROVATO);
    }

    @Test
    void movimentiDiUnContoInesistenteDa404InveceDiUnaPaginaVuota() {
        when(contoRepository.existsByIban(IBAN)).thenReturn(false);

        assertThatThrownBy(() -> contoService.movimenti(IBAN, PageRequest.of(0, 20)))
                .extracting("errorCode").isEqualTo(ErrorCode.CONTO_NON_TROVATO);
    }

    @Test
    void elencoUsaLaProjection() {
        Page<ContoRiepilogo> pagina = new PageImpl<>(List.of(new ContoRiepilogo(IBAN, Importo.di("10"), 1L, "Mario Rossi")));
        when(contoRepository.riepilogo(any())).thenReturn(pagina);

        assertThat(contoService.elenco(PageRequest.of(0, 20)).getContent())
                .extracting(ContoDto::intestatario).containsExactly("Mario Rossi");
    }
}
