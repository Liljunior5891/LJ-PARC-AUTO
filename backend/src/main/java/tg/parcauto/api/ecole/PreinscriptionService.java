package tg.parcauto.api.ecole;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.FichierServi;
import tg.parcauto.api.common.LimiteurRequetes;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.common.notification.NotificationService;
import tg.parcauto.api.examen.structure.AnneeScolaire;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.ClasseRepository;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.parc.document.StockageFichierService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Preinscription en ligne : demande et pieces envoyees par le parent, acceptee ou refusee par l'ecole. */
@Service
@RequiredArgsConstructor
@Transactional
public class PreinscriptionService {

    static final int PIECES_MAX = 5;
    private static final long TAILLE_MAX = 5L * 1024 * 1024;
    private static final String ATTENTE = "ATTENTE";

    private final PreinscriptionRepository demandes;
    private final PiecePreinscriptionRepository pieces;
    private final ClasseRepository classes;
    private final StructureService structure;
    private final ScolariteService scolarite;
    private final ReglagesEcoleService reglages;
    private final NumerotationService numerotation;
    private final NotificationService notifications;
    private final StockageFichierService stockage;
    private final LimiteurRequetes limiteur;

    // ------------------------------------------------------------- page publique

    public record ClasseOuverte(Long id, String nom, String annee) {
    }

    public record Page(String code, String nom, String adresse, String telephone, boolean logo, List<ClasseOuverte> classes) {
    }

    @Transactional(readOnly = true)
    public Page page(Long etablissementId) {
        exigerOuverte();
        Etablissement e = structure.etablissement(etablissementId);
        return new Page(e.getCodePublic(), e.getNom(), e.getAdresse(), e.getTelephone(), e.getLogoBase64() != null, ouvertes(etablissementId));
    }

    private void exigerOuverte() {
        if (!reglages.reglage().isPreinscriptionEnLigne()) {
            throw new ResourceNotFoundException("Cet etablissement ne prend pas de preinscription en ligne");
        }
    }

    /** Classes actives des annees qui ne sont pas terminees. */
    private List<ClasseOuverte> ouvertes(Long etablissementId) {
        LocalDate auj = LocalDate.now(ScolariteService.FUSEAU);
        Map<Long, AnneeScolaire> annees = new HashMap<>();
        return classes.findByEtablissementIdOrderByNomAsc(etablissementId).stream()
                .filter(c -> c.isActif() && c.getAnneeId() != null)
                .filter(c -> !annees.computeIfAbsent(c.getAnneeId(), structure::annee).getFin().isBefore(auj))
                .sorted(Comparator.comparing((Classe c) -> annees.get(c.getAnneeId()).getDebut()).reversed().thenComparing(Classe::getNom))
                .map(c -> new ClasseOuverte(c.getId(), c.getNom(), annees.get(c.getAnneeId()).getLibelle())).toList();
    }

    public record Demande(@NotNull Long classeId, @NotBlank @Size(max = 80) String nom, @NotBlank @Size(max = 80) String prenom,
                          @NotNull @Pattern(regexp = "^[FM]$") String sexe, @NotNull @Past LocalDate dateNaissance,
                          @NotBlank @Size(max = 120) String nomParent, @NotBlank @Size(max = 30) String telephoneParent,
                          @Size(max = 150) String ecoleOrigine, @Size(max = 500) String message) {
    }

    public record Recue(String numero, String etablissement) {
    }

