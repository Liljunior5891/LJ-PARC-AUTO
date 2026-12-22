import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { BulletinEcole, JOURS, PaiementScolarite, ProfilParent, SuiviEnfant } from '../../core/models/ecole';
import { EspaceParentService } from '../../core/services/espace-parent.service';
import { imprimerBulletinsEcole } from '../../shared/documents-ecole';

/** Espace parent : connexion par telephone, puis le suivi de chaque enfant. */
@Component({
  selector: 'app-espace-parent',
  imports: [FormsModule, DecimalPipe, DatePipe],
  templateUrl: './espace-parent.html',
  styleUrls: ['../eleve/_eleve.scss', './espace-parent.scss']
})
export class EspaceParent implements OnInit {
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
  readonly onglet = signal<'scolarite' | 'bulletins' | 'absences' | 'edt'>('bulletins');
  nouveau = '';
  actuel = '';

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
    this.service.suivi(id).subscribe({
      next: (s) => this.suivi.set(s),
      error: (e) => this.erreurSession(e)
    });
    this.service.paiements(id).subscribe({ next: (l) => this.paiements.set(l), error: () => this.paiements.set([]) });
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
