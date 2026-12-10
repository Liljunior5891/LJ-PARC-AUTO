package tg.parcauto.api.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.AnnotatedElement;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RestController;

/**
 * Les expressions de droits ne contiennent que de l'ASCII : une passe d'accents a deja change
 * {@code @droitsAgence.a(...)} en {@code .à(...)}, qui compile mais echoue (500) a l'appel.
 */
class PreAuthorizeAsciiTest {

    @Test
    void expressionsEnAscii() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<String> fautives = new ArrayList<>();
        for (var bean : scanner.findCandidateComponents("tg.parcauto.api")) {
            Class<?> classe = ClassUtils.forName(bean.getBeanClassName(), getClass().getClassLoader());
            Stream.concat(Stream.of((AnnotatedElement) classe), Stream.of(classe.getDeclaredMethods()))
                    .map(e -> e.getAnnotation(PreAuthorize.class))
                    .filter(a -> a != null && !a.value().chars().allMatch(c -> c < 128))
                    .forEach(a -> fautives.add(classe.getSimpleName() + " : " + a.value()));
        }
        assertThat(fautives).isEmpty();
    }
}
