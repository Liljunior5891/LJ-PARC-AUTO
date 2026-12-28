import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { VALIDATION_FORMULAIRE } from '../../../shared/validation-formulaire';
import { CompteAgence, CreditAgence, RemboursementCredit, TypeCredit } from '../../../core/models/agences';
import { DroitsAgencesService } from '../../../core/services/droits-agences.service';
import { SoldesAgencesService } from '../../../core/services/soldes-agences.service';
import { CreditsAgencesService } from '../../../core/services/credits-agences.service';
import { Modale } from '../../../shared/modale';
import { SaisieNombre } from '../../../shared/saisie-nombre';
import { ChampMontant } from '../../../shared/champ-montant';

type Nature = 'emprunt' | 'dette' | 'avance';
type OngletType = 'TOUS' | 'DOIT' | 'DETTE' | 'AVANCE';

const TYPES: { code: TypeCredit; libelle: string; aide: string; nature: Nature }[] = [
  { code: 'EMPRUNT', libelle: 'Crédit reçu', nature: 'emprunt', aide: 'Un prêt reçu : l\'argent entre au compte choisi. Ce n\'est pas un revenu.' },
  { code: 'DETTE', libelle: 'Dette', nature: 'dette', aide: 'Une somme due sans entrée d\'argent (achat à crédit...). Compte facultatif.' },
  { code: 'AVANCE', libelle: 'Avance accordée', nature: 'avance', aide: 'Argent prête par l\'agence : il sort du compte et doit revenir.' }
];

const JOUR = 86_400_000;

