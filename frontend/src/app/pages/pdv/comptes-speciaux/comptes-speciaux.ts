import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import {
  DetailCompte,
  FormulaireCompte,
  FormulaireVersement,
  LIBELLES_MOUVEMENT,
  LIBELLES_STATUT_RETRAIT,
  MouvementCompte,
  PartFinanceur,
  ResumeCompte,
  RetraitCompte,
  SourceVersement,
  TypeRetrait
} from '../../../core/models/comptes-speciaux';
import { datesDePeriode } from '../../../shared/periodes';
import { ApercuCompte } from '../../../core/models/comptes-speciaux';
import { DestinationApport, FormulaireApport, MODES_VERSEMENT_APPORT, ModeVersementApport } from '../../../core/models/apports-pdv';
import { ApportsPdvService } from '../../../core/services/apports-pdv.service';
import { ComptesSpeciauxService } from '../../../core/services/comptes-speciaux.service';
import { Modale } from '../../../shared/modale';
import { OptionSelect, SelectRecherche } from '../../../shared/select-recherche';
import { SaisieNombre } from '../../../shared/saisie-nombre';

interface SaisieCompte { id: number | null; nom: string; note: string; }
interface SaisiePerimetre { articles: { id: number; libelle: string }[]; categories: { id: number; libelle: string }[]; }
interface LigneFinanceur { associeId: number | null; taux: number | null; tauxMarge: number | null; }
interface SaisieFinanceurs { lignes: LigneFinanceur[]; marges: boolean; margeDifferente: boolean; }
interface SaisieAssistant {
  articles: { id: number; libelle: string }[];
  categories: { id: number; libelle: string }[];
  nom: string;
  nomTouche: boolean;
  lignes: LigneFinanceur[];
  marges: boolean;
  margeDifferente: boolean;
  repartir: boolean;
  /** Part du stock de chaque financeur ; cle 'E' = l'entreprise. */
  montants: Record<string, number | null>;
  montantsTouches: boolean;
}
interface SaisieArgent {
  associeId: number | null;
  montant: number | null;
  origine: 'DEJA' | 'ARRIVE';
  mode: ModeVersementApport;
  destination: DestinationApport;
  sessionId: number | null;
  coffreId: number | null;
  reference: string;
  dateApport: string;
  libelle: string;
}
interface SaisieRetrait { part: PartFinanceur; type: TypeRetrait; montant: number | null; motif: string; }
interface SaisieVersement { retrait: RetraitCompte; source: SourceVersement; coffreId: number | null; banque: string;
  reference: string; dateVersement: string; }
interface SaisieMotif { retrait: RetraitCompte; action: 'refus' | 'annulation'; motif: string; }

/**
 * Comptes speciaux des produits finances par des associes. Chaque compte suit
 * l'argent d'un groupe de produits : apports des financeurs, cout d'achat des
 * ventes encaissees, stock repris ou rendu. La marge n'y passe pas.
 */
@Component({
  selector: 'app-comptes-speciaux-pdv',
  imports: [SaisieNombre, DatePipe, DecimalPipe, FormsModule, Modale, SelectRecherche],
  templateUrl: './comptes-speciaux.html',
  styleUrl: './comptes-speciaux.scss'
})
export class ComptesSpeciauxPdv implements OnInit {
  private readonly service = inject(ComptesSpeciauxService);
  private readonly apports = inject(ApportsPdvService);
  readonly modes = MODES_VERSEMENT_APPORT;
  readonly saisieAssistant = signal<SaisieAssistant | null>(null);
  readonly apercu = signal<ApercuCompte | null>(null);
  readonly saisieArgent = signal<SaisieArgent | null>(null);
  readonly formulaireApport = signal<FormulaireApport | null>(null);
  /** Colonnes de calcul (attendu, ecart, part du capital) du tableau des financeurs. */
  readonly detailParts = signal(false);
  readonly estAdmin = inject(AuthService).aRole('ADMIN');
  readonly libelles = LIBELLES_MOUVEMENT;
  readonly libellesRetrait = LIBELLES_STATUT_RETRAIT;
  readonly saisieRetrait = signal<SaisieRetrait | null>(null);
  readonly saisieVersement = signal<SaisieVersement | null>(null);
  readonly saisieMotif = signal<SaisieMotif | null>(null);
  readonly formulaireVersement = signal<FormulaireVersement | null>(null);

