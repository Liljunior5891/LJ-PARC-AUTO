package tg.parcauto.api.common.notification;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotificationServiceTest {

    @Test
    void lesDestinatairesSontVerifiesEtNormalises() {
        assertThat(NotificationService.normaliser(NotificationService.Canal.EMAIL, " ama@exemple.tg "))
                .isEqualTo("ama@exemple.tg");
        assertThat(NotificationService.normaliser(NotificationService.Canal.EMAIL, "pas-une-adresse")).isNull();
        assertThat(NotificationService.normaliser(NotificationService.Canal.SMS, "90 12 34 56")).isEqualTo("+22890123456");
        assertThat(NotificationService.normaliser(NotificationService.Canal.SMS, "+228 90-12-34-56")).isEqualTo("+22890123456");
        assertThat(NotificationService.normaliser(NotificationService.Canal.WHATSAPP, "+33 6 12 34 56 78")).isEqualTo("+33612345678");
        assertThat(NotificationService.normaliser(NotificationService.Canal.SMS, "abc")).isNull();
        assertThat(NotificationService.normaliser(NotificationService.Canal.SMS, null)).isNull();
    }

    @Test
    void lesJournauxNeMontrentPasLeDestinataireEnEntier() {
        assertThat(NotificationService.masquer("ama@exemple.tg")).isEqualTo("a***@exemple.tg");
        assertThat(NotificationService.masquer("+22890123456")).isEqualTo("+228***56");
    }

    @Test
    void lEntrepriseDeDemonstrationNEnvoieRien() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        WhatsAppWaha whatsApp = mock(WhatsAppWaha.class);
        when(whatsApp.actif()).thenReturn(true);
        when(jdbc.queryForList(anyString(), eq(1L))).thenReturn(List.of(message(true)));
        when(jdbc.queryForList(anyString(), eq(2L))).thenReturn(List.of(message(false)));
        NotificationService service = new NotificationService(jdbc,
                new StaticListableBeanFactory().getBeanProvider(JavaMailSender.class), whatsApp, "no-reply@nova.local", "Nova");

        service.traiter(1L);
        verify(whatsApp, never()).envoyer(anyString(), anyString());

        service.traiter(2L);
        verify(whatsApp).envoyer("+22890123456", "Bonjour");
    }

    private static Map<String, Object> message(boolean demo) {
        Map<String, Object> m = new HashMap<>();
        m.put("canal", "WHATSAPP");
        m.put("destinataire", "+22890123456");
        m.put("texte", "Bonjour");
        m.put("tentatives", 0);
        m.put("demo", demo);
        return m;
    }
}
