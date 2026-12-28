package tg.parcauto.api.examen.importation;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.notification.NotificationService;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.QuestionExamenService;
import tg.parcauto.api.examen.epreuve.TypeQuestion;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.personne.PersonnesExamenService;
import tg.parcauto.api.examen.structure.AnneeScolaire;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.ClasseRepository;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.pointdevente.rapport.LecteurTableau;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Import Excel (ou CSV) des eleves d'un etablissement et des questions d'un examen.
 * Tout le fichier est verifie d'abord : a la moindre erreur, rien n'est cree et
 * chaque ligne fautive est signalee.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ImportExamenService {

    private static final JsonNodeFactory F = JsonNodeFactory.instance;
    private static final String[] LETTRES = {"a", "b", "c", "d", "e", "f"};

    private final PersonnesExamenService personnes;
    private final QuestionExamenService questionsExamen;
    private final StructureService structure;
    private final ClasseRepository classes;
    private final tg.parcauto.api.examen.structure.AnneeScolaireRepository annees;
    private final EleveRepository eleves;
    private final NotificationService notifications;

    @Value("${parcauto.notifications.url-application:http://localhost:4300}")
    private String urlApplication;

    public record ErreurImport(int ligne, String message) {
    }

    public record EleveImporte(int ligne, String matricule, String nom, String classe, String motDePasse,
                               String telephone) {
    }

    public record ResultatEleves(int lues, int creees, String codeEtablissement, List<EleveImporte> eleves,
                                 List<ErreurImport> erreurs, int messages, List<String> classesCreees) {
    }

    public record ResultatQuestions(int lues, int creees, List<ErreurImport> erreurs) {
    }

    // ================================================================ eleves

    public ResultatEleves importerEleves(Long etablissementId, Long classeParDefaut, MultipartFile fichier,
                                         boolean envoyerIdentifiants) {
        Etablissement etab = structure.etablissement(etablissementId);
        List<LecteurTableau.Ligne> lignes = lire(fichier);
        Map<String, Classe> parNom = classesParNom(etablissementId);
        if (classeParDefaut != null && !structure.classe(classeParDefaut).getEtablissementId().equals(etablissementId)) {
            throw new BusinessException("Cette classe appartient a un autre etablissement");
        }
        List<ErreurImport> erreurs = new ArrayList<>();
        List<PersonnesExamenService.EleveRequete> requetes = new ArrayList<>();
        List<Integer> numeros = new ArrayList<>();
        Set<String> matricules = new HashSet<>();
        List<String> classesCreees = new ArrayList<>();
        for (LecteurTableau.Ligne l : lignes) {
            try {
                String nom = l.valeur("nom", "nom_de_famille");
                if (nom == null) {
                    throw new BusinessException("Nom manquant");
                }
                String matricule = l.valeur("matricule", "numero", "n_matricule");
                if (matricule != null) {
                    matricule = matricule.trim().toUpperCase(Locale.ROOT).replaceAll("\\.0$", "");
                    if (!matricule.matches("^[A-Z0-9._-]{1,30}$")) {
                        throw new BusinessException("Matricule « " + matricule + " » : lettres, chiffres, point, tiret");
                    }
                    if (!matricules.add(matricule)) {
                        throw new BusinessException("Matricule " + matricule + " en double dans le fichier");
                    }
                    if (eleves.existsByEtablissementIdAndMatriculeIgnoreCase(etablissementId, matricule)) {
                        throw new BusinessException("Matricule " + matricule + " deja pris dans l'etablissement");
                    }
                }
                Long classeId = classeParDefaut;
                String nomClasse = l.valeur("classe");
                if (nomClasse != null) {
                    Classe c = parNom.get(cle(nomClasse));
                    if (c == null) {
                        // Classe absente : creee dans l'annee en cours (annulee avec le reste si le fichier a des erreurs).
                        AnneeScolaire courante = annees.findFirstByEtablissementIdAndCouranteTrue(etablissementId)
                                .orElseThrow(() -> new BusinessException("Classe « " + nomClasse
                                        + " » inconnue et aucune annee scolaire en cours pour la creer"));
                        // Meme nom deja pris par une classe desactivee de l'annee : on ne la recree pas (nom unique).
                        if (classes.findByEtablissementIdOrderByNomAsc(etablissementId).stream()
                                .anyMatch(x -> !x.isActif() && x.getAnneeId().equals(courante.getId())
                                        && cle(x.getNom()).equals(cle(nomClasse)))) {
                            throw new BusinessException("La classe « " + nomClasse
                                    + " » est desactivee : reactivez-la dans Etablissements");
                        }
                        c = structure.classe(structure.creerClasse(new StructureService.ClasseRequete(etablissementId,
                                courante.getId(), null, borne(nomClasse, 80), null, true)).id());
                        parNom.put(cle(nomClasse), c);
                        classesCreees.add(c.getNom());
                    }
                    classeId = c.getId();
                }
                String email = l.valeur("email", "e_mail", "courriel");
                if (email != null && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
                    throw new BusinessException("E-mail invalide : " + email);
                }
                requetes.add(new PersonnesExamenService.EleveRequete(etablissementId, classeId, matricule,
                        borne(nom, 80), borne(l.valeur("prenom", "prenoms"), 80), sexe(l.valeur("sexe", "genre")),
                        date(l.valeur("date_de_naissance", "date_naissance", "naissance", "ne_le")),
                        telephone(l.valeur("telephone", "tel", "contact")), email,
                        borne(l.valeur("nom_du_parent", "nom_parent", "parent", "tuteur"), 120),
                        telephone(l.valeur("telephone_du_parent", "telephone_parent", "tel_parent", "contact_parent")),
                        oui(l.valeur("tiers_temps", "amenagement")), true));
                numeros.add(l.numero());
            } catch (BusinessException e) {
                erreurs.add(new ErreurImport(l.numero(), e.getMessage()));
            }
        }
        if (!erreurs.isEmpty() || requetes.isEmpty()) {
            if (requetes.isEmpty() && erreurs.isEmpty()) {
                erreurs.add(new ErreurImport(0, "Aucun eleve dans le fichier"));
            }
            // Tout ou rien : les classes creees pendant la lecture sont annulees.
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return new ResultatEleves(lignes.size(), 0, etab.getCodePublic(), List.of(), erreurs, 0, List.of());
        }
        List<EleveImporte> crees = new ArrayList<>();
        int messages = 0;
        String lien = urlApplication.replaceAll("/+$", "") + "/eleve";
        for (int i = 0; i < requetes.size(); i++) {
            PersonnesExamenService.EleveAvecMotDePasse r = personnes.creerEleve(requetes.get(i));
            var v = r.eleve();
            crees.add(new EleveImporte(numeros.get(i), v.matricule(), v.nomComplet(), v.classe(), r.motDePasse(),
                    v.telephone() != null ? v.telephone() : v.telephoneParent()));
            if (envoyerIdentifiants) {
                String texte = etab.getNom() + " : identifiants Nova Examen de " + v.nomComplet()
                        + ". Code etablissement " + etab.getCodePublic() + ", matricule " + v.matricule()
                        + ", mot de passe provisoire " + r.motDePasse() + " (a changer a la premiere connexion). " + lien;
                Set<String> numerosTel = new java.util.LinkedHashSet<>();
                if (v.telephone() != null) {
                    numerosTel.add(v.telephone());
                }
                if (v.telephoneParent() != null) {
                    numerosTel.add(v.telephoneParent());
                }
                for (String n : numerosTel) {
                    if (notifications.whatsapp(etab.getEntrepriseId(), n, texte, "EXAMEN_IDENTIFIANTS") != null) {
                        messages++;
                    }
                }
            }
        }
        return new ResultatEleves(lignes.size(), crees.size(), etab.getCodePublic(), crees, List.of(), messages, classesCreees);
    }

    /** Classes de l'etablissement par nom ; a nom egal, celle de l'annee courante l'emporte. */
    private Map<String, Classe> classesParNom(Long etablissementId) {
        Map<String, Classe> parNom = new java.util.HashMap<>();
        for (Classe c : classes.findByEtablissementIdOrderByNomAsc(etablissementId)) {
            if (!c.isActif()) {
                continue;
            }
            String k = cle(c.getNom());
            Classe deja = parNom.get(k);
            if (deja == null || anneeCourante(c) && !anneeCourante(deja)) {
                parNom.put(k, c);
            }
        }
        return parNom;
    }

    private boolean anneeCourante(Classe c) {
        AnneeScolaire a = structure.annee(c.getAnneeId());
        return a.isCourante();
    }

    // ================================================================ questions

    public ResultatQuestions importerQuestions(Long examenId, MultipartFile fichier, PerimetreExamen.Perimetre pe,
                                               Long utilisateurId) {
        List<LecteurTableau.Ligne> lignes = lire(fichier);
        List<ErreurImport> erreurs = new ArrayList<>();
        List<QuestionExamenService.QuestionRequete> requetes = new ArrayList<>();
        for (LecteurTableau.Ligne l : lignes) {
            try {
                requetes.add(question(l));
            } catch (BusinessException e) {
                erreurs.add(new ErreurImport(l.numero(), e.getMessage()));
            }
        }
        if (!erreurs.isEmpty() || requetes.isEmpty()) {
            if (requetes.isEmpty() && erreurs.isEmpty()) {
                erreurs.add(new ErreurImport(0, "Aucune question dans le fichier"));
            }
            return new ResultatQuestions(lignes.size(), 0, erreurs);
        }
        for (QuestionExamenService.QuestionRequete r : requetes) {
            questionsExamen.ajouterQuestion(examenId, r, pe, utilisateurId);
        }
        return new ResultatQuestions(lignes.size(), requetes.size(), List.of());
    }

    private static QuestionExamenService.QuestionRequete question(LecteurTableau.Ligne l) {
        String enonce = l.valeur("enonce", "question", "intitule");
        if (enonce == null) {
            throw new BusinessException("Enonce manquant");
        }
        String bonnes = l.valeur("bonne_reponse", "bonnes_reponses", "bonne", "reponse", "corrige");
        List<String> choixTextes = new ArrayList<>();
        for (String lettre : LETTRES) {
            String c = l.valeur("choix_" + lettre, "reponse_" + lettre, lettre);
            if (c != null) {
                choixTextes.add(c);
            }
        }
        TypeQuestion type = type(l.valeur("type"), bonnes, choixTextes);
        ObjectNode d = F.objectNode();
        switch (type) {
            case QCM_UNIQUE, QCM_MULTIPLE -> {
                ArrayNode choix = F.arrayNode();
                for (int i = 0; i < choixTextes.size(); i++) {
                    choix.add(F.objectNode().put("id", LETTRES[i]).put("texte", choixTextes.get(i)));
                }
                ArrayNode b = F.arrayNode();
                if (bonnes == null) {
                    throw new BusinessException("Indiquez la bonne reponse (lettre A a F)");
                }
                for (String x : bonnes.toLowerCase(Locale.ROOT).split("[,;/ +]+")) {
                    if (!x.isBlank()) {
                        b.add(x.trim());
                    }
                }
                d.set("choix", choix);
                d.set("bonnes", b);
                d.put("partiel", oui(l.valeur("partiel", "points_partiels")));
            }
            case VRAI_FAUX -> {
                if (bonnes == null) {
                    throw new BusinessException("Indiquez Vrai ou Faux dans la bonne reponse");
                }
                String v = LecteurTableau.normaliser(bonnes);
                if (!Set.of("vrai", "v", "true", "oui", "1", "faux", "f", "false", "non", "0").contains(v)) {
                    throw new BusinessException("Bonne reponse : Vrai ou Faux");
                }
                d.put("bonne", Set.of("vrai", "v", "true", "oui", "1").contains(v));
            }
            case REPONSE_COURTE -> {
                String acceptees = l.valeur("reponses_acceptees", "acceptees");
                ArrayNode a = F.arrayNode();
                for (String x : (acceptees != null ? acceptees : bonnes == null ? "" : bonnes).split("[|;]")) {
                    if (!x.isBlank()) {
                        a.add(x.trim());
                    }
                }
                d.set("acceptees", a);
            }
            case NUMERIQUE -> {
                String valeur = l.valeur("valeur", "valeur_attendue");
                if (valeur == null) {
                    valeur = bonnes;
                }
                try {
                    d.put("valeur", new BigDecimal(valeur == null ? "" : valeur.replace(',', '.').replace(" ", "")));
                    String tol = l.valeur("tolerance");
                    d.put("tolerance", tol == null ? BigDecimal.ZERO : new BigDecimal(tol.replace(',', '.')));
                } catch (NumberFormatException e) {
                    throw new BusinessException("Valeur ou tolerance non numerique");
                }
                String unite = l.valeur("unite");
                if (unite != null) {
                    d.put("unite", unite);
                }
            }
            case REDACTION -> {
                String mots = l.valeur("mots_max", "nombre_de_mots");
                if (mots != null) {
                    d.put("motsMax", entier(mots, "Nombre de mots"));
                }
            }
            default -> throw new BusinessException("Type non pris en charge par l'import : " + type);
        }
        // Les memes controles que la saisie a l'ecran.
        ContenuQuestion.valider(type, d);
        String pts = l.valeur("points", "bareme", "note");
        BigDecimal points;
        try {
            points = pts == null ? BigDecimal.ONE : new BigDecimal(pts.replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new BusinessException("Points non numeriques : " + pts);
        }
        if (points.signum() < 0) {
            throw new BusinessException("Les points ne peuvent pas etre negatifs");
        }
        String duree = l.valeur("duree_secondes", "duree", "temps");
        Integer secondes = duree == null ? null : entier(duree, "Duree");
        if (secondes != null && (secondes < 5 || secondes > 7200)) {
            throw new BusinessException("Duree de la question : de 5 a 7200 secondes");
        }
        return new QuestionExamenService.QuestionRequete(type, borne(enonce, 20_000), points, secondes, d,
                borne(l.valeur("explication", "commentaire"), 10_000));
    }

    private static TypeQuestion type(String saisi, String bonnes, List<String> choix) {
        String t = saisi == null ? "" : LecteurTableau.normaliser(saisi);
        boolean plusieurs = bonnes != null && bonnes.trim().split("[,;/ +]+").length > 1;
        return switch (t) {
            case "qcm", "qcm_unique", "choix_unique", "choix" -> plusieurs ? TypeQuestion.QCM_MULTIPLE : TypeQuestion.QCM_UNIQUE;
            case "qcm_multiple", "choix_multiple", "qcm_multiples" -> TypeQuestion.QCM_MULTIPLE;
            case "vrai_faux", "vf", "vrai_ou_faux" -> TypeQuestion.VRAI_FAUX;
            case "reponse_courte", "courte", "texte_court" -> TypeQuestion.REPONSE_COURTE;
            case "numerique", "nombre", "calcul" -> TypeQuestion.NUMERIQUE;
            case "redaction", "texte_libre", "dissertation", "libre" -> TypeQuestion.REDACTION;
            case "" -> choix.size() >= 2 ? (plusieurs ? TypeQuestion.QCM_MULTIPLE : TypeQuestion.QCM_UNIQUE)
                    : TypeQuestion.REDACTION;
            default -> throw new BusinessException("Type inconnu « " + saisi
                    + " » : QCM, QCM multiple, Vrai/Faux, Courte, Numerique ou Redaction");
        };
    }

    // ================================================================ modeles

    public byte[] modeleEleves() {
        return modele("Eleves", new String[]{"Matricule", "Nom", "Prenom", "Sexe", "Date de naissance", "Classe",
                        "Telephone", "Email", "Nom du parent", "Telephone du parent", "Tiers temps"},
                List.of(new String[]{"", "AGBEKO", "Yawa", "F", "12/03/2010", "3e A", "90000001", "", "Kossi Agbeko", "90000002", "non"},
                        new String[]{"E2600123", "DOE", "Komi", "M", "2009-11-25", "3e A", "", "", "", "91000003", "oui"}),
                "Matricule vide = tire au hasard. Classe : nom de la classe ; creee dans l'annee en cours si elle n'existe pas (vide = classe choisie a l'import).");
    }

    public byte[] modeleQuestions() {
        return modele("Questions", new String[]{"Type", "Enonce", "Points", "Choix A", "Choix B", "Choix C", "Choix D",
                        "Bonne reponse", "Tolerance", "Unite", "Explication", "Duree secondes"},
                List.of(new String[]{"QCM", "Quelle est la capitale du Togo ?", "1", "Lome", "Kara", "Sokode", "Atakpame", "A", "", "", "Lome est la capitale.", ""},
                        new String[]{"QCM multiple", "Quels nombres sont pairs ?", "2", "2", "3", "4", "", "A,C", "", "", "", ""},
                        new String[]{"Vrai/Faux", "La Terre tourne autour du Soleil.", "1", "", "", "", "", "Vrai", "", "", "", "30"},
                        new String[]{"Courte", "Symbole chimique de l'eau ?", "1", "", "", "", "", "H2O|H₂O", "", "", "", ""},
                        new String[]{"Numerique", "Combien font 7 x 8 ?", "1", "", "", "", "", "56", "0", "", "", ""},
                        new String[]{"Redaction", "Expliquez le cycle de l'eau.", "5", "", "", "", "", "", "", "", "", ""}),
                "Types : QCM, QCM multiple, Vrai/Faux, Courte (reponses acceptees separees par |), Numerique, Redaction.");
    }

    private static byte[] modele(String nom, String[] entetes, List<String[]> exemples, String aide) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        try {
            Workbook classeur = new Workbook(sortie, "Nova", "1.0");
            Worksheet f = classeur.newWorksheet(nom);
            f.value(0, 0, aide);
            f.style(0, 0).italic().set();
            for (int c = 0; c < entetes.length; c++) {
                f.value(1, c, entetes[c]);
                f.style(1, c).bold().fillColor("E6EEF7").borderStyle("thin").set();
                f.width(c, Math.max(14, entetes[c].length() + 4));
            }
            for (int r = 0; r < exemples.size(); r++) {
                for (int c = 0; c < exemples.get(r).length; c++) {
                    f.value(r + 2, c, exemples.get(r)[c]);
                }
            }
            classeur.finish();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return sortie.toByteArray();
    }

    // ================================================================ outils

    private static List<LecteurTableau.Ligne> lire(MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty()) {
            throw new BusinessException("Choisissez un fichier .xlsx ou .csv");
        }
        if (fichier.getSize() > 5_000_000) {
            throw new BusinessException("Fichier trop lourd (5 Mo au plus)");
        }
        try {
            return LecteurTableau.lire(fichier.getOriginalFilename(), fichier.getInputStream());
        } catch (IOException e) {
            throw new BusinessException("Fichier illisible");
        }
    }

    private static String cle(String nom) {
        return LecteurTableau.normaliser(nom);
    }

    private static String borne(String s, int max) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static String sexe(String s) {
        if (s == null) {
            return null;
        }
        String v = LecteurTableau.normaliser(s);
        if (v.startsWith("f")) {
            return "F";
        }
        if (v.startsWith("m") || v.startsWith("g") || v.equals("h")) {
            return "M";
        }
        throw new BusinessException("Sexe : F ou M");
    }

    private static final List<DateTimeFormatter> FORMATS = List.of(DateTimeFormatter.ofPattern("d/M/yyyy"),
            DateTimeFormatter.ofPattern("d-M-yyyy"), DateTimeFormatter.ofPattern("d.M.yyyy"), DateTimeFormatter.ISO_LOCAL_DATE);

    static LocalDate date(String s) {
        if (s == null) {
            return null;
        }
        String v = s.trim();
        // Excel peut rendre une date en numero de serie (jours depuis le 30/12/1899).
        if (v.matches("^\\d{4,5}(\\.\\d+)?$")) {
            return LocalDate.of(1899, 12, 30).plusDays((long) Double.parseDouble(v));
        }
        if (v.length() > 10 && v.charAt(10) == 'T') {
            v = v.substring(0, 10);
        }
        for (DateTimeFormatter f : FORMATS) {
            try {
                return LocalDate.parse(v, f);
            } catch (DateTimeParseException ignore) {
                // format suivant
            }
        }
        throw new BusinessException("Date de naissance illisible : " + s + " (jj/mm/aaaa)");
    }

    private static String telephone(String s) {
        if (s == null) {
            return null;
        }
        String v = s.trim().replaceAll("\\.0$", "");
        return v.length() > 30 ? v.substring(0, 30) : v;
    }

    private static boolean oui(String s) {
        return s != null && Set.of("oui", "o", "x", "1", "true", "vrai", "yes").contains(LecteurTableau.normaliser(s));
    }

    private static int entier(String s, String quoi) {
        try {
            return (int) Double.parseDouble(s.replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new BusinessException(quoi + " : nombre entier attendu");
        }
    }
}
