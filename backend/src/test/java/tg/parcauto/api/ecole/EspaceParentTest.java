package tg.parcauto.api.ecole;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.LimiteurRequetes;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.ClasseRepository;
import tg.parcauto.api.examen.structure.EtablissementRepository;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Un parent n'entre qu'avec son mot de passe et ne voit que ses enfants. */
class EspaceParentTest {

    private final ParentEleveRepository parents = mock(ParentEleveRepository.class);
    private final SessionParentRepository sessions = mock(SessionParentRepository.class);
    private final EleveRepository eleves = mock(EleveRepository.class);
    private final BCryptPasswordEncoder encodeur = new BCryptPasswordEncoder(4);
    private final EnfantsParentService enfants = new EnfantsParentService(parents, eleves,
            mock(ClasseRepository.class), mock(EtablissementRepository.class));
    private final ConnexionParentService connexions = new ConnexionParentService(parents, sessions, encodeur,
            new LimiteurRequetes(), null, enfants);
    private final ParentEleve parent = new ParentEleve();

    @BeforeEach
    void preparer() {
        ContexteEntreprise.definir(1L);
        ReflectionTestUtils.setField(parent, "id", 5L);
        parent.setTelephone("90000001");
        parent.setMotDePasseHash(encodeur.encode("ancien-1"));
        when(parents.findByTelephone("90000001")).thenReturn(Optional.of(parent));
        when(parents.findById(5L)).thenReturn(Optional.of(parent));
        List<Eleve> tous = List.of(eleve(10L, "+228 90 00 00 01", true), eleve(11L, "90000002", true), eleve(12L, "90000001", false));
        when(eleves.findAll()).thenReturn(tous);
        tous.forEach(e -> when(eleves.findById(e.getId())).thenReturn(Optional.of(e)));
    }

    @AfterEach
    void nettoyer() {
        ContexteEntreprise.effacer();
    }

    @Test
    void laConnexionOuvreUneSessionEtNeMontreQueSesEnfantsActifs() {
        var o = connexions.connecter(new ConnexionParentService.Connexion("+228 90 00 00 01", "ancien-1"), "a");

        assertThat(o.jeton()).hasSize(64);
        assertThat(o.parent().enfants()).extracting(EnfantsParentService.Enfant::id).containsExactly(10L);
        verify(sessions).save(any());
    }

    @Test
    void unMauvaisMotDePasseOuUnCompteFermeNOuvrePasDeSession() {
        assertThatThrownBy(() -> connexions.connecter(new ConnexionParentService.Connexion("90000001", "faux"), "a"))
                .isInstanceOf(BusinessException.class);
        parent.setActif(false);
        assertThatThrownBy(() -> connexions.connecter(new ConnexionParentService.Connexion("90000001", "ancien-1"), "a"))
                .isInstanceOf(BusinessException.class);
        verify(sessions, never()).save(any());
    }

    @Test
    void lesEssaisRepetesSontBloquesMemeAvecLeBonMotDePasse() {
        for (int i = 0; i < 8; i++) {
            assertThatThrownBy(() -> connexions.connecter(new ConnexionParentService.Connexion("90000001", "faux"), "a"));
        }
        assertThatThrownBy(() -> connexions.connecter(new ConnexionParentService.Connexion("90000001", "ancien-1"), "a"))
                .hasMessageContaining("Trop d'essais");
    }

    @Test
    void changerLeMotDePasseFermeLesAutresSessions() {
        SessionParent courante = session(1L);
        SessionParent autre = session(2L);
        when(sessions.findByParentId(5L)).thenReturn(List.of(courante, autre));

        connexions.changerMotDePasse(5L, 1L, new ConnexionParentService.ChangementMotDePasse("ancien-1", "nouveau-1"));

        assertThat(encodeur.matches("nouveau-1", parent.getMotDePasseHash())).isTrue();
        verify(sessions).delete(autre);
        verify(sessions, never()).delete(courante);
    }

    @Test
    void lEnfantDUnAutreParentEstIntrouvable() {
        assertThat(enfants.enfant(5L, 10L).getId()).isEqualTo(10L);
        assertThatThrownBy(() -> enfants.enfant(5L, 11L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> enfants.enfant(5L, 12L)).isInstanceOf(ResourceNotFoundException.class);
    }

    private static Eleve eleve(Long id, String telephone, boolean actif) {
        Eleve e = new Eleve();
        ReflectionTestUtils.setField(e, "id", id);
        e.setNom("NOM");
        e.setTelephoneParent(telephone);
        e.setActif(actif);
        return e;
    }

    private static SessionParent session(Long id) {
        SessionParent s = new SessionParent();
        ReflectionTestUtils.setField(s, "id", id);
        return s;
    }
}
