package tg.parcauto.api.comptabilite;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.comptabilite.SourcesComptables.Mouvement;
import tg.parcauto.api.comptabilite.SourcesComptables.Piece;
import tg.parcauto.api.comptabilite.SourcesComptables.Source;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.vente.Vente;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Passe en comptabilite ce qu'une operation demande et qui n'y est pas encore :
 * pour chaque etape, l'ecart entre les montants attendus par compte et ceux
 * deja comptabilises. Rejouer la meme operation n'ecrit donc rien, et une
 * annulation passe l'ecriture inverse.
 */
@Service
@RequiredArgsConstructor
public class MoteurComptable {

    @PersistenceContext
    private EntityManager em;

    private final SourcesComptables sources;
    private final EcritureComptableRepository ecritures;
    private final ClotureComptaRepository clotures;
    private final ReglageComptaRepository reglages;
    private final TauxTvaRepository tauxTva;
    private final AffectationCompteRepository affectations;
    private final CompteComptableRepository comptes;
    private final NumerotationService numerotation;

    /** Reglages de l'entreprise, crees au premier besoin (debut au mois courant, TVA 18 %) avec le plan SYSCOHADA. */
    @Transactional
    public ReglageCompta reglage() {
        return reglages.findFirstByOrderByIdAsc().orElseGet(() -> {
            if (comptes.count() == 0) {
                for (String[] c : PlanSyscohada.COMPTES) {
                    CompteComptable compte = new CompteComptable();
                    compte.setNumero(c[0]);
                    compte.setLibelle(c[1]);
                    comptes.save(compte);
                }
            }
            ReglageCompta r = new ReglageCompta();
            r.setDateDebut(YearMonth.now(SourcesComptables.FUSEAU).atDay(1));
            return reglages.save(r);
        });
    }

    /** Synchronise une operation d'apres son etat en base ; une operation supprimee est annulee. */
    @Transactional
    public int synchroniser(String type, Long id) {
        Source<?> source = sources.deType(type);
        if (source == null) {
            return 0;
        }
        Object entite = em.find(source.classe(), id);
        ReglageCompta reglage = reglage();
        List<Piece> attendues = entite == null ? List.of() : source.piecesDe(entite, contexte(reglage));
        return appliquer(type, id, attendues, reglage.getDateDebut());
    }

    int appliquer(String type, Long id, List<Piece> attendues, LocalDate debut) {
        List<EcritureComptable> passees = ecritures.findBySourceTypeAndSourceId(type, id);
        if (passees.isEmpty()) {
            // Avant le debut de la comptabilite, l'operation n'est pas reprise.
            attendues = attendues.stream().filter(p -> !p.date().isBefore(debut)).toList();
        }
        Set<String> etapes = new LinkedHashSet<>();
        attendues.forEach(p -> etapes.add(p.etape()));
        passees.forEach(e -> etapes.add(e.getSourceEtape()));
        int creees = 0;
        for (String etape : etapes) {
            Piece piece = attendues.stream().filter(p -> p.etape().equals(etape)).findFirst().orElse(null);
            Map<String, BigDecimal> ecart = new LinkedHashMap<>();
            Map<String, String> libelles = new HashMap<>();
            if (piece != null) {
                for (Mouvement m : piece.mouvements()) {
                    ecart.merge(m.compte(), m.montant(), BigDecimal::add);
                    libelles.putIfAbsent(m.compte(), m.libelle());
                }
            }
            EcritureComptable derniere = null;
            for (EcritureComptable e : passees) {
                if (!etape.equals(e.getSourceEtape())) {
                    continue;
                }
                derniere = e;
                for (LigneEcriture l : e.getLignes()) {
                    ecart.merge(l.getCompte(), l.getCredit().subtract(l.getDebit()), BigDecimal::add);
                }
            }
            ecart.values().removeIf(v -> v.signum() == 0);
            if (ecart.isEmpty()) {
                continue;
            }
            boolean annulation = piece == null;
            LocalDate date = premierJourOuvert(annulation ? LocalDate.now(SourcesComptables.FUSEAU) : piece.date());
            EcritureComptable e = new EcritureComptable();
            e.setJournal(piece != null ? piece.journal() : derniere.getJournal());
            e.setDateEcriture(date);
            String libelle = piece != null ? piece.libelle() : derniere.getLibelle();
            e.setLibelle(couper((annulation ? "Annulation - " : derniere != null ? "Correction - " : "") + libelle, 200));
            e.setPiece(couper(piece != null ? piece.reference() : derniere.getPiece(), 60));
            e.setSourceType(type);
            e.setSourceId(id);
            e.setSourceEtape(etape);
            e.setAuteur("Automatique");
            ecart.forEach((compte, montant) -> ajouterLigne(e, compte, libelles.get(compte), montant));
            enregistrer(e);
            creees++;
        }
        return creees;
    }