  readonly comptes = signal<ResumeCompte[]>([]);
  readonly detail = signal<DetailCompte | null>(null);
  readonly chargement = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly envoi = signal(false);
  readonly erreurSaisie = signal<string | null>(null);
  readonly formulaire = signal<FormulaireCompte | null>(null);

  readonly saisieCompte = signal<SaisieCompte | null>(null);
  readonly saisiePerimetre = signal<SaisiePerimetre | null>(null);
  readonly saisieFinanceurs = signal<SaisieFinanceurs | null>(null);

  readonly annulation = signal<{ mouvement: MouvementCompte; motif: string } | null>(null);

  readonly totaux = computed(() => this.comptes().reduce((t, c) => ({
    solde: t.solde + c.situation.solde,
    stock: t.stock + c.situation.valeurStock,
    capital: t.capital + c.situation.capital
  }), { solde: 0, stock: 0, capital: 0 }));

  /** Taux restant a l'entreprise dans la fenetre des financeurs. */
  readonly tauxEntreprise = computed(() => {
    const s = this.saisieFinanceurs();
    return s ? this.tauxRestant(s.lignes) : 0;
  });

  tauxRestant(lignes: LigneFinanceur[]): number {
    return Math.round((100 - lignes.reduce((t, l) => t + (Number(l.taux) || 0), 0)) * 100) / 100;
  }

  /** Part de marge de la ligne : son taux de financement, sauf part differente saisie. */
  private marge(l: LigneFinanceur, differente: boolean): number | null {
    return differente && l.tauxMarge !== null && l.tauxMarge !== undefined && `${l.tauxMarge}` !== '' ? Number(l.tauxMarge) : null;
  }

  private margesValides(lignes: LigneFinanceur[], differente: boolean): boolean {
    const total = lignes.reduce((t, l) => t + (this.marge(l, differente) ?? (Number(l.taux) || 0)), 0);
    return total <= 100.0001;
  }

  ngOnInit(): void {
    this.charger();
  }

  charger(): void {
    this.chargement.set(true);
    this.erreur.set(null);
    this.service.lister().subscribe({
      next: (c) => {
        this.comptes.set(c);
        this.chargement.set(false);
        const ouvert = this.detail();
        if (ouvert) {
          this.ouvrir(ouvert.compte.id);
        }
      },
      error: (e) => {
        this.chargement.set(false);
        this.erreur.set(e?.error?.message ?? 'Chargement des comptes impossible.');
      }
    });
  }

  ouvrir(id: number): void {
    this.service.detail(id).subscribe({
      next: (d) => this.detail.set(d),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Ouverture du compte impossible.')
    });
  }

  fermerDetail(): void {
    this.detail.set(null);
  }

  financeursTexte(c: ResumeCompte): string {
    if (!c.financeurs.length) {
      return 'Aucun financeur';
    }
    const total = c.financeurs.reduce((t, f) => t + f.tauxFinancement, 0);
    const texte = c.financeurs.map((f) => `${f.nom} ${f.tauxFinancement} %`).join(', ');
    return total < 100 ? `${texte}, entreprise ${Math.round((100 - total) * 100) / 100} %` : texte;
  }

  // ------------------------------------------------------------ compte

