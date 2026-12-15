package tg.parcauto.api.examen.passation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenRepository;
import tg.parcauto.api.examen.epreuve.MediaExamen;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.epreuve.StatutExamen;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.AnneeScolaire;
import tg.parcauto.api.examen.structure.AnneeScolaireRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.ClasseRepository;
import tg.parcauto.api.examen.structure.Decoupage;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.EtablissementRepository;
import tg.parcauto.api.examen.structure.Matiere;
import tg.parcauto.api.examen.structure.MatiereRepository;
import tg.parcauto.api.parc.document.StockageFichierService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Kit de salle, cote kit : Nova installe sur un mini-PC en salle (installation privee), que les eleves
 * joignent par le Wi-Fi local, sans internet.
 * <ol>
 *   <li>Avant l'examen, l'administrateur importe le paquet telecharge depuis le serveur : etablissement,
 *       classes, eleves (memes identifiants de connexion), examen, questions et medias.</li>
 *   <li>Les eleves composent sur le kit comme en ligne ; le surveillant suit la salle sur le kit.</li>
 *   <li>Toutes les 2 minutes, le kit essaie d'envoyer ses copies au serveur ; sans internet, il garde tout
 *       et reessaie. En dernier recours, le fichier des copies s'importe a la main sur le serveur.</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KitSalleService {

    static final String EN_TETE_JETON = "X-Jeton-Salle";
    /** Copies par envoi : les fichiers remis voyagent dans le meme JSON. */
    private static final int COPIES_PAR_ENVOI = 20;
    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault());

    private final ExamenRepository examens;
    private final QuestionRepository questions;
    private final CopieRepository copies;
    private final ReponseRepository reponses;
    private final IncidentCopieRepository incidents;
    private final EleveRepository eleves;
    private final EtablissementRepository etablissements;
    private final AnneeScolaireRepository annees;
    private final ClasseRepository classes;
    private final MatiereRepository matieres;
    private final StockageFichierService stockage;
    private final PerimetreExamen perimetre;
    private final PlatformTransactionManager transactions;
    private final JdbcTemplate jdbc;
    private final org.springframework.security.crypto.password.PasswordEncoder encodeur;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public record ExamenKit(Long id, String titre, String codeEtablissement, Instant debut, Instant fin, int dureeMinutes,
                            String serveur, Instant importeLe, long elevesAttendus, long questions, long copies,
                            long enCours, long remises, long envoyees, long refusees, long aEnvoyer,
                            Instant dernierEnvoi, String messageEnvoi) {
    }

    // ================================================================ import du paquet

    public ExamenKit importer(byte[] contenu, Long utilisateurId) {
        SalleExamenService.PaquetSalle p;
        try {
            p = SalleExamenService.JSON.readValue(contenu, SalleExamenService.PaquetSalle.class);
        } catch (IOException ex) {
            throw new BusinessException("Fichier illisible : choisissez le paquet « kit-salle-examen-….json » telecharge sur le serveur Nova");
        }
        if (p.version() != SalleExamenService.VERSION || p.examen() == null || p.etablissement() == null || p.jeton() == null
                || p.questions() == null || p.eleves() == null || p.classes() == null || p.matiere() == null) {
            throw new BusinessException("Paquet incomplet ou d'une autre version de Nova : telechargez-le a nouveau sur le serveur");
        }
        Long id = new TransactionTemplate(transactions).execute(s -> importer(p, utilisateurId));
        return vue(id);
    }

    private Long importer(SalleExamenService.PaquetSalle p, Long utilisateurId) {
        SalleExamenService.ExamenSalle px = p.examen();
        Etablissement et = etablissements.findByCodePublic(p.etablissement().code()).orElseGet(() -> {
            Etablissement n = new Etablissement();
            n.setCodePublic(p.etablissement().code());
            n.setNom(p.etablissement().nom());
            return n;
        });
        et.setNom(p.etablissement().nom());
        et.setLogoBase64(p.etablissement().logoBase64());
        et.setActif(true);
        et = etablissements.save(et);
        Long etId = et.getId();

        AnneeScolaire annee = annees.findFirstByEtablissementIdAndCouranteTrue(etId).orElseGet(() -> {
            AnneeScolaire a = new AnneeScolaire();
            a.setEtablissementId(etId);
            a.setLibelle("Annee " + LocalDate.now().getYear());
            a.setDebut(LocalDate.now().minusMonths(6));
            a.setFin(LocalDate.now().plusMonths(6));
            a.setDecoupage(Decoupage.TRIMESTRE);
            a.setCourante(true);
            return annees.save(a);
        });

        Matiere matiere = matieres.findByEtablissementIdOrderByNomAsc(etId).stream()
                .filter(m -> m.getNom().equalsIgnoreCase(p.matiere().nom())).findFirst().orElseGet(() -> {
                    Matiere m = new Matiere();
                    m.setEtablissementId(etId);
                    m.setNom(p.matiere().nom());
                    m.setCode(p.matiere().code());
                    m.setCoefficient(Objects.requireNonNullElse(p.matiere().coefficient(), java.math.BigDecimal.ONE));
                    return matieres.save(m);
                });

        // Classes reprises par leur nom ; les candidats d'un concours ont leur classe sur le kit.
        List<Classe> existantes = classes.findByEtablissementIdOrderByNomAsc(etId);
        Map<Long, Long> classeKit = new HashMap<>();
        Long classeCandidats = null;
        for (SalleExamenService.ClasseSalle cs : p.classes()) {
            String nom = cs.id() == null ? tronquer("Candidats - " + px.titre(), 80) : cs.nom();
            Classe c = existantes.stream().filter(k -> k.getNom().equalsIgnoreCase(nom)).findFirst().orElseGet(() -> {
                Classe n = new Classe();
                n.setEtablissementId(etId);
                n.setNom(nom);
                n.setNiveau(cs.niveau());
                return n;
            });
            c.setAnneeId(annee.getId());
            c.setActif(true);
            c = classes.save(c);
            if (cs.id() == null) {
                classeCandidats = c.getId();
            } else {
                classeKit.put(cs.id(), c.getId());
            }
        }

        for (SalleExamenService.EleveSalle es : p.eleves()) {
            Eleve e = eleves.findByEtablissementIdAndMatriculeIgnoreCase(etId, es.matricule()).orElseGet(() -> {
                Eleve n = new Eleve();
                n.setEtablissementId(etId);
                n.setMatricule(es.matricule());
                return n;
            });
            e.setNom(es.nom());
            e.setPrenom(es.prenom());
            e.setClasseId(es.classeId() == null ? classeCandidats : classeKit.get(es.classeId()));
            // PIN de salle a la place du mot de passe : le paquet ne transporte aucun mot de passe des eleves,
            // et un PIN perdu ne vaut que sur ce kit.
            String pin = pin(p.jeton(), es.id());
            if (e.getMotDePasseHash() == null || !encodeur.matches(pin, e.getMotDePasseHash())) {
                e.setMotDePasseHash(encodeur.encode(pin));
            }
            e.setMotDePasseAChanger(false);
            e.setTiersTemps(es.tiersTemps());
            e.setActif(true);
            e.setOrigineId(es.id());
            eleves.save(e);
        }

        Examen x = examens.findByOrigineId(px.id()).orElseGet(Examen::new);
        boolean copiesExistent = x.getId() != null && copies.countByExamenId(x.getId()) > 0;
        if (x.getId() == null) {
            x.setEtablissementId(etId);
            x.setAuteurId(utilisateurId);
            x.setOrigineId(px.id());
        }
        x.setMatiereId(matiere.getId());
        x.setTitre(px.titre());
        x.setConsignes(px.consignes());
        x.setType(px.type());
        x.setStatut(StatutExamen.PUBLIE);
        x.setDebut(px.debut());
        x.setFin(px.fin());
        x.setDureeMinutes(px.dureeMinutes());
        x.setNoteSur(px.noteSur());
        x.setCoefficient(px.coefficient());
        x.setCodeAcces(px.codeAcces());
        x.setMelangerQuestions(px.melangerQuestions());
        x.setMelangerReponses(px.melangerReponses());
        x.setRetourArriere(px.retourArriere());
        x.setPleinEcran(px.pleinEcran());
        x.setBloquerCopier(px.bloquerCopier());
        x.setFiligrane(px.filigrane());
        x.setReactionSortie(px.reactionSortie());
        x.setSortiesTolerees(px.sortiesTolerees());
        x.setCamera(px.camera());
        x.setCameraIntervalleSecondes(px.cameraIntervalleSecondes());
        x.setTiersTempsPourcent(px.tiersTempsPourcent());
        x.setEntreeQr(px.entreeQr());
        x.setAnonymat(px.anonymat());
        // Memes codes que le serveur : la feuille imprimee sert en ligne comme sur le kit.
        x.setCodeDepart(px.codeDepart());
        x.setSelHorsLigne(px.selHorsLigne());
        x.setCleHorsLigne(px.cleHorsLigne());
        x.setCodesProlongation(px.codesProlongation());
        Set<Long> classesExamen = new HashSet<>(classeKit.values());
        if (classeCandidats != null) {
            classesExamen.add(classeCandidats);
        }
        x.setClasses(classesExamen);
        x.setOrigineUrl(p.origineUrl());
        x.setJetonSalle(p.jeton());
        x.setSalleImporteLe(Instant.now());
        x = examens.saveAndFlush(x);

        // Les questions ne changent plus une fois des copies commencees sur le kit.
        if (!copiesExistent) {
            for (Question ancienne : questions.findByExamenIdOrderByOrdreAsc(x.getId())) {
                stockage.supprimer(ancienne.getMediaChemin());
                questions.delete(ancienne);
            }
            questions.flush();
            for (SalleExamenService.QuestionSalle qs : p.questions()) {
                Question q = new Question();
                q.setExamenId(x.getId());
                q.setOrdre(qs.ordre());
                q.setType(qs.type());
                q.setEnonce(qs.enonce());
                q.setPoints(qs.points());
                q.setDureeSecondes(qs.dureeSecondes());
                q.setDonnees(qs.donnees());
                q.setExplication(qs.explication());
                q.setOrigineId(qs.id());
                if (qs.media() != null && qs.mediaNom() != null) {
                    q.setMediaChemin(stockage.enregistrer(Base64.getDecoder().decode(qs.media()), qs.mediaNom(),
                            "examens/" + x.getId(), MediaExamen.EXTENSIONS_MEDIA));
                    q.setMediaNom(qs.mediaNom());
                }
                questions.save(q);
            }
        }
        return x.getId();
    }

    // ================================================================ PIN de salle

    public record PinEleve(String matricule, String eleve, String classe, String pin) {
    }

    /** PIN de connexion au kit (6 chiffres), tire du jeton du paquet : le meme a chaque import. */
    static String pin(String jeton, Long eleveOrigineId) {
        byte[] h = java.util.Base64.getUrlDecoder().decode(ChiffrementHorsLigne.signer(jeton.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "pin:" + eleveOrigineId));
        int n = ((h[0] & 0x7f) << 24) | ((h[1] & 0xff) << 16) | ((h[2] & 0xff) << 8) | (h[3] & 0xff);
        return String.format("%06d", n % 1_000_000);
    }

    /** Fiches de connexion a distribuer en salle : matricule et PIN de chaque eleve attendu. */
    public List<PinEleve> pins(Long id) {
        return new TransactionTemplate(transactions).execute(s -> {
            Examen x = examenKit(id);
            Map<Long, String> nomsClasses = new HashMap<>();
            classes.findAllById(x.getClasses()).forEach(c -> nomsClasses.put(c.getId(), c.getNom()));
            return eleves.findByClasseIdInAndActifTrue(x.getClasses()).stream()
                    .filter(e -> e.getOrigineId() != null)
                    .sorted(java.util.Comparator.comparing((Eleve e) -> nomsClasses.getOrDefault(e.getClasseId(), ""))
                            .thenComparing(Eleve::getNom).thenComparing(e -> Objects.requireNonNullElse(e.getPrenom(), "")))
                    .map(e -> new PinEleve(e.getMatricule(), e.nomComplet(), nomsClasses.get(e.getClasseId()),
                            pin(x.getJetonSalle(), e.getOrigineId())))
                    .toList();
        });
    }

    // ================================================================ etat

    public List<ExamenKit> liste(PerimetreExamen.Perimetre pe, Long utilisateurId) {
        return new TransactionTemplate(transactions).execute(s -> examens.findByOrigineIdNotNullOrderByDebutDesc().stream()
                .filter(x -> perimetre.voit(pe, x, utilisateurId)).map(this::vueDe).toList());
    }

    public ExamenKit vue(Long id) {
        return new TransactionTemplate(transactions).execute(s -> vueDe(examenKit(id)));
    }

    public void verifierAcces(Long id, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        new TransactionTemplate(transactions).executeWithoutResult(s -> {
            if (!perimetre.voit(pe, examenKit(id), utilisateurId)) {
                throw new AccessDeniedException("Examen d'une autre classe");
            }
        });
    }

    private ExamenKit vueDe(Examen x) {
        List<Copie> cs = copies.findByExamenId(x.getId());
        long enCours = cs.stream().filter(c -> c.getStatut() != StatutCopie.REMISE).count();
        long refusees = cs.stream().filter(c -> c.getSalleMessage() != null && c.getSalleMessage().startsWith("Refusee")).count();
        long envoyees = cs.stream().filter(c -> !aEnvoyer(c) && c.getSalleEnvoyeeLe() != null
                && (c.getSalleMessage() == null || !c.getSalleMessage().startsWith("Refusee"))).count();
        String code = etablissements.findById(x.getEtablissementId()).map(Etablissement::getCodePublic).orElse(null);
        return new ExamenKit(x.getId(), x.getTitre(), code, x.getDebut(), x.getFin(), x.getDureeMinutes(), x.getOrigineUrl(),
                x.getSalleImporteLe(), eleves.findByClasseIdInAndActifTrue(x.getClasses()).size(),
                questions.countByExamenId(x.getId()), cs.size(), enCours, cs.size() - enCours, envoyees,
                refusees, Math.max(0, cs.stream().filter(KitSalleService::aEnvoyer).count() - refusees), x.getSalleEnvoiLe(),
                x.getSalleEnvoiMessage());
    }

    /** A envoyer : jamais envoyee, en cours (le serveur suit la salle), ou remise depuis le dernier envoi. */
    private static boolean aEnvoyer(Copie c) {
        return c.getSalleEnvoyeeLe() == null || c.getStatut() != StatutCopie.REMISE
                || (c.getRemiseLe() != null && c.getRemiseLe().isAfter(c.getSalleEnvoyeeLe()));
    }

    // ================================================================ envoi

    /** Copies du kit au format du serveur ; tous=false : seulement celles a envoyer, fichiers deja partis omis. */
    public SalleExamenService.EnvoiSalle envoi(Long id, boolean tous) {
        return new TransactionTemplate(transactions).execute(s -> {
            Examen x = examenKit(id);
            Map<Long, Long> origineQuestion = new HashMap<>();
            questions.findByExamenIdOrderByOrdreAsc(x.getId()).forEach(q -> origineQuestion.put(q.getId(), q.getOrigineId()));
            List<SalleExamenService.CopieSalle> liste = new ArrayList<>();
            for (Copie c : copies.findByExamenId(x.getId())) {
                Eleve e = eleves.findById(c.getEleveId()).orElse(null);
                if (e == null || e.getOrigineId() == null || (!tous && !aEnvoyer(c))) {
                    continue;
                }
                liste.add(copie(c, e, origineQuestion, tous));
            }
            return new SalleExamenService.EnvoiSalle(x.getOrigineId(), x.getJetonSalle(), liste);
        });
    }

    private SalleExamenService.CopieSalle copie(Copie c, Eleve e, Map<Long, Long> origineQuestion, boolean tous) {
        List<Long> ordre = ContenuQuestion.listeDe(ContenuQuestion.lire(c.getOrdreQuestions())).stream()
                .map(Long::valueOf).map(origineQuestion::get).filter(Objects::nonNull).toList();
        ObjectNode ordreChoix = SalleExamenService.JSON.createObjectNode();
        JsonNode choix = ContenuQuestion.lire(c.getOrdreChoix());
        for (Iterator<Map.Entry<String, JsonNode>> it = choix.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> f = it.next();
            Long origine = origineQuestion.get(Long.valueOf(f.getKey()));
            if (origine != null) {
                ordreChoix.set(String.valueOf(origine), f.getValue());
            }
        }
        List<SalleExamenService.ReponseSalle> rs = new ArrayList<>();
        for (Reponse r : reponses.findByCopieId(c.getId())) {
            Long q = origineQuestion.get(r.getQuestionId());
            if (q == null) {
                continue;
            }
            String fichier = null;
            boolean nouveau = tous || c.getSalleEnvoyeeLe() == null
                    || (r.getReponduLe() != null && r.getReponduLe().isAfter(c.getSalleEnvoyeeLe()));
            if (r.getFichierChemin() != null && nouveau) {
                try (InputStream in = stockage.charger(r.getFichierChemin()).getInputStream()) {
                    fichier = Base64.getEncoder().encodeToString(in.readAllBytes());
                } catch (IOException | RuntimeException ex) {
                    log.warn("Fichier remis illisible sur le kit ({}) : {}", r.getFichierChemin(), ex.getMessage());
                }
            }
            rs.add(new SalleExamenService.ReponseSalle(q, r.getValeur() == null ? null : ContenuQuestion.lire(r.getValeur()),
                    r.getReponduLe(), fichier == null ? null : r.getFichierNom(), fichier));
        }
        List<SalleExamenService.IncidentSalle> is = incidents.findByCopieIdOrderBySurvenuLeAsc(c.getId()).stream()
                // La remise est notee par le serveur quand il remet la copie.
                .filter(i -> !"REMISE".equals(i.getType()))
                .map(i -> new SalleExamenService.IncidentSalle(i.getCle(), i.getType(), i.getSurvenuLe(), i.getDetail())).toList();
        return new SalleExamenService.CopieSalle(e.getOrigineId(), e.getMatricule(), c.getCommenceeLe(), c.getFinPrevue(),
                c.getStatut(), c.getRemiseLe(), c.isRemiseAuto(), c.getMotifRemise(), c.isRemiseTardive(), c.getSorties(),
                c.getMinutesAjoutees(), c.getEntreeSalleLe(), ordre, ordreChoix, rs, is);
    }

    /** Envoie au serveur les copies a envoyer ; sans internet, note l'echec et garde tout pour le prochain essai. */
    public void envoyer(Long id) {
        Instant debut = Instant.now();
        SalleExamenService.EnvoiSalle tout = envoi(id, false);
        if (tout.copies().isEmpty()) {
            noterEnvoi(id, debut, Map.of(), "Rien a envoyer : toutes les copies sont deja sur le serveur");
            return;
        }
        String serveur = new TransactionTemplate(transactions).execute(s -> examenKit(id).getOrigineUrl());
        Map<String, HorsLigneService.ResultatImport> resultats = new HashMap<>();
        String message = null;
        for (int i = 0; i < tout.copies().size() && message == null; i += COPIES_PAR_ENVOI) {
            List<SalleExamenService.CopieSalle> lot = tout.copies().subList(i, Math.min(i + COPIES_PAR_ENVOI, tout.copies().size()));
            try {
                HttpResponse<byte[]> r = http.send(HttpRequest.newBuilder(
                                URI.create(serveur + "/api/public/examen-salle/" + tout.examenId() + "/copies"))
                        .timeout(Duration.ofSeconds(90))
                        .header("Content-Type", "application/json")
                        .header(EN_TETE_JETON, tout.jeton())
                        .POST(HttpRequest.BodyPublishers.ofByteArray(SalleExamenService.JSON.writeValueAsBytes(
                                new SalleExamenService.EnvoiSalle(tout.examenId(), null, lot))))
                        .build(), HttpResponse.BodyHandlers.ofByteArray());
                if (r.statusCode() == 200) {
                    HorsLigneService.ResultatImport[] recus = SalleExamenService.JSON.readValue(r.body(),
                            HorsLigneService.ResultatImport[].class);
                    for (HorsLigneService.ResultatImport ri : recus) {
                        resultats.put(ri.fichier().toUpperCase(java.util.Locale.ROOT), ri);
                    }
                } else if (r.statusCode() == 403) {
                    message = "Le serveur refuse le kit : telechargez et importez a nouveau le paquet de l'examen";
                } else {
                    message = "Le serveur a repondu " + r.statusCode() + " : " + messageDe(r.body());
                }
            } catch (IOException ex) {
                message = "Serveur injoignable (pas d'internet ?) : nouvel essai dans 2 minutes";
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                message = "Envoi interrompu";
            }
        }
        long acceptees = resultats.values().stream().filter(HorsLigneService.ResultatImport::accepte).count();
        if (message == null) {
            message = acceptees + " copie(s) envoyee(s)" + (resultats.size() > acceptees
                    ? ", " + (resultats.size() - acceptees) + " refusee(s) par le serveur" : "");
        } else if (!resultats.isEmpty()) {
            message = acceptees + " copie(s) envoyee(s) ; " + message;
        }
        noterEnvoi(id, debut, resultats, message);
    }

    private void noterEnvoi(Long id, Instant debut, Map<String, HorsLigneService.ResultatImport> resultats, String message) {
        new TransactionTemplate(transactions).executeWithoutResult(s -> {
            Examen x = examenKit(id);
            for (Copie c : copies.findByExamenId(x.getId())) {
                Eleve e = eleves.findById(c.getEleveId()).orElse(null);
                HorsLigneService.ResultatImport r = e == null ? null
                        : resultats.get(e.getMatricule().toUpperCase(java.util.Locale.ROOT));
                if (r != null) {
                    // Heure d'avant la lecture : une reponse arrivee pendant l'envoi repartira au suivant.
                    // Une copie refusee garde sa date : elle repart a chaque essai, fichiers compris.
                    if (r.accepte()) {
                        c.setSalleEnvoyeeLe(debut);
                    }
                    c.setSalleMessage(tronquer((r.accepte() ? "" : "Refusee : ") + r.message(), 255));
                    copies.save(c);
                }
            }
            x.setSalleEnvoiLe(Instant.now());
            x.setSalleEnvoiMessage(tronquer(HEURE.format(Instant.now()) + " · " + message, 255));
            examens.save(x);
        });
    }

    /** Essai d'envoi toutes les 2 minutes, pour chaque examen du kit qui a des copies a envoyer. */
    @Scheduled(fixedDelay = 120_000, initialDelay = 90_000)
    public void envoyerTout() {
        List<long[]> aFaire = jdbc.query("""
                select x.id, x.entreprise_id from exa_examen x
                where x.origine_id is not null and x.jeton_salle is not null
                  and exists (select 1 from exa_copie c where c.examen_id = x.id
                              and (c.salle_envoyee_le is null or c.statut <> 'REMISE' or c.remise_le > c.salle_envoyee_le))
                """, (rs, i) -> new long[]{rs.getLong(1), rs.getLong(2)});
        for (long[] x : aFaire) {
            try {
                ContexteEntreprise.pourEntreprise(x[1], () -> {
                    envoyer(x[0]);
                    return null;
                });
            } catch (RuntimeException ex) {
                log.warn("Envoi des copies du kit (examen {}) impossible : {}", x[0], ex.getMessage());
            }
        }
    }

    // ================================================================ outils

    private Examen examenKit(Long id) {
        Examen x = examens.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Examen", id));
        if (x.getOrigineId() == null) {
            throw new ResourceNotFoundException("Cet examen n'a pas ete importe sur le kit de salle");
        }
        return x;
    }

    private static String messageDe(byte[] corps) {
        try {
            JsonNode n = SalleExamenService.JSON.readTree(corps);
            return n.path("message").asText("erreur inconnue");
        } catch (IOException ex) {
            return "erreur inconnue";
        }
    }

    private static String tronquer(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
