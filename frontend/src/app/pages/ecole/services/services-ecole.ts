import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { AbonnementService, Inscription, ServiceEcole, TYPES_SERVICE } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { ChampMontant } from '../../../shared/champ-montant';
import { Modale } from '../../../shared/modale';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Cantine, transport et autres services : tarif, places et eleves abonnes. */
@Component({
  selector: 'app-services-ecole',
  imports: [FormsModule, DecimalPipe, DatePipe, ChampMontant, Modale, ChoixEcole],
  templateUrl: './services-ecole.html',
  styleUrl: '../_ecole.scss',
  styles: 'tr.selection td { background: #e8f1fb; }'
})
export class ServicesEcolePage {
  private readonly api = inject(EcoleService);
  readonly ctx = inject(ContexteEcole);
  readonly admin = inject(AuthService).aRole('ADMIN');
  readonly types = TYPES_SERVICE;
  readonly libelleType = (t: string) => TYPES_SERVICE.find((x) => x.code === t)?.libelle ?? t;
  readonly aujourdhui = new Date().toLocaleDateString('sv-SE');

  readonly services = signal<ServiceEcole[]>([]);
  readonly choisi = signal<ServiceEcole | null>(null);
  readonly abonnements = signal<AbonnementService[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);

  readonly serviceOuvert = signal(false);
  readonly ficheService = signal<ServiceEcole | null>(null);
  service = this.serviceVide();

  readonly abonnementOuvert = signal(false);
  readonly ficheAbonnement = signal<AbonnementService | null>(null);
  private readonly inscriptions = signal<Inscription[]>([]);
  readonly disponibles = computed(() => {
    const pris = new Set(this.abonnements().map((a) => a.inscriptionId));
    return this.inscriptions().filter((i) => i.statut === 'ACTIVE' && !pris.has(i.id));
  });
  abonnement = this.abonnementVide();

  private serviceVide() {
    return { type: 'CANTINE', nom: '', details: '', montant: null as number | null, mensuel: true, capacite: null as number | null, actif: true };
  }

  private abonnementVide() {
    return { inscriptionId: null as number | null, debut: this.aujourdhui, fin: this.ctx.annee()?.fin ?? '', arret: '' };
  }

  charger(): void {
    const e = this.ctx.etablissement();
    if (!e) {
      this.services.set([]);
      this.choisi.set(null);
      return;
    }
    this.api.services(e.id).subscribe({
      next: (l) => {
        this.services.set(l);
        const garde = l.find((s) => s.id === this.choisi()?.id) ?? l[0] ?? null;
        garde ? this.choisir(garde) : this.choisi.set(null);
      },
      error: (x) => this.erreur.set(x?.error?.message ?? 'Chargement impossible.')
    });
  }

  choisir(s: ServiceEcole): void {
    if (this.choisi()?.id !== s.id) {
      this.abonnements.set([]);
    }
    this.choisi.set(s);
    this.api.abonnements(s.id).subscribe((l) => this.choisi()?.id === s.id && this.abonnements.set(l));
  }

  ouvrirService(s: ServiceEcole | null): void {
    this.ficheService.set(s);
    this.erreurFormulaire.set(null);
    this.service = s ? { type: s.type, nom: s.nom, details: s.details ?? '', montant: s.montant, mensuel: s.mensuel, capacite: s.capacite, actif: s.actif } : this.serviceVide();
    this.serviceOuvert.set(true);
  }

  enregistrerService(): void {
    const s = this.service;
    this.api.enregistrerService(this.ficheService()?.id ?? null, { ...s, etablissementId: this.ctx.etablissement()!.id, montant: s.montant ?? 0,
      capacite: s.capacite || null, details: s.details.trim() || null }).subscribe({
      next: () => {
        this.serviceOuvert.set(false);
        this.charger();
      },
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  ouvrirAbonnement(a: AbonnementService | null): void {
    this.ficheAbonnement.set(a);
    this.erreurFormulaire.set(null);
    this.abonnement = a ? { inscriptionId: a.inscriptionId, debut: a.debut, fin: a.fin, arret: a.arret ?? '' } : this.abonnementVide();
    this.abonnementOuvert.set(true);
    if (!a) {
      this.api.inscriptions({ anneeId: this.ctx.anneeId() }).subscribe((l) => this.inscriptions.set(l));
    }
  }

  abonner(): void {
    this.api.abonner(this.ficheAbonnement()?.id ?? null, { ...this.abonnement, serviceId: this.choisi()!.id, arret: this.abonnement.arret.trim() || null }).subscribe({
      next: () => this.fermerAbonnement(),
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  supprimerAbonnement(): void {
    this.api.supprimerAbonnement(this.ficheAbonnement()!.id).subscribe({
      next: () => this.fermerAbonnement(),
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Suppression impossible.')
    });
  }

  private fermerAbonnement(): void {
    this.abonnementOuvert.set(false);
    this.charger();
  }
}
