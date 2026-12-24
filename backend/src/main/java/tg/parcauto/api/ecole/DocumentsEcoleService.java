package tg.parcauto.api.ecole;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.AnneeScolaire;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.PeriodeRepository;
import tg.parcauto.api.examen.structure.StructureService;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Certificats de scolarite, attestations d'inscription et releves de notes, numerotes et gardes au registre. */
@Service
@RequiredArgsConstructor
@Transactional
public class DocumentsEcoleService {

    private static final String RELEVE = "RELEVE_NOTES";

    private final DocumentEcoleRepository documents;
    private final InscriptionEcoleRepository inscriptions;
    private final PublicationBulletinRepository publications;
    private final PeriodeRepository periodes;
    private final EleveRepository eleves;
    private final StructureService structure;
    private final ScolariteService scolarite;
    private final NotesService notes;
    private final ReglagesEcoleService reglages;
    private final NumerotationService numerotation;

    public record Requete(@NotNull Long inscriptionId,
                          @NotNull @Pattern(regexp = "^(CERTIFICAT_SCOLARITE|ATTESTATION_INSCRIPTION|RELEVE_NOTES)$") String type) {
    }

    public record LigneRegistre(Long id, String numero, String type, String eleve, String matricule, String classe, LocalDate delivreLe,
                                String delivrePar) {
    }

    /** Tout ce qu'il faut pour imprimer le document. */
    public record Imprimable(String numero, String type, LocalDate delivreLe, String etablissement, String adresseEtablissement,
                             String telephoneEtablissement, String logo, String ville, String signataire, String eleve, String matricule,
                             String sexe, LocalDate dateNaissance, String classe, String annee, LocalDate debutAnnee, LocalDate finAnnee,
                             String numeroInscription, LocalDate dateInscription, String statut, List<NotesService.Bulletin> bulletins) {
    }

    @Transactional(readOnly = true)
    public List<LigneRegistre> registre(Long anneeId) {
        Map<Long, InscriptionEcole> parId = inscriptions.findByAnneeIdAndStatutNot(anneeId, "ANNULEE").stream()
                .collect(Collectors.toMap(InscriptionEcole::getId, Function.identity()));
        List<DocumentEcole> liste = documents.findByInscriptionIdInOrderByIdDesc(parId.keySet());
        Map<Long, Eleve> fiches = eleves.findAllById(liste.stream().map(d -> parId.get(d.getInscriptionId()).getEleveId()).distinct().toList())
                .stream().collect(Collectors.toMap(Eleve::getId, Function.identity()));
        Map<Long, String> classes = scolarite.nomsClasses();
        return liste.stream().map(d -> {
            InscriptionEcole i = parId.get(d.getInscriptionId());
            Eleve e = fiches.get(i.getEleveId());
            return new LigneRegistre(d.getId(), d.getNumero(), d.getType(), e.nomComplet(), e.getMatricule(), classes.get(i.getClasseId()),
                    d.getDelivreLe(), d.getDelivrePar());
        }).toList();
    }

    public Imprimable delivrer(Requete r, String auteur) {
        InscriptionEcole i = scolarite.charger(r.inscriptionId());
        if ("ANNULEE".equals(i.getStatut())) {
            throw new BusinessException("Cette inscription est annulee");
        }
        if (RELEVE.equals(r.type()) && bulletins(i).isEmpty()) {
            throw new BusinessException("Aucun bulletin publie pour cet eleve : publiez d'abord les bulletins de sa classe");
        }
        DocumentEcole d = new DocumentEcole();
        d.setNumero(numerotation.prochainNumero("ATT"));
        d.setType(r.type());
        d.setInscriptionId(i.getId());
        d.setDelivreLe(LocalDate.now(ScolariteService.FUSEAU));
        d.setDelivrePar(auteur);
        return imprimable(documents.save(d), i);
    }

    @Transactional(readOnly = true)
    public Imprimable lire(Long id) {
        DocumentEcole d = documents.findById(id).orElseThrow(() -> new ResourceNotFoundException("Document introuvable"));
        return imprimable(d, scolarite.charger(d.getInscriptionId()));
    }

    private Imprimable imprimable(DocumentEcole d, InscriptionEcole i) {
        Eleve e = eleves.findById(i.getEleveId()).orElseThrow();
        AnneeScolaire a = structure.annee(i.getAnneeId());
        Etablissement etab = structure.etablissement(a.getEtablissementId());
        ReglageEcole r = reglages.reglage();
        return new Imprimable(d.getNumero(), d.getType(), d.getDelivreLe(), etab.getNom(), etab.getAdresse(), etab.getTelephone(),
                etab.getLogoBase64(), r.getVille(), r.getSignataire(), e.nomComplet(), e.getMatricule(), e.getSexe(), e.getDateNaissance(),
                scolarite.nomsClasses().get(i.getClasseId()), a.getLibelle(), a.getDebut(), a.getFin(), i.getNumero(), i.getDateInscription(),
                i.getStatut(), RELEVE.equals(d.getType()) ? bulletins(i) : List.of());
    }

    /** Bulletins publies de l'annee : le releve ne montre pas des notes encore en cours de saisie. */
    private List<NotesService.Bulletin> bulletins(InscriptionEcole i) {
        return periodes.findByAnneeIdOrderByOrdreAsc(i.getAnneeId()).stream()
                .filter(p -> publications.existsByClasseIdAndPeriodeId(i.getClasseId(), p.getId()))
                .flatMap(p -> notes.synthese(i.getClasseId(), p.getId()).bulletins().stream().filter(b -> b.eleveId().equals(i.getEleveId())))
                .toList();
    }
}
