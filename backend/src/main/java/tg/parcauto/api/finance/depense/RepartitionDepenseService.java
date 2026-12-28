package tg.parcauto.api.finance.depense;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Repartition des depenses du parc par categorie et par nature.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class RepartitionDepenseService {

    private final DepenseRepository repository;

    /** Reponses aux questions du chapitre 17, au niveau des categories (depenses validees). */
    @Transactional(readOnly = true)
    public List<DepenseDto.LigneCategorie> repartitionParCategorie(LocalDate debut, LocalDate fin,
                                                                   Long camionId) {
        var lignes = camionId == null
                ? repository.totauxParCategorie(debut, fin)
                : repository.totauxParCategoriePourCamion(camionId, debut, fin);
        return lignes.stream()
                .map(l -> new DepenseDto.LigneCategorie(l.getCategorie(), l.getCategorie().getLibelle(),
                        l.getTotal(), l.getNombre()))
                .sorted((a, b) -> b.total().compareTo(a.total()))
                .toList();
    }

    /** Detail par nature pour un camion : vidange, pneus, peage, assurance... */
    @Transactional(readOnly = true)
    public List<DepenseDto.LigneNature> repartitionParNature(Long camionId, LocalDate debut, LocalDate fin) {
        return repository.totauxParNaturePourCamion(camionId, debut, fin).stream()
                .map(l -> new DepenseDto.LigneNature(l.getSousCategorie(), l.getSousCategorie().getLibelle(),
                        l.getSousCategorie().getCategorie().getLibelle(), l.getTotal(), l.getNombre()))
                .sorted((a, b) -> b.total().compareTo(a.total()))
                .toList();
    }

    /** Charges generales validees de la periode, par categorie modifiable. */
    @Transactional(readOnly = true)
    public List<DepenseDto.LigneCharge> repartitionCharges(LocalDate debut, LocalDate fin) {
        return repository.chargesParCategorie(debut, fin).stream()
                .map(l -> new DepenseDto.LigneCharge((Long) l[0], (String) l[1], (String) l[2], (BigDecimal) l[3], (Long) l[4]))
                .toList();
    }

    @Transactional(readOnly = true)
    public BigDecimal totalChargesGenerales(LocalDate debut, LocalDate fin) {
        return repository.totalChargesGenerales(debut, fin);
    }
}
