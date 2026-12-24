import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Inscription, LigneCertificat, TYPES_CERTIFICAT } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { imprimerCertificat } from '../../../shared/documents-ecole';
import { Modale } from '../../../shared/modale';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Registre des documents delivres aux familles pendant l'annee. */
@Component({
  selector: 'app-certificats-ecole',
  imports: [FormsModule, DatePipe, Modale, ChoixEcole],
  templateUrl: './certificats-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class CertificatsEcole {
  private readonly service = inject(EcoleService);
  readonly ctx = inject(ContexteEcole);
  readonly types = TYPES_CERTIFICAT;
  readonly libelle = (t: string) => TYPES_CERTIFICAT.find((x) => x.code === t)?.libelle ?? t;
  readonly liste = signal<LigneCertificat[]>([]);
  readonly recherche = signal('');
  readonly erreur = signal<string | null>(null);
  readonly filtree = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return this.liste().filter((d) => !q || `${d.numero} ${d.eleve} ${d.matricule}`.toLowerCase().includes(q));
  });

  readonly ouvert = signal(false);
  readonly erreurFormulaire = signal<string | null>(null);
  private readonly inscriptions = signal<Inscription[]>([]);
  readonly type = signal('CERTIFICAT_SCOLARITE');
  /** Un eleve parti n'est plus inscrit : pas d'attestation d'inscription. */
  readonly eleves = computed(() => this.inscriptions().filter((i) => i.statut === 'ACTIVE' || (i.statut === 'PARTI' && this.type() !== 'ATTESTATION_INSCRIPTION')));
  inscriptionId: number | null = null;

  charger(): void {
    const annee = this.ctx.anneeId();
    this.erreur.set(null);
    if (!annee) {
      this.liste.set([]);
      return;
    }
    this.service.certificats(annee).subscribe({
      next: (l) => this.liste.set(l),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  ouvrir(): void {
    this.inscriptionId = null;
    this.erreurFormulaire.set(null);
    this.ouvert.set(true);
    this.service.inscriptions({ anneeId: this.ctx.anneeId() }).subscribe((l) => this.inscriptions.set(l));
  }

  delivrer(): void {
    this.service.delivrer(this.inscriptionId!, this.type()).subscribe({
      next: (c) => {
        this.ouvert.set(false);
        this.charger();
        imprimerCertificat(c);
      },
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Délivrance impossible.')
    });
  }

  reimprimer(d: LigneCertificat): void {
    this.service.certificat(d.id).subscribe({
      next: (c) => imprimerCertificat(c),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Lecture impossible.')
    });
  }
}
