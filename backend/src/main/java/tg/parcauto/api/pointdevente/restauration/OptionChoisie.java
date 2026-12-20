package tg.parcauto.api.pointdevente.restauration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.math.BigDecimal;
import java.util.List;

/**
 * Choix d'un groupe d'options (« Bien cuit », « Oeuf » a 200 F). Sur une ligne de
 * commande il est fige avec son groupe et son prix ; dans le groupe, {@code groupeId} est nul.
 */
public record OptionChoisie(Long groupeId, String libelle, BigDecimal prix) {

    boolean memeChoix(Long groupe, String nom) {
        return groupe.equals(groupeId) && libelle.equalsIgnoreCase(nom);
    }

    /** « + Oeuf » pour un supplement payant, « Bien cuit » sinon. */
    String texte() {
        return prix.signum() > 0 && !libelle.startsWith("+") ? "+ " + libelle : libelle;
    }

    /** Liste gardee en JSON dans une colonne texte ; vide : nulle. */
    @Converter
    public static class EnJson implements AttributeConverter<List<OptionChoisie>, String> {

        private static final ObjectMapper JSON = new ObjectMapper();

        @Override
        public String convertToDatabaseColumn(List<OptionChoisie> options) {
            if (options == null || options.isEmpty()) {
                return null;
            }
            try {
                return JSON.writeValueAsString(options);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Options illisibles", e);
            }
        }

        @Override
        public List<OptionChoisie> convertToEntityAttribute(String json) {
            if (json == null || json.isBlank()) {
                return List.of();
            }
            try {
                return JSON.readValue(json, new TypeReference<>() {
                });
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Options illisibles", e);
            }
        }
    }
}
