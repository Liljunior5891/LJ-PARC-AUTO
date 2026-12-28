package tg.parcauto.api.ecole;

import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.common.notification.NotificationService;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.EtablissementRepository;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Comptes de l'espace parent, cote ecole : un compte par numero de telephone, celui saisi
 * sur la fiche des enfants. L'ecole l'ouvre (mot de passe envoye par WhatsApp) ou le ferme.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CompteParentService {

    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    private final ParentEleveRepository parents;
    private final SessionParentRepository sessions;
    private final EleveRepository eleves;
    private final EtablissementRepository etablissements;
    private final NotificationService notifications;
    private final PasswordEncoder encodeur;
    private final SecureRandom hasard = new SecureRandom();
    private final EnfantsParentService enfantsParent;

    public record CompteParent(String telephone, String nom, List<String> enfants, boolean compte, boolean actif,
                               boolean motDePasseAChanger) {
    }

    public record Acces(String telephone, String motDePasse, String codeEtablissement, boolean envoyeWhatsApp) {
    }

    /** Parents connus : les telephones des fiches eleves, avec ou sans compte ouvert. */
    @Transactional(readOnly = true)
    public List<CompteParent> comptes() {
        Map<String, List<Eleve>> parTel = new LinkedHashMap<>();
        eleves.findAll().stream().filter(Eleve::isActif)
                .forEach(e -> {
                    String t = ParentEleve.normaliser(e.getTelephoneParent());
                    if (t != null) {
                        parTel.computeIfAbsent(t, k -> new ArrayList<>()).add(e);
                    }
                });
        Map<String, ParentEleve> ouverts = parents.findAll().stream().collect(Collectors.toMap(ParentEleve::getTelephone, p -> p));
        return parTel.entrySet().stream().map(x -> {
            ParentEleve p = ouverts.get(x.getKey());
            String nom = p != null && p.getNom() != null ? p.getNom()
                    : x.getValue().stream().map(Eleve::getNomParent).filter(Objects::nonNull).findFirst().orElse(null);
            return new CompteParent(x.getKey(), nom, x.getValue().stream().map(Eleve::nomComplet).sorted().toList(), p != null,
                    p != null && p.isActif(), p != null && p.isMotDePasseAChanger());
        }).sorted(Comparator.comparing(CompteParent::nom, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))).toList();
    }

    /** Ouvre le compte ou lui donne un nouveau mot de passe, envoye par WhatsApp au parent. */
    public Acces ouvrir(String telephone) {
        String t = ParentEleve.normaliser(telephone);
        List<Eleve> enfants = enfantsParent.enfantsDe(t);
        if (enfants.isEmpty()) {
            throw new BusinessException("Aucun eleve n'a ce numero de parent sur sa fiche");
        }
        ParentEleve p = parents.findByTelephone(t).orElseGet(ParentEleve::new);
        String mdp = motDePasse();
        p.setTelephone(t);
        if (p.getNom() == null) {
            p.setNom(enfants.stream().map(Eleve::getNomParent).filter(Objects::nonNull).findFirst().orElse(null));
        }
        p.setMotDePasseHash(encodeur.encode(mdp));
        p.setMotDePasseAChanger(true);
        p.setActif(true);
        p = parents.save(p);
        // Les sessions ouvertes avec l'ancien mot de passe sont fermees.
        sessions.findByParentId(p.getId()).forEach(sessions::delete);
        Etablissement etab = etablissements.findById(enfants.get(0).getEtablissementId()).orElseThrow();
        notifications.whatsapp(ContexteEntreprise.exiger(), t, "Espace parent de " + etab.getNom() + " : code etablissement "
                + etab.getCodePublic() + ", telephone " + t + ", mot de passe " + mdp + ". Changez-le a la premiere connexion.", "ECOLE_PARENT");
        return new Acces(t, mdp, etab.getCodePublic(), true);
    }

    public void desactiver(String telephone) {
        ParentEleve p = parents.findByTelephone(ParentEleve.normaliser(telephone)).orElseThrow(() -> new ResourceNotFoundException("Compte introuvable"));
        p.setActif(false);
        sessions.findByParentId(p.getId()).forEach(sessions::delete);
    }

    private String motDePasse() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            b.append(ALPHABET.charAt(hasard.nextInt(ALPHABET.length())));
        }
        return b.toString();
    }
}
