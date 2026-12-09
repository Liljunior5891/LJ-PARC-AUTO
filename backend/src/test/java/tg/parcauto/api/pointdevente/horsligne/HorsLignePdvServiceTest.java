package tg.parcauto.api.pointdevente.horsligne;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import tg.parcauto.api.common.LimiteurRequetes;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.vente.Vente;
import tg.parcauto.api.pointdevente.vente.VenteDto;
import tg.parcauto.api.pointdevente.vente.VenteRepository;
import tg.parcauto.api.pointdevente.vente.VenteService;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Ventes faites sans connexion renvoyees par la caisse : une vente envoyee deux
 * fois (reponse perdue) n'est enregistree qu'une fois, et un conflit de version
 * n'en fait pas un conflit pour le gerant : la vente reste sur l'appareil.
 */
class HorsLignePdvServiceTest {

    private HorsLignePdvService service;
    private VenteService ventes;
    private VenteHorsLignePdvRepository traces;
    private final Map<String, VenteHorsLignePdv> enregistrees = new HashMap<>();

    @BeforeEach
    void preparer() {
        traces = mock(VenteHorsLignePdvRepository.class);
        when(traces.findByCle(anyString())).thenAnswer(i -> Optional.ofNullable(enregistrees.get(i.<String>getArgument(0))));
        when(traces.saveAndFlush(any())).thenAnswer(i -> {
            VenteHorsLignePdv t = i.getArgument(0);
            enregistrees.put(t.getCle(), t);
            return t;
        });
        ventes = mock(VenteService.class);
        VenteRepository ventesEnregistrees = mock(VenteRepository.class);
        when(ventesEnregistrees.findFirstByCleHorsLigne(anyString())).thenReturn(Optional.empty());
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        Validator validateur = mock(Validator.class);
        when(validateur.validate(any())).thenReturn(Set.of());

        service = new HorsLignePdvService(traces, ventes, transactions, new ObjectMapper().findAndRegisterModules(),
                new LimiteurRequetes(), mock(ArticleRepository.class), ventesEnregistrees, validateur);
    }

    @Test
    @DisplayName("Une vente envoyee deux fois n'est encaissee qu'une fois, avec le meme resultat")
    void doubleEnvoiUneSeuleVente() {
        Vente vente = new Vente();
        vente.setId(42L);
        vente.setNumero("COM-2026-0042");
        when(ventes.encaisserHorsLigne(any(), any(), any(), anyBoolean()))
                .thenReturn(new VenteService.VenteRejouee(vente, List.of(), List.of()));

        List<HorsLignePdvService.Resultat> premier = service.synchroniser(List.of(venteHorsLigne()), caissier());
        List<HorsLignePdvService.Resultat> second = service.synchroniser(List.of(venteHorsLigne()), caissier());

        verify(ventes, times(1)).encaisserHorsLigne(any(), any(), any(), anyBoolean());
        assertThat(premier).singleElement().satisfies(r -> {
            assertThat(r.statut()).isEqualTo(VenteHorsLignePdv.Statut.ENREGISTREE);
            assertThat(r.venteId()).isEqualTo(42L);
        });
        assertThat(second).singleElement().satisfies(r -> {
            assertThat(r.statut()).isEqualTo(VenteHorsLignePdv.Statut.ENREGISTREE);
            assertThat(r.numero()).isEqualTo("COM-2026-0042");
        });
    }

    @Test
    @DisplayName("Un conflit de version laisse la vente sur l'appareil, sans conflit pour le gerant")
    void conflitDeVersionReessaye() {
        when(ventes.encaisserHorsLigne(any(), any(), any(), anyBoolean()))
                .thenThrow(new ObjectOptimisticLockingFailureException(tg.parcauto.api.pointdevente.catalogue.Article.class, 1L));

        List<HorsLignePdvService.Resultat> resultats = service.synchroniser(List.of(venteHorsLigne()), caissier());

        assertThat(resultats).isEmpty();
        verify(traces, never()).saveAndFlush(any());
    }

    private static VenteDto.VenteHorsLigne venteHorsLigne() {
        return new VenteDto.VenteHorsLigne("cle-appareil-1", "HL-001", Instant.parse("2026-12-09T10:00:00Z"), 5L,
                List.of(new VenteDto.LigneHorsLigne(1L, null, new BigDecimal("2"), new BigDecimal("1000"), null, null)),
                null, new BigDecimal("2000"), null);
    }

    private static UtilisateurPrincipal caissier() {
        Utilisateur u = new Utilisateur();
        u.setId(9L);
        u.setEmail("caissier@test.tg");
        u.setNom("caissier");
        u.setMotDePasse("x");
        u.setRoles(EnumSet.of(Role.CAISSIER));
        u.setActif(true);
        u.setEntrepriseId(1L);
        return new UtilisateurPrincipal(u, "Boutique Test", true);
    }
}
