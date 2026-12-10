import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { DetailCompte, LIBELLES_MOUVEMENT, MouvementCompte } from '../../../core/models/comptes-speciaux';
import { ComptesSpeciauxService } from '../../../core/services/comptes-speciaux.service';
import { IconeTrait } from '../../../shared/icone-trait';
import { Modale } from '../../../shared/modale';

/**
 * Detail d'un compte de produits finances, pour l'administrateur et le gerant :
 * chiffres, produits du compte (actuels et retires) et releve. Ouvert depuis
 * « Tresorerie > Produits finances > Detail du compte ».
 */
@Component({
  selector: 'app-detail-compte-admin',
  imports: [DatePipe, DecimalPipe, FormsModule, IconeTrait, Modale, RouterLink],
  templateUrl: './detail-compte-admin.html',
  styleUrl: '../mes-produits-finances/detail-compte-finance.scss'
})
export class DetailCompteAdmin implements OnInit {
  private readonly service = inject(ComptesSpeciauxService);
  private readonly route = inject(ActivatedRoute);
  readonly estAdmin = inject(AuthService).aRole('ADMIN');

  readonly libelles = LIBELLES_MOUVEMENT;
  readonly detail = signal<DetailCompte | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly erreurSaisie = signal<string | null>(null);
  readonly envoi = signal(false);
  readonly annulation = signal<{ mouvement: MouvementCompte; motif: string } | null>(null);

  ngOnInit(): void {
    this.service.detail(Number(this.route.snapshot.paramMap.get('id'))).subscribe({
      next: (d) => this.detail.set(d),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Ouverture du compte impossible.')
    });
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
      },
      error: (e) => {
        this.envoi.set(false);
        this.erreurSaisie.set(e?.error?.message ?? 'Annulation impossible.');
      }
    });
  }
}
