package tg.parcauto.api.gps.alerte;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HorairesDeServiceTest {

    @Test
    void plageDeJour() {
        assertThat(SurveillanceGpsService.dansLesHoraires(5, 5, 21)).isTrue();
        assertThat(SurveillanceGpsService.dansLesHoraires(20, 5, 21)).isTrue();
        assertThat(SurveillanceGpsService.dansLesHoraires(21, 5, 21)).isFalse();
        assertThat(SurveillanceGpsService.dansLesHoraires(4, 5, 21)).isFalse();
    }

    @Test
    void serviceDeNuitPassantMinuit() {
        assertThat(SurveillanceGpsService.dansLesHoraires(18, 18, 6)).isTrue();
        assertThat(SurveillanceGpsService.dansLesHoraires(23, 18, 6)).isTrue();
        assertThat(SurveillanceGpsService.dansLesHoraires(0, 18, 6)).isTrue();
        assertThat(SurveillanceGpsService.dansLesHoraires(5, 18, 6)).isTrue();
        assertThat(SurveillanceGpsService.dansLesHoraires(6, 18, 6)).isFalse();
        assertThat(SurveillanceGpsService.dansLesHoraires(12, 18, 6)).isFalse();
    }
}
