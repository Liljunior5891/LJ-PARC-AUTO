import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  LIBELLES_STATUT_RETRAIT,
  MonCompteFinance,
  RetraitCompte,
  TypeRetrait
} from '../../../core/models/comptes-speciaux';
import { ComptesSpeciauxService } from '../../../core/services/comptes-speciaux.service';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { IconeTrait } from '../../../shared/icone-trait';
import { Modale } from '../../../shared/modale';
import { datesDePeriode } from '../../../shared/periodes';
import { SaisieNombre } from '../../../shared/saisie-nombre';

interface SaisieDemande { compte: MonCompteFinance; type: TypeRetrait; montant: number | null; motif: string; }
interface SaisieAnnulation { retrait: RetraitCompte; motif: string; }

/**
 * Espace de l'associe financeur : les comptes speciaux qu'il finance, sa part du
 * capital, ses produits (stock, ventes, marge, pertes), les commandes en attente,
 * le releve du compte et ses retraits, qu'il demande lui-meme.
 */
@Component({
  selector: 'app-mes-produits-finances-pdv',
  imports: [IconeTrait, RouterLink, SaisieNombre, DatePipe, DecimalPipe, FormsModule, Modale, FiltrePeriode],
  templateUrl: './mes-produits-finances.html',
  styleUrl: '../comptes-speciaux/comptes-speciaux.scss'
})
export class MesProduitsFinancesPdv implements OnInit {
  private readonly service = inject(ComptesSpeciauxService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  /** Affiche dans l'onglet de « Mon compte » : sans le titre de page. */
  readonly integre = input(false);

  readonly libellesRetrait = LIBELLES_STATUT_RETRAIT;
  readonly filtre = { ...datesDePeriode('CE_MOIS') };
  readonly comptes = signal<MonCompteFinance[]>([]);
  readonly choisi = signal<number | null>(null);
  readonly chargement = signal(false);
  readonly envoi = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly erreurSaisie = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly saisieDemande = signal<SaisieDemande | null>(null);
  readonly saisieAnnulation = signal<SaisieAnnulation | null>(null);

  readonly compte = computed(() => this.comptes().find((c) => c.compte.id === this.choisi()) ?? this.comptes()[0] ?? null);
  readonly idAffiche = computed(() => this.compte()?.compte.id ?? null);
  readonly totaux = computed(() => this.comptes().reduce((t, c) => ({
    avoir: t.avoir + c.maPart.avoir,
    apporte: t.apporte + c.maPart.apporte,
    disponible: t.disponible + c.maximumRetrait
  }), { avoir: 0, apporte: 0, disponible: 0 }));
  ngOnInit(): void {
    const q = this.route.snapshot.queryParamMap;
    if (q.get('du') && q.get('au')) {
      this.filtre.du = q.get('du')!;
      this.filtre.au = q.get('au')!;
    }
    this.charger();
  }

  charger(): void {
    if (!this.filtre.du || !this.filtre.au) {
      return;
    }
    const debut = new Date(`${this.filtre.du}T00:00:00`);
    const fin = new Date(`${this.filtre.au}T00:00:00`);
    fin.setDate(fin.getDate() + 1);
    // La periode va dans l'adresse : elle suit entre la liste et le detail, et au retour.
    void this.router.navigate([], { relativeTo: this.route, queryParams: { du: this.filtre.du, au: this.filtre.au },
      queryParamsHandling: 'merge', replaceUrl: true });
    this.chargement.set(true);
    this.erreur.set(null);
    this.service.mesComptes(debut.toISOString(), fin.toISOString()).subscribe({
      next: (c) => {
        this.comptes.set(c);
        this.chargement.set(false);
      },
      error: (e) => {
        this.chargement.set(false);
        this.erreur.set(e?.error?.message ?? 'Chargement impossible.');
      }
    });
  }

  choisir(id: number): void {
    this.choisi.set(id);
  }

  demander(c: MonCompteFinance, type: TypeRetrait): void {
    this.erreurSaisie.set(null);
    this.succes.set(null);
    this.saisieDemande.set({ compte: c, type, montant: null, motif: '' });
  }

  envoyerDemande(): void {
    const s = this.saisieDemande();
    if (!s || this.envoi()) {
      return;
    }
    if (s.type === 'RETRAIT' && !(Number(s.montant) > 0)) {
      this.erreurSaisie.set('Indiquez le montant voulu.');
      return;
    }
    this.envoi.set(true);
    this.service.demanderMonRetrait(s.compte.compte.id, s.type, s.type === 'RETRAIT' ? Number(s.montant) : null,
      s.motif.trim() || null).subscribe({
      next: (r) => {
        this.envoi.set(false);
        this.saisieDemande.set(null);
        this.succes.set(`Demande ${r.numero} envoyee : l'administrateur la valide avec le versement.`);
        this.charger();
      },
      error: (e) => this.echec(e)
    });
  }

  annuler(r: RetraitCompte): void {
    this.erreurSaisie.set(null);
    this.saisieAnnulation.set({ retrait: r, motif: '' });
  }

  confirmerAnnulation(): void {
    const s = this.saisieAnnulation();
    if (!s || this.envoi()) {
      return;
    }
    if (!s.motif.trim()) {
      this.erreurSaisie.set('Indiquez le motif.');
      return;
    }
    this.envoi.set(true);
    this.service.annulerMaDemande(s.retrait.id, s.motif.trim()).subscribe({
      next: (r) => {
        this.envoi.set(false);
        this.saisieAnnulation.set(null);
        this.succes.set(`Demande ${r.numero} annulee.`);
        this.charger();
      },
      error: (e) => this.echec(e)
    });
  }

  private echec(e: { error?: { message?: string } }): void {
    this.envoi.set(false);
    this.erreurSaisie.set(e?.error?.message ?? 'Operation impossible.');
  }
}