/** Date du jour au format AAAA-MM-JJ (heure locale). */
function aujourdhui(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** Meme jour, n mois plus tard (ramene au dernier jour d'un mois plus court). */
function plusMois(iso: string, mois: number): string {
  const [a, m, j] = iso.split('-').map(Number);
  const fin = new Date(a, m - 1 + mois + 1, 0).getDate();
  const d = new Date(a, m - 1 + mois, Math.min(j, fin));
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/**
 * Credits, dettes, apports et avances des agences : solde restant,
 * echeancier, remboursements (le capital n'est pas une charge, les interets
 * et frais financiers le sont) et alerte des echeances proches ou depassees.
 */
@Component({
  selector: 'app-credits-agences',
  imports: [...VALIDATION_FORMULAIRE, ChampMontant, SaisieNombre, DatePipe, DecimalPipe, FormsModule, Modale],
  templateUrl: './credits-agences.html',
  styleUrl: './credits-agences.scss'
})
export class CreditsAgences implements OnInit {
  readonly serviceDroits = inject(DroitsAgencesService);
  private readonly serviceSoldes = inject(SoldesAgencesService);
  private readonly serviceCredits = inject(CreditsAgencesService);
  readonly types = TYPES;
  readonly ongletsType: { code: OngletType; libelle: string }[] = [
    { code: 'TOUS', libelle: 'Tout' }, { code: 'DOIT', libelle: 'Crédits reçus' },
    { code: 'DETTE', libelle: 'Dettes' }, { code: 'AVANCE', libelle: 'Avances accordées' }
  ];
  readonly statuts = [{ code: 'EN_COURS', libelle: 'En cours' }, { code: 'SOLDE', libelle: 'Soldes' }, { code: '', libelle: 'Tous' }];

  readonly credits = signal<CreditAgence[]>([]);
  readonly comptes = signal<CompteAgence[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly erreurModale = signal<string | null>(null);
  readonly agences = computed(() => (this.serviceDroits.moi()?.agences ?? []).filter((a) => a.actif));
  agenceId: number | null = null;
  filtreStatut = 'EN_COURS';

  readonly typeFiltre = signal<OngletType>('TOUS');
  readonly recherche = signal('');

  private readonly enCours = computed(() => this.credits().filter((c) => c.statut === 'EN_COURS'));
  readonly totalDettes = computed(() => this.enCours().filter((c) => c.dette && c.remboursable)
    .reduce((s, c) => s + c.capitalRestant, 0));
  readonly nbDettes = computed(() => this.enCours().filter((c) => c.dette && c.remboursable).length);
  readonly totalCreances = computed(() => this.enCours().filter((c) => !c.dette).reduce((s, c) => s + c.capitalRestant, 0));
  readonly nbCreances = computed(() => this.enCours().filter((c) => !c.dette).length);
  readonly totalRembourse = computed(() => this.credits().reduce((s, c) => s + c.capitalRembourse, 0));
  /** Echeances depassees et pas encore couvertes par les remboursements. */
  readonly retards = computed(() => {
    let nombre = 0;
    let montant = 0;
    const jour = aujourdhui();
    for (const c of this.enCours()) {
      for (const e of this.etatsEcheancier(c)) {
        if (e.reste > 0 && e.datePrevue < jour) {
          nombre++;
          montant += e.reste;
        }
      }
    }
    return { nombre, montant };
  });
  readonly prochaines = computed(() => this.enCours().filter((c) => this.etatEcheance(c) === 'proche').length);

  readonly compteParType = computed(() => {
    const l = this.credits();
    return {
      TOUS: l.length, DOIT: l.filter((c) => this.nature(c) === 'emprunt').length,
      DETTE: l.filter((c) => this.nature(c) === 'dette').length, AVANCE: l.filter((c) => this.nature(c) === 'avance').length
    } as Record<OngletType, number>;
  });

  readonly affiches = computed(() => {
    const t = this.typeFiltre();
    const q = this.recherche().trim().toLowerCase();
    const voulue: Nature | null = t === 'DOIT' ? 'emprunt' : t === 'DETTE' ? 'dette' : t === 'AVANCE' ? 'avance' : null;
    return this.credits()
      .filter((c) => !voulue || this.nature(c) === voulue)
      .filter((c) => !q || [c.tiersNom, c.libelle, c.numero, c.tiersTelephone ?? ''].some((v) => v.toLowerCase().includes(q)))
      // Les retards d'abord, puis l'echeance la plus proche ; les soldes a la fin.
      .sort((a, b) => (a.statut === 'SOLDE' ? 1 : 0) - (b.statut === 'SOLDE' ? 1 : 0)
        || Number(b.enRetard) - Number(a.enRetard)
        || (a.prochaineEcheance ?? '9999').localeCompare(b.prochaineEcheance ?? '9999'));
  });

  readonly saisie = signal(false);
  f = this.vide();
  echeances: { datePrevue: string; montant: number | null }[] = [];
  nbMensualites: number | null = null;
  premiereMensualite = '';
  readonly fiche = signal<CreditAgence | null>(null);
  readonly remboursement = signal<CreditAgence | null>(null);
  fr = { capital: null as number | null, interets: null as number | null, compteId: null as number | null, observations: '' };
  readonly aAnnuler = signal<RemboursementCredit | null>(null);
  motif = '';

  ngOnInit(): void {
    this.serviceDroits.chargerMoi().subscribe({
      next: (m) => {
        this.agenceId = m.agences.find((a) => a.actif)?.id ?? null;
        this.chargerComptes();
        this.charger();
      }
    });
  }

  charger(): void {
    this.serviceCredits.credits(this.agenceId, this.filtreStatut || undefined).subscribe({
      next: (c) => this.credits.set(c),
      error: (e) => this.erreur.set(this.message(e, 'Chargement des crédits impossible.'))
    });
  }

  changerAgence(): void {
    this.chargerComptes();
    this.charger();
  }

  private chargerComptes(): void {
    if (!this.agenceId) {
      return;
    }
    this.serviceSoldes.soldes(this.agenceId).subscribe({
      next: (e) => this.comptes.set((e.agences[0]?.comptes ?? []).filter((c) => c.actif && c.type !== 'CAISSE_CAISSIER'))
    });
  }

  choisirType(t: OngletType): void {
    this.typeFiltre.set(t);
  }

  /** Credit recu ou apport (l'argent est entre), dette sans argent, avance accordee par l'agence. */
  nature(c: CreditAgence): Nature {
    return !c.dette ? 'avance' : c.type === 'DETTE' ? 'dette' : 'emprunt';
  }

  progression(c: CreditAgence): number {
    return c.montantInitial > 0 ? Math.min(100, Math.round((c.capitalRembourse / c.montantInitial) * 100)) : 0;
  }

  private joursAvant(iso: string): number {
    return Math.round((Date.parse(iso) - Date.parse(aujourdhui())) / JOUR);
  }

  /** Prochaine echeance : depassee, dans les 7 jours, plus tard, ou aucune. */
  etatEcheance(c: CreditAgence): 'retard' | 'proche' | 'avenir' | 'aucune' {
    if (c.statut !== 'EN_COURS' || !c.prochaineEcheance) {
      return 'aucune';
    }
    if (c.enRetard) {
      return 'retard';
    }
    return this.joursAvant(c.prochaineEcheance) <= 7 ? 'proche' : 'avenir';
  }

  libelleEcheance(c: CreditAgence): string {
    if (!c.prochaineEcheance) {
      return '';
    }
    const jours = this.joursAvant(c.prochaineEcheance);
    if (jours < 0) {
      return `En retard de ${-jours} j`;
    }
    return jours === 0 ? 'Aujourd\'hui' : jours === 1 ? 'Demain' : `Dans ${jours} j`;
  }

  /** Chaque echeance, couverte dans l'ordre par le capital deja rembourse. */
  etatsEcheancier(c: CreditAgence): { datePrevue: string; montant: number; reste: number; etat: 'payee' | 'partielle' | 'retard' | 'avenir' }[] {
    let couvert = c.capitalRembourse;
    const jour = aujourdhui();
    return [...c.echeances].sort((a, b) => a.datePrevue.localeCompare(b.datePrevue)).map((e) => {
      const paye = Math.min(e.montant, Math.max(0, couvert));
      couvert -= paye;
      const reste = e.montant - paye;
      const etat = reste === 0 ? 'payee' : paye > 0 ? 'partielle' : e.datePrevue < jour ? 'retard' : 'avenir';
      return { datePrevue: e.datePrevue, montant: e.montant, reste, etat };
    });
  }

  /** Ce que l'enregistrement fera sur le compte choisi. */
  effetCompte(): { texte: string; sortie: boolean } | null {
    const f = this.f;
    if (!f.montant) {
      return null;
    }
    const montant = Math.round(f.montant);
    const m = montant.toLocaleString('fr-FR');
    const compte = this.comptes().find((c) => c.id === f.compteId);
    if (!compte) {
      return f.type === 'DETTE' ? { texte: `La dette de ${m} F est notée, sans mouvement d'argent.`, sortie: false } : null;
    }
    return f.type === 'AVANCE'
      ? { texte: `${m} F sortent de ${compte.libelle} (solde après : ${(compte.solde - montant).toLocaleString('fr-FR')} F).`, sortie: true }
      : { texte: `${m} F entrent sur ${compte.libelle} (solde après : ${(compte.solde + montant).toLocaleString('fr-FR')} F).`, sortie: false };
  }

  totalEcheancier(): number {
    return this.echeances.reduce((s, e) => s + Math.round(e.montant ?? 0), 0);
  }

  ecartEcheancier(): number {
    return this.f.montant ? Math.round(this.f.montant) - this.totalEcheancier() : 0;
  }

  /** Mensualites egales ; l'arrondi va sur la derniere. */
  repartir(): void {
    const n = Math.max(1, Math.min(120, Math.floor(this.nbMensualites ?? 0)));
    const total = Math.round(this.f.montant ?? 0);
    if (!total || !this.premiereMensualite) {
      return;
    }
    const part = Math.floor(total / n);
    this.echeances = Array.from({ length: n }, (_, i) => ({
      datePrevue: plusMois(this.premiereMensualite, i), montant: i === n - 1 ? total - part * (n - 1) : part
    }));
    this.f.dateEcheance = this.echeances[n - 1].datePrevue;
  }

  // --------------------------------------------------------------- saisie
  nouveau(): void {
    this.f = this.vide();
    this.f.compteId = this.comptes().find((c) => c.type === 'CAISSE_GENERALE')?.id ?? null;
    this.echeances = [];
    this.nbMensualites = null;
    this.premiereMensualite = plusMois(aujourdhui(), 1);
    this.erreurModale.set(null);
    this.saisie.set(true);
  }

  ajouterEcheance(): void {
    this.echeances = [...this.echeances, { datePrevue: '', montant: null }];
  }

  retirerEcheance(i: number): void {
    this.echeances = this.echeances.filter((_, j) => j !== i);
  }

  enregistrer(): void {
    const f = this.f;
    if (!this.agenceId || !f.libelle.trim() || !f.tiersNom.trim() || !f.montant) {
      return;
    }
    this.serviceCredits.creerCredit({
      agenceId: this.agenceId, type: f.type, libelle: f.libelle.trim(), tiersNom: f.tiersNom.trim(),
      tiersTelephone: f.tiersTelephone.trim() || undefined, montant: Math.round(f.montant), dateDebut: f.dateDebut || undefined,
      dateEcheance: f.dateEcheance || undefined, tauxInteret: f.tauxInteret, compteId: f.compteId,
      remboursable: f.remboursable, observations: f.observations.trim() || undefined,
      echeances: this.echeances.filter((e) => e.datePrevue && e.montant).map((e) => ({ datePrevue: e.datePrevue, montant: Math.round(e.montant!) }))
    }).subscribe({
      next: (c) => {
        this.saisie.set(false);
        this.succes.set(`${c.numero} enregistré : ${c.typeLibelle.toLowerCase()} de ${c.montantInitial.toLocaleString('fr-FR')} F.`);
        this.charger();
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Enregistrement impossible.'))
    });
  }

  // -------------------------------------------------------- remboursements
  demanderRemboursement(c: CreditAgence): void {
    this.fr = { capital: c.montantProchaineEcheance || null, interets: null, compteId: c.compteId ?? this.comptes()[0]?.id ?? null, observations: '' };
    this.erreurModale.set(null);
    this.remboursement.set(c);
  }

  rembourser(): void {
    const c = this.remboursement();
    if (!c || this.fr.compteId == null) {
      return;
    }
    this.serviceCredits.rembourserCredit(c.id, {
      capital: Math.round(this.fr.capital ?? 0), interets: Math.round(this.fr.interets ?? 0), compteId: this.fr.compteId,
      observations: this.fr.observations.trim() || undefined
    }).subscribe({
      next: (r) => {
        this.remboursement.set(null);
        this.fiche.set(this.fiche() ? r : null);
        this.succes.set(r.statut === 'SOLDE' ? `${r.numero} est solde.` : `Remboursement enregistré : reste ${r.capitalRestant.toLocaleString('fr-FR')} F.`);
        this.charger();
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Remboursement impossible.'))
    });
  }

  demanderAnnulation(r: RemboursementCredit): void {
    this.motif = '';
    this.erreurModale.set(null);
    this.aAnnuler.set(r);
  }

  annulerRemboursement(): void {
    const r = this.aAnnuler();
    if (!r || !this.motif.trim()) {
      return;
    }
    this.serviceCredits.annulerRemboursement(r.id, this.motif.trim()).subscribe({
      next: (c) => {
        this.aAnnuler.set(null);
        this.fiche.set(c);
        this.charger();
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Annulation impossible.'))
    });
  }

  private vide() {
    return {
      type: 'EMPRUNT' as TypeCredit, libelle: '', tiersNom: '', tiersTelephone: '', montant: null as number | null,
      dateDebut: aujourdhui(), dateEcheance: '', tauxInteret: null as number | null,
      compteId: null as number | null, remboursable: true, observations: ''
    };
  }

  private message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