    public Recue deposer(Long etablissementId, Demande d, List<MultipartFile> fichiers, String adresse) {
        exigerOuverte();
        String telephone = ParentService.normaliser(d.telephoneParent());
        if (telephone == null || telephone.length() < 8 || telephone.length() > 15) {
            throw new BusinessException("Numero de telephone invalide");
        }
        String trop = "Trop de demandes : patientez avant de reessayer";
        limiteur.exiger("ecole-preinscription:" + adresse, 20, Duration.ofMinutes(30), trop);
        limiteur.exiger("ecole-preinscription-tel:" + telephone, 5, Duration.ofHours(6), trop);
        ClasseOuverte classe = ouvertes(etablissementId).stream().filter(c -> c.id().equals(d.classeId())).findFirst()
                .orElseThrow(() -> new BusinessException("Cette classe n'est plus ouverte"));
        String nom = d.nom().trim();
        String prenom = d.prenom().trim();
        if (demandes.existsByClasseIdAndTelephoneParentAndNomIgnoreCaseAndPrenomIgnoreCaseAndStatut(d.classeId(), telephone, nom, prenom, ATTENTE)) {
            throw new BusinessException("Cette demande est deja envoyee : l'ecole vous repondra");
        }
        List<MultipartFile> joints = fichiers == null ? List.of() : fichiers.stream().filter(f -> !f.isEmpty()).toList();
        if (joints.size() > PIECES_MAX) {
            throw new BusinessException(PIECES_MAX + " pieces au plus");
        }
        joints.forEach(PreinscriptionService::verifierPiece);

        Preinscription p = new Preinscription();
        p.setEtablissementId(etablissementId);
        p.setClasseId(d.classeId());
        p.setNumero(numerotation.prochainNumero("PRE"));
        p.setNom(nom);
        p.setPrenom(prenom);
        p.setSexe(d.sexe());
        p.setDateNaissance(d.dateNaissance());
        p.setNomParent(d.nomParent().trim());
        p.setTelephoneParent(telephone);
        p.setEcoleOrigine(ScolariteService.vide(d.ecoleOrigine()) ? null : d.ecoleOrigine().trim());
        p.setMessage(ScolariteService.vide(d.message()) ? null : d.message().trim());
        p = demandes.save(p);
        for (MultipartFile f : joints) {
            PiecePreinscription x = new PiecePreinscription();
            x.setPreinscriptionId(p.getId());
            x.setNom(nomPiece(f));
            x.setChemin(stockage.enregistrer(f, "ecole-preinscriptions/" + p.getId(), Set.of("pdf", "jpg", "jpeg", "png")));
            pieces.save(x);
        }
        String ecole = structure.etablissement(etablissementId).getNom();
        prevenir(p, ecole + " : votre demande " + p.getNumero() + " pour " + prenom + " " + nom + " en " + classe.nom() + " (" + classe.annee()
                + ") est bien recue. L'ecole vous repondra ici.");
        return new Recue(p.getNumero(), ecole);
    }

    /** Le contenu doit correspondre a l'extension : un fichier deguise est refuse des le depot. */
    static void verifierPiece(MultipartFile f) {
        String nom = nomPiece(f);
        if (f.getSize() > TAILLE_MAX) {
            throw new BusinessException(nom + " depasse 5 Mo");
        }
        byte[] tete;
        try (InputStream in = f.getInputStream()) {
            tete = in.readNBytes(4);
        } catch (IOException e) {
            throw new BusinessException(nom + " : fichier illisible");
        }
        String n = nom.toLowerCase(java.util.Locale.ROOT);
        boolean pdf = n.endsWith(".pdf") && commence(tete, '%', 'P', 'D', 'F');
        boolean png = n.endsWith(".png") && commence(tete, 0x89, 'P', 'N', 'G');
        boolean jpeg = (n.endsWith(".jpg") || n.endsWith(".jpeg")) && commence(tete, 0xFF, 0xD8, 0xFF);
        if (!pdf && !png && !jpeg) {
            throw new BusinessException(nom + " : envoyez un PDF, un JPG ou un PNG");
        }
    }

    private static boolean commence(byte[] tete, int... attendu) {
        if (tete.length < attendu.length) {
            return false;
        }
        for (int i = 0; i < attendu.length; i++) {
            if ((tete[i] & 0xFF) != attendu[i]) {
                return false;
            }
        }
        return true;
    }

    private static String nomPiece(MultipartFile f) {
        String nom = f.getOriginalFilename() == null ? "piece" : f.getOriginalFilename().replaceAll(".*[/\\\\]", "");
        return nom.length() > 200 ? nom.substring(nom.length() - 200) : nom;
    }

    // ------------------------------------------------------------- traitement par l'ecole

    public record Piece(Long id, String nom) {
    }

    public record Vue(Long id, String numero, Instant recueLe, Long classeId, String classe, String annee, String nom, String prenom, String sexe,
                      LocalDate dateNaissance, String nomParent, String telephoneParent, String ecoleOrigine, String message, String statut,
                      String motifRefus, String traitePar, List<Piece> pieces) {
    }