    /** Numerote et enregistre une ecriture equilibree. */
    EcritureComptable enregistrer(EcritureComptable e) {
        BigDecimal debit = BigDecimal.ZERO;
        BigDecimal credit = BigDecimal.ZERO;
        for (LigneEcriture l : e.getLignes()) {
            debit = debit.add(l.getDebit());
            credit = credit.add(l.getCredit());
        }
        if (debit.compareTo(credit) != 0 || debit.signum() == 0) {
            throw new IllegalStateException("Ecriture desequilibree : debit " + debit + ", credit " + credit);
        }
        e.setNumero(numerotation.prochainNumero("EC" + e.getJournal()));
        return ecritures.save(e);
    }

    static void ajouterLigne(EcritureComptable e, String compte, String libelle, BigDecimal montant) {
        LigneEcriture l = new LigneEcriture();
        l.setEcriture(e);
        l.setCompte(compte);
        l.setLibelle(couper(libelle, 200));
        if (montant.signum() > 0) {
            l.setDebit(montant);
        } else {
            l.setCredit(montant.negate());
        }
        e.getLignes().add(l);
    }

    /** La date elle-meme si son mois est ouvert, sinon le premier jour du premier mois ouvert qui suit. */
    LocalDate premierJourOuvert(LocalDate date) {
        LocalDate d = date;
        while (clotures.existsByMois(YearMonth.from(d).toString())) {
            d = YearMonth.from(d).plusMonths(1).atDay(1);
        }
        return d;
    }

    SourcesComptables.Contexte contexte(ReglageCompta reglage) {
        Map<String, String> cache = new HashMap<>();
        List<TauxTva> taux = tauxTva.findAllByOrderByDepuisDesc();
        return new SourcesComptables.Contexte() {
            public BigDecimal tauxTva(LocalDate jour) {
                return taux.stream().filter(t -> !t.getDepuis().isAfter(jour)).findFirst().map(TauxTva::getTaux)
                        .orElse(reglage.tauxApplique());
            }

            public String compteDe(String cle, String defaut) {
                return cache.computeIfAbsent(cle, k -> affectations.findByCle(k).map(AffectationCompte::getCompte).orElse(defaut));
            }

            @Override
            public boolean venteReprise(Vente v) {
                return !SourcesComptables.jour(v.getDateVente()).isBefore(reglage.getDateDebut())
                        || !ecritures.findBySourceTypeAndSourceId("VENTE", v.getId()).isEmpty();
            }
        };
    }

    /** Identifiants des operations d'une sorte dont la date tombe dans la periode (reprise et rattrapage). */
    @Transactional(readOnly = true)
    public List<Long> operations(Source<?> source, LocalDate du, LocalDate au) {
        String jpql = "select e.id from " + source.classe().getSimpleName() + " e where e." + source.champDate() + " between :du and :au";
        var requete = em.createQuery(jpql, Long.class);
        if ("mois".equals(source.champDate())) {
            requete.setParameter("du", YearMonth.from(du).toString()).setParameter("au", YearMonth.from(au).toString());
        } else if (source.instant()) {
            requete.setParameter("du", du.atStartOfDay(SourcesComptables.FUSEAU).toInstant())
                    .setParameter("au", au.plusDays(1).atStartOfDay(SourcesComptables.FUSEAU).toInstant().minusNanos(1));
        } else {
            requete.setParameter("du", du).setParameter("au", au);
        }
        ContexteEntreprise.exiger();
        return new ArrayList<>(requete.getResultList());
    }

    static String couper(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
