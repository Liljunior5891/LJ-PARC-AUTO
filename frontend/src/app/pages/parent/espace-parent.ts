import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { BulletinEcole, Inscription, JOURS, PaiementEnLigne, PaiementScolarite, ProfilParent, SuiviEnfant } from '../../core/models/ecole';
import { EspaceParentService } from '../../core/services/espace-parent.service';
import { ChampMontant } from '../../shared/champ-montant';
import { imprimerBulletinsEcole } from '../../shared/documents-ecole';

/** Espace parent : connexion par telephone, puis le suivi de chaque enfant. */
@Component({
  selector: 'app-espace-parent',
  imports: [FormsModule, DecimalPipe, DatePipe, ChampMontant],
  templateUrl: './espace-parent.html',
  styleUrls: ['../eleve/_eleve.scss', './espace-parent.scss']
})
export class EspaceParent implements OnInit, OnDestroy {
  private readonly service = inject(EspaceParentService);
  private readonly route = inject(ActivatedRoute);
  readonly jours = JOURS;

  // --- connexion
  code = '';
  telephone = '';
  motDePasse = '';
  readonly nomEtablissement = signal<string | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly enCours = signal(false);

  // --- espace
  readonly profil = signal<ProfilParent | null>(null);
  readonly enfantId = signal<number | null>(null);
  readonly suivi = signal<SuiviEnfant | null>(null);
  readonly paiements = signal<PaiementScolarite[]>([]);
  readonly bulletin = signal<BulletinEcole | null>(null);
  readonly onglet = signal<'scolarite' | 'bulletins' | 'absences' | 'cahier' | 'edt'>('bulletins');
  nouveau = '';
  actuel = '';

  // --- paiement par mobile money
  readonly enligne = signal<{ inscriptionId: number; montant: number | null; reseau: string; telephone: string } | null>(null);
  readonly demande = signal<PaiementEnLigne | null>(null);
  private minuterie: ReturnType<typeof setInterval> | null = null;

  ngOnInit(): void {
    this.code = this.route.snapshot.queryParamMap.get('code') ?? this.service.dernierCode;
    if (this.code) {
      this.verifierCode();
    }
    if (this.service.jeton) {
      this.service.moi().subscribe({ next: (p) => this.ouvrir(p), error: () => this.service.oublier() });
    }
  }

  verifierCode(): void {
    if (!this.code.trim()) {
      return;
    }
    this.service.etablissement(this.code).subscribe({
      next: (e) => this.nomEtablissement.set(e.nom),
      error: () => this.nomEtablissement.set(null)
    });
  }

  connecter(): void {
    this.enCours.set(true);
    this.erreur.set(null);
    this.service.connecter(this.code, this.telephone, this.motDePasse).subscribe({
      next: (o) => {
        this.enCours.set(false);
        this.actuel = this.motDePasse;
        this.motDePasse = '';
        this.ouvrir(o.parent);
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Connexion impossible.');
      }
    });
  }

  private ouvrir(p: ProfilParent): void {
    this.profil.set(p);
    if (p.enfants.length && !p.motDePasseAChanger) {
      this.choisir(p.enfants[0].id);
    }
  }

  changerMotDePasse(): void {
    this.erreur.set(null);
    this.service.changerMotDePasse(this.actuel, this.nouveau).subscribe({
      next: (p) => {
        this.nouveau = '';
        this.ouvrir(p);
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Changement impossible.')
    });
  }

  choisir(id: number): void {
    this.enfantId.set(id);
    this.bulletin.set(null);
    this.fermerPaiement();
    this.actualiser(id);
  }

  private actualiser(id: number): void {
    this.service.suivi(id).subscribe({
      next: (s) => this.suivi.set(s),
      error: (e) => this.erreurSession(e)
    });
    this.service.paiements(id).subscribe({ next: (l) => this.paiements.set(l), error: () => this.paiements.set([]) });
  }

  ouvrirPaiement(i: Inscription): void {
    this.demande.set(null);
    this.enligne.set({ inscriptionId: i.id, montant: i.situation.enRetard || i.situation.reste, reseau: 'FLOOZ', telephone: this.profil()?.telephone ?? '' });
  }

  payer(): void {
    const p = this.enligne();
    const eleve = this.enfantId();
    if (!p?.montant || !eleve || this.enCours()) {
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    this.service.payer(eleve, { ...p, montant: p.montant }).subscribe({
      next: (d) => {
        this.enCours.set(false);
        this.demande.set(d);
        // Le paiement se confirme sur le telephone du parent : on relit l'etat en attendant.
        this.minuterie = setInterval(() => this.relirePaiement(eleve), 6000);
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreurSession(e);
      }
    });
  }

  private relirePaiement(eleve: number): void {
    this.service.suivrePaiement(this.demande()!.identifiant).subscribe((d) => {
      if (this.demande()?.identifiant !== d.identifiant) {
        return;
      }
      this.demande.set(d);
      if (d.statut !== 'ATTENTE') {
        this.arreterSuivi();
      }
      if (d.statut === 'PAYE') {
        this.actualiser(eleve);
      }
    });
  }

  private arreterSuivi(): void {
    if (this.minuterie) {
      clearInterval(this.minuterie);
      this.minuterie = null;
    }
  }

  private fermerPaiement(): void {
    this.arreterSuivi();
    this.enligne.set(null);
    this.demande.set(null);
  }

  ngOnDestroy(): void {
    this.arreterSuivi();
  }

  ouvrirBulletin(periodeId: number): void {
    this.service.bulletin(this.enfantId()!, periodeId).subscribe({
      next: (b) => this.bulletin.set(b),
      error: (e) => this.erreurSession(e)
    });
  }

  imprimer(): void {
    const b = this.bulletin();
    if (b) {
      imprimerBulletinsEcole([b]);
    }
  }

  coursDu(jour: number) {
    return (this.suivi()?.emploiDuTemps ?? []).filter((c) => c.jour === jour);
  }

  deconnecter(): void {
    this.fermerPaiement();
    this.service.deconnecter();
    this.profil.set(null);
    this.suivi.set(null);
  }

  private erreurSession(e: { status?: number; error?: { message?: string } }): void {
    if (e?.status === 401) {
      this.service.oublier();
      this.profil.set(null);
      this.erreur.set('Votre session a expiré : reconnectez-vous.');
      return;
    }
    this.erreur.set(e?.error?.message ?? 'Chargement impossible.');
  }
}