    @Transactional(readOnly = true)
    public List<Vue> lister(Long etablissementId) {
        List<Preinscription> liste = demandes.findByEtablissementIdOrderByIdDesc(etablissementId);
        Map<Long, List<Piece>> parDemande = pieces.findByPreinscriptionIdInOrderByIdAsc(liste.stream().map(Preinscription::getId).toList()).stream()
                .collect(Collectors.groupingBy(PiecePreinscription::getPreinscriptionId,
                        Collectors.mapping(x -> new Piece(x.getId(), x.getNom()), Collectors.toList())));
        Map<Long, Classe> parClasse = structure.classesParId(liste.stream().map(Preinscription::getClasseId).collect(Collectors.toSet()));
        Map<Long, String> annees = new HashMap<>();
        return liste.stream().map(p -> {
            Classe c = parClasse.get(p.getClasseId());
            return new Vue(p.getId(), p.getNumero(), p.getCreeLe(), c.getId(), c.getNom(),
                    annees.computeIfAbsent(c.getAnneeId(), id -> structure.annee(id).getLibelle()), p.getNom(), p.getPrenom(), p.getSexe(),
                    p.getDateNaissance(), p.getNomParent(), p.getTelephoneParent(), p.getEcoleOrigine(), p.getMessage(), p.getStatut(),
                    p.getMotifRefus(), p.getTraitePar(), parDemande.getOrDefault(p.getId(), List.of()));
        }).toList();
    }

    @Transactional(readOnly = true)
    public ResponseEntity<Resource> piece(Long id) {
        PiecePreinscription x = pieces.findById(id).orElseThrow(() -> new ResourceNotFoundException("Piece introuvable"));
        return FichierServi.reponse(stockage.charger(x.getChemin()), x.getNom(), true);
    }

    /** Cree l'eleve et son inscription ; la classe peut differer de celle demandee. */
    public ScolariteService.InscriptionVue accepter(Long id, Long classeId, String auteur) {
        Preinscription p = enAttente(id);
        Classe c = structure.classe(classeId == null ? p.getClasseId() : classeId);
        if (!c.getEtablissementId().equals(p.getEtablissementId())) {
            throw new BusinessException("Cette classe appartient a un autre etablissement");
        }
        ScolariteService.InscriptionVue i = scolarite.inscrire(new ScolariteService.InscriptionRequete(null, new ScolariteService.NouvelEleve(
                p.getNom(), p.getPrenom(), p.getSexe(), p.getDateNaissance(), p.getNomParent(), p.getTelephoneParent(), null), c.getId(), null,
                false, BigDecimal.ZERO, null));
        p.setStatut("ACCEPTEE");
        p.setInscriptionId(i.id());
        p.setTraitePar(auteur);
        prevenir(p, structure.etablissement(p.getEtablissementId()).getNom() + " : la demande " + p.getNumero() + " est acceptee. " + i.eleve()
                + " est inscrit(e) en " + i.classe() + ", matricule " + i.matricule() + ". A payer sur l'annee : "
                + ScolariteService.montant(i.situation().du()) + " F.");
        return i;
    }

    public void refuser(Long id, String motif, String auteur) {
        Preinscription p = enAttente(id);
        p.setStatut("REFUSEE");
        p.setMotifRefus(motif.trim());
        p.setTraitePar(auteur);
        prevenir(p, structure.etablissement(p.getEtablissementId()).getNom() + " : la demande " + p.getNumero() + " n'est pas retenue. Motif : "
                + motif.trim() + ".");
    }

    private Preinscription enAttente(Long id) {
        Preinscription p = demandes.verrouiller(id).orElseThrow(() -> new ResourceNotFoundException("Demande introuvable"));
        if (!ATTENTE.equals(p.getStatut())) {
            throw new BusinessException("Cette demande est deja traitee");
        }
        return p;
    }

    private void prevenir(Preinscription p, String texte) {
        notifications.whatsapp(ContexteEntreprise.exiger(), p.getTelephoneParent(), texte, "ECOLE_PREINSCRIPTION");
    }
}