  nouveauCompte(): void {
    this.erreurSaisie.set(null);
    this.apercu.set(null);
    this.service.formulaire(null).subscribe({
      next: (f) => {
        this.formulaire.set(f);
        this.saisieAssistant.set({ articles: [], categories: [], nom: '', nomTouche: false,
          lignes: [{ associeId: null, taux: null, tauxMarge: null }], marges: true, margeDifferente: false,
          repartir: true, montants: {}, montantsTouches: false });
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Ouverture du formulaire impossible.')
    });
  }

  // ------------------------------------------------------------ assistant

  assistantCategorie(s: SaisieAssistant, id: number | null): void {
    this.ajouterCategorie(s, id);
    this.actualiserApercu(s);
  }

  assistantArticle(s: SaisieAssistant, id: number | null): void {
    this.ajouterArticle(s, id);
    this.actualiserApercu(s);
  }

  assistantRetirerCategorie(s: SaisieAssistant, id: number): void {
    this.retirerCategorie(s, id);
    this.actualiserApercu(s);
  }

  assistantRetirerArticle(s: SaisieAssistant, id: number): void {
    this.retirerArticle(s, id);
    this.actualiserApercu(s);
  }

  /** Nom propose et stock au cout des produits choisis ; la repartition suit. */
  private actualiserApercu(s: SaisieAssistant): void {
    if (!s.articles.length && !s.categories.length) {
      this.apercu.set(null);
      this.saisieAssistant.set({ ...s });
      return;
    }
    this.service.apercu(s.articles.map((a) => a.id), s.categories.map((c) => c.id)).subscribe({
      next: (a) => {
        this.apercu.set(a);
        const courante = this.saisieAssistant();
        if (!courante) {
          return;
        }
        if (!courante.nomTouche) {
          courante.nom = a.nomPropose;
        }
        this.repartirSiAuto(courante);
      },
      error: (e) => this.erreurSaisie.set(e?.error?.message ?? 'Calcul du stock impossible.')
    });
  }

  changerLignesAssistant(s: SaisieAssistant): void {
    this.repartirSiAuto(s);
  }

  ajouterLigneAssistant(s: SaisieAssistant): void {
    s.lignes = [...s.lignes, { associeId: null, taux: null, tauxMarge: null }];
    this.repartirSiAuto(s);
  }

  retirerLigneAssistant(s: SaisieAssistant, index: number): void {
    s.lignes = s.lignes.filter((_, i) => i !== index);
    this.repartirSiAuto(s);
  }

  private repartirSiAuto(s: SaisieAssistant): void {
    if (!s.montantsTouches) {
      this.repartir(s);
    }
    this.saisieAssistant.set({ ...s });
  }

  /** Le stock en magasin reparti selon les taux ; l'entreprise prend le reste (arrondi compris). */
  repartirSelonTaux(s: SaisieAssistant): void {
    s.montantsTouches = false;
    this.repartirSiAuto(s);
  }

  private repartir(s: SaisieAssistant): void {
    const valeur = this.apercu()?.valeurStock ?? 0;
    const montants: Record<string, number | null> = {};
    let total = 0;
    for (const l of s.lignes) {
      if (l.associeId !== null && Number(l.taux) > 0) {
        const m = Math.round(valeur * Number(l.taux) / 100);
        montants[`${l.associeId}`] = m;
        total += m;
      }
    }
    montants['E'] = Math.max(0, Math.round(valeur - total));
    s.montants = montants;
  }

  toucherMontants(s: SaisieAssistant): void {
    s.montantsTouches = true;
  }

  /** Lignes de la repartition du stock : les financeurs choisis puis l'entreprise. */
  partsStock(s: SaisieAssistant): { cle: string; nom: string }[] {
    const lignes = s.lignes.filter((l) => l.associeId !== null)
      .map((l) => ({ cle: `${l.associeId}`, nom: this.nomAssocie(l.associeId!) }));
    return [...lignes, { cle: 'E', nom: 'Entreprise' }];
  }

  totalMontants(s: SaisieAssistant): number {
    return Object.values(s.montants).reduce<number>((t, m) => t + (Number(m) || 0), 0);
  }

  nomAssocie(id: number): string {
    return this.formulaire()?.associes.find((a) => a.id === id)?.libelle ?? 'Associe';
  }

  creerAssistant(): void {
    const s = this.saisieAssistant();
    if (!s || this.envoi()) {
      return;
    }
    if (!s.articles.length && !s.categories.length) {
      this.erreurSaisie.set('Choisissez au moins une categorie ou un produit.');
      return;
    }
    const lignes = s.lignes.filter((l) => l.associeId !== null || l.taux !== null);
    if (!lignes.length || lignes.some((l) => l.associeId === null || !(Number(l.taux) > 0))) {
      this.erreurSaisie.set('Indiquez au moins un financeur, chacun avec son taux de financement.');
      return;
    }
    if (new Set(lignes.map((l) => l.associeId)).size !== lignes.length) {
      this.erreurSaisie.set('Un associe figure deux fois.');
      return;
    }
    if (this.tauxRestant(lignes) < 0) {
      this.erreurSaisie.set('Les taux de financement depassent 100 %.');
      return;
    }
    if (s.marges && !this.margesValides(lignes, s.margeDifferente)) {
      this.erreurSaisie.set('Les parts de marge depassent 100 %.');
      return;
    }
    const apportsStock = s.repartir
      ? Object.entries(s.montants).filter(([, m]) => Number(m) > 0)
        .map(([cle, m]) => ({ associeId: cle === 'E' ? null : Number(cle), montant: Number(m) }))
      : [];
    this.envoi.set(true);
    this.service.assistant({
      nom: s.nom.trim() || null,
      articleIds: s.articles.map((a) => a.id),
      categorieIds: s.categories.map((c) => c.id),
      financeurs: lignes.map((l) => ({ associeId: l.associeId!, tauxFinancement: Number(l.taux),
        tauxMarge: this.marge(l, s.margeDifferente) })),
      marges: s.marges,
      apportsStock
    }).subscribe({
      next: (d) => {
        this.envoi.set(false);
        this.saisieAssistant.set(null);
        this.detail.set(d);
        this.succes.set(`Compte ${d.compte.nom} cree` + (s.marges ? ', avec les parts de marge des financeurs.' : '.'));
        this.charger();
      },
      error: (e) => this.echec(e)
    });
  }

  renommer(c: ResumeCompte): void {
    this.erreurSaisie.set(null);
    this.saisieCompte.set({ id: c.id, nom: c.nom, note: c.note ?? '' });
  }

  enregistrerCompte(): void {
    const s = this.saisieCompte();
    if (!s || this.envoi()) {
      return;
    }
    if (!s.nom.trim()) {
      this.erreurSaisie.set('Donnez un nom au compte, par exemple celui de la categorie financee.');
      return;
    }
    this.envoi.set(true);
    const appel = s.id
      ? this.service.modifier(s.id, s.nom.trim(), s.note.trim() || null)
      : this.service.creer(s.nom.trim(), s.note.trim() || null);
    appel.subscribe({
      next: (c) => {
        this.envoi.set(false);
        this.saisieCompte.set(null);
        this.succes.set(s.id ? `Compte ${c.nom} modifie.` : `Compte ${c.nom} cree : ajoutez ses produits et ses financeurs.`);
        this.charger();
        if (!s.id) {
          this.ouvrir(c.id);
        }
      },
      error: (e) => this.echec(e)
    });
  }

  activer(c: ResumeCompte, actif: boolean): void {
    this.service.activer(c.id, actif).subscribe({
      next: () => {
        this.succes.set(actif ? `Compte ${c.nom} rouvert.` : `Compte ${c.nom} ferme.`);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Operation impossible.')
    });
  }

  // --------------------------------------------------------- perimetre

  modifierPerimetre(d: DetailCompte): void {
    this.erreurSaisie.set(null);
    this.service.formulaire(d.compte.id).subscribe({
      next: (f) => {
        this.formulaire.set(f);
        this.saisiePerimetre.set({
          articles: d.perimetre.filter((p) => p.articleId).map((p) => ({ id: p.articleId!, libelle: p.articleNom ?? '' })),
          categories: d.perimetre.filter((p) => p.categorieId).map((p) => ({ id: p.categorieId!, libelle: p.categorieNom ?? '' }))
        });
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Ouverture du formulaire impossible.')
    });
  }

  optionsCategories(s: SaisiePerimetre): OptionSelect[] {
    const pris = new Set(s.categories.map((c) => c.id));
    return (this.formulaire()?.categories ?? []).filter((c) => !pris.has(c.id)).map((c) => ({ valeur: c.id, libelle: c.libelle }));
  }

  optionsArticles(s: SaisiePerimetre): OptionSelect[] {
    const pris = new Set(s.articles.map((a) => a.id));
    return (this.formulaire()?.articles ?? []).filter((a) => !pris.has(a.id)).map((a) => ({ valeur: a.id, libelle: a.libelle }));
  }

  ajouterCategorie(s: SaisiePerimetre, id: number | null): void {
    const c = (this.formulaire()?.categories ?? []).find((x) => x.id === id);
    if (c) {
      s.categories = [...s.categories, c];
    }
  }

  ajouterArticle(s: SaisiePerimetre, id: number | null): void {
    const a = (this.formulaire()?.articles ?? []).find((x) => x.id === id);
    if (a) {
      s.articles = [...s.articles, a];
    }
  }

  retirerCategorie(s: SaisiePerimetre, id: number): void {
    s.categories = s.categories.filter((c) => c.id !== id);
  }

  retirerArticle(s: SaisiePerimetre, id: number): void {
    s.articles = s.articles.filter((a) => a.id !== id);
  }

  enregistrerPerimetre(): void {
    const s = this.saisiePerimetre();
    const d = this.detail();
    if (!s || !d || this.envoi()) {
      return;
    }
    this.envoi.set(true);
    this.service.perimetre(d.compte.id, s.articles.map((a) => a.id), s.categories.map((c) => c.id)).subscribe({
      next: (nouveau) => {
        this.envoi.set(false);
        this.saisiePerimetre.set(null);
        this.detail.set(nouveau);
        this.succes.set('Produits du compte enregistres ; le stock qui change de compte suit au cout d\'achat.');
        this.charger();
      },
      error: (e) => this.echec(e)
    });
  }

  // --------------------------------------------------------- financeurs

  modifierFinanceurs(d: DetailCompte): void {
    this.erreurSaisie.set(null);
    this.service.formulaire(d.compte.id).subscribe({
      next: (f) => {
        this.formulaire.set(f);
        const lignes: LigneFinanceur[] = d.compte.financeurs.map((x) => ({ associeId: x.associeId, taux: x.tauxFinancement, tauxMarge: null }));
        this.saisieFinanceurs.set({ lignes: lignes.length ? lignes : [{ associeId: null, taux: null, tauxMarge: null }],
          marges: true, margeDifferente: false });
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Ouverture du formulaire impossible.')
    });
  }

  ajouterFinanceur(s: SaisieFinanceurs): void {
    s.lignes = [...s.lignes, { associeId: null, taux: null, tauxMarge: null }];
    this.saisieFinanceurs.set({ ...s });
  }

  retirerFinanceur(s: SaisieFinanceurs, index: number): void {
    s.lignes = s.lignes.filter((_, i) => i !== index);
    this.saisieFinanceurs.set({ ...s });
  }

  rafraichirTaux(): void {
    const s = this.saisieFinanceurs();
    if (s) {
      this.saisieFinanceurs.set({ ...s });
    }
  }

  enregistrerFinanceurs(): void {
    const s = this.saisieFinanceurs();
    const d = this.detail();
    if (!s || !d || this.envoi()) {
      return;
    }
    const lignes = s.lignes.filter((l) => l.associeId !== null || l.taux !== null);
    if (lignes.some((l) => l.associeId === null || !(Number(l.taux) > 0))) {
      this.erreurSaisie.set('Chaque ligne demande un associe et un taux de financement.');
      return;
    }
    if (this.tauxEntreprise() < 0) {
      this.erreurSaisie.set('Les taux de financement depassent 100 %.');
      return;
    }
    if (s.marges && !this.margesValides(lignes, s.margeDifferente)) {
      this.erreurSaisie.set('Les parts de marge depassent 100 %.');
      return;
    }
    this.envoi.set(true);
    this.service.financeurs(d.compte.id, lignes.map((l) => ({ associeId: l.associeId!, tauxFinancement: Number(l.taux),
      tauxMarge: this.marge(l, s.margeDifferente) })), s.marges).subscribe({
      next: (nouveau) => {
        this.envoi.set(false);
        this.saisieFinanceurs.set(null);
        this.detail.set(nouveau);
        this.succes.set(s.marges ? 'Financeurs et parts de marge enregistres.' : 'Financeurs enregistres.');
        this.charger();
      },
      error: (e) => this.echec(e)
    });
  }

  // ----------------------------------------------------------- ecritures

  /** Un seul bouton pour l'argent : deja dans l'entreprise (ecriture) ou qui arrive (apport de fonds). */
  ajouterArgent(d: DetailCompte): void {
    this.erreurSaisie.set(null);
    this.apports.formulaire().subscribe({
      next: (f) => {
        this.formulaireApport.set(f);
        this.saisieArgent.set({ associeId: d.compte.financeurs[0]?.associeId ?? null, montant: null, origine: 'ARRIVE',
          mode: 'VIREMENT', destination: 'BANQUE', sessionId: f.sessions[0]?.id ?? null, coffreId: f.coffres[0]?.id ?? null,
          reference: '', dateApport: datesDePeriode('AUJOURDHUI').du, libelle: '' });
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Ouverture du formulaire impossible.')
    });
  }

  changerApporteur(s: SaisieArgent): void {
    if (s.associeId === null) {
      s.origine = 'DEJA';
    }
    this.saisieArgent.set({ ...s });
  }

  enregistrerArgent(): void {
    const s = this.saisieArgent();
    const d = this.detail();
    if (!s || !d || this.envoi()) {
      return;
    }
    if (!(Number(s.montant) > 0)) {
      this.erreurSaisie.set('Indiquez le montant.');
      return;
    }
    const arrive = s.origine === 'ARRIVE' && s.associeId !== null;
    if (arrive && s.destination === 'CAISSE' && !s.sessionId) {
      this.erreurSaisie.set('Aucune caisse ouverte : choisissez la banque ou un coffre.');
      return;
    }
    if (arrive && s.destination === 'COFFRE' && !s.coffreId) {
      this.erreurSaisie.set('Choisissez le coffre.');
      return;
    }
    this.envoi.set(true);
    const fini = (texte: string) => {
      this.envoi.set(false);
      this.saisieArgent.set(null);
      this.succes.set(texte);
      this.charger();
    };
    if (arrive) {
      this.apports.enregistrer({ associeId: s.associeId, apporteurNom: null, montant: Number(s.montant),
        dateApport: s.dateApport || null, modeVersement: s.mode, reference: s.reference.trim() || null,
        destination: s.destination, sessionId: s.destination === 'CAISSE' ? s.sessionId : null,
        coffreId: s.destination === 'COFFRE' ? s.coffreId : null, observations: s.libelle.trim() || null,
        compteSpecialId: d.compte.id }).subscribe({
        next: (a) => fini(`Apport ${a.numero} enregistre : il entre dans la tresorerie et dans le compte.`),
        error: (e) => this.echec(e)
      });
    } else {
      this.service.ecrire(d.compte.id, s.associeId === null ? 'AFFECTATION' : 'OUVERTURE', s.associeId, Number(s.montant),
        s.libelle.trim() || null).subscribe({
        next: () => fini('Argent ajoute au compte.'),
        error: (e) => this.echec(e)
      });
    }
  }

  annulable(m: MouvementCompte): boolean {
    return this.estAdmin && !!m.ecritureId && !m.annule && (m.type === 'OUVERTURE' || m.type === 'AFFECTATION');
  }

  demanderAnnulation(m: MouvementCompte): void {
    this.erreurSaisie.set(null);
    this.annulation.set({ mouvement: m, motif: '' });
  }

  confirmerAnnulation(): void {
    const a = this.annulation();
    const d = this.detail();
    if (!a || !d || !a.mouvement.ecritureId || this.envoi()) {
      return;
    }
    if (!a.motif.trim()) {
      this.erreurSaisie.set("Indiquez le motif de l'annulation.");
      return;
    }
    this.envoi.set(true);
    this.service.annulerEcriture(d.compte.id, a.mouvement.ecritureId, a.motif.trim()).subscribe({
      next: (nouveau) => {
        this.envoi.set(false);
        this.annulation.set(null);
        this.detail.set(nouveau);
        this.succes.set(`Ecriture ${a.mouvement.reference} annulee.`);
        this.charger();
      },
      error: (e) => this.echec(e)
    });
  }

  // ------------------------------------------------------------ retraits

  /** Ce que le financeur peut retirer maintenant : son avoir, dans la limite du solde. */
  maximumRetrait(p: PartFinanceur): number {
    const solde = this.detail()?.compte.situation.solde ?? 0;
    return Math.max(0, Math.min(p.avoir, solde));
  }

  demanderRetrait(p: PartFinanceur, type: TypeRetrait): void {
    this.erreurSaisie.set(null);
    this.saisieRetrait.set({ part: p, type, montant: null, motif: '' });
  }

  enregistrerRetrait(): void {
    const s = this.saisieRetrait();
    const d = this.detail();
    if (!s || !d || !s.part.associeId || this.envoi()) {
      return;
    }
    if (s.type === 'RETRAIT' && !(Number(s.montant) > 0)) {
      this.erreurSaisie.set('Indiquez le montant du retrait.');
      return;
    }
    this.envoi.set(true);
    this.service.demanderRetrait(d.compte.id, s.part.associeId, s.type, s.type === 'RETRAIT' ? Number(s.montant) : null,
      s.motif.trim() || null).subscribe({
      next: (r) => {
        this.envoi.set(false);
        this.saisieRetrait.set(null);
        this.succes.set(`Demande ${r.numero} enregistree : l'administrateur la valide avec le versement.`);
        this.ouvrir(d.compte.id);
      },
      error: (e) => this.echec(e)
    });
  }

  valider(r: RetraitCompte): void {
    this.erreurSaisie.set(null);
    this.service.formulaireVersement().subscribe({
      next: (f) => {
        this.formulaireVersement.set(f);
        this.saisieVersement.set({ retrait: r, source: 'BANQUE', coffreId: f.coffres.length === 1 ? f.coffres[0].id : null,
          banque: '', reference: '', dateVersement: datesDePeriode('AUJOURDHUI').du });
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Ouverture du formulaire impossible.')
    });
  }

  enregistrerVersement(): void {
    const s = this.saisieVersement();
    const d = this.detail();
    if (!s || !d || this.envoi()) {
      return;
    }
    if (!s.reference.trim()) {
      this.erreurSaisie.set('Indiquez la reference du versement (bordereau, virement, recu).');
      return;
    }
    if (s.source === 'COFFRE' && !s.coffreId) {
      this.erreurSaisie.set("Choisissez le coffre d'ou sortent les especes.");
      return;
    }
    this.envoi.set(true);
    this.service.validerRetrait(s.retrait.id, { source: s.source, coffreId: s.source === 'COFFRE' ? s.coffreId : null,
      banque: s.banque.trim() || null, reference: s.reference.trim(), dateVersement: s.dateVersement }).subscribe({
      next: (r) => {
        this.envoi.set(false);
        this.saisieVersement.set(null);
        this.succes.set(`${r.typeLibelle} ${r.numero} valide : ${(r.montant ?? 0).toLocaleString('fr-FR')} F verses a ${r.associeNom}.`);
        this.charger();
      },
      error: (e) => this.echec(e)
    });
  }

  demanderMotif(r: RetraitCompte, action: 'refus' | 'annulation'): void {
    this.erreurSaisie.set(null);
    this.saisieMotif.set({ retrait: r, action, motif: '' });
  }

  confirmerMotif(): void {
    const s = this.saisieMotif();
    const d = this.detail();
    if (!s || !d || this.envoi()) {
      return;
    }
    if (!s.motif.trim()) {
      this.erreurSaisie.set('Indiquez le motif.');
      return;
    }
    this.envoi.set(true);
    const appel = s.action === 'refus'
      ? this.service.refuserRetrait(s.retrait.id, s.motif.trim())
      : this.service.annulerRetrait(s.retrait.id, s.motif.trim());
    appel.subscribe({
      next: (r) => {
        this.envoi.set(false);
        this.saisieMotif.set(null);
        this.succes.set(`${r.typeLibelle} ${r.numero} ${s.action === 'refus' ? 'refuse' : 'annule'}.`);
        this.charger();
      },
      error: (e) => this.echec(e)
    });
  }

  private echec(e: { error?: { message?: string } }): void {
    this.envoi.set(false);
    this.erreurSaisie.set(e?.error?.message ?? 'Enregistrement impossible.');
  }
}
