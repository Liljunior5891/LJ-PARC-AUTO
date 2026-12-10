import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { OperationService } from '../../../core/operation/operation.service';
import { CertificatVue, EtatCorrection, LIBELLES_ETAT_CORRECTION, LigneCorrection, ListeCorrection } from '../../../core/models/examen';
import { ExamenService, telecharger } from '../../../core/services/examen.service';
import { IconeTrait } from '../../../shared/icone-trait';

type Filtre = '' | 'MOI' | EtatCorrection;

/**
 * Copies remises d'un examen : etat de leur correction (simple, double,
 * arbitrage), puis publication des notes par le prof ou l'administrateur.
 */
@Component({
  selector: 'app-correction-liste',
  imports: [IconeTrait, FormsModule, RouterLink, DatePipe, DecimalPipe],
  templateUrl: './correction-liste.html',
  styleUrl: './correction.scss'
})
export class CorrectionListe implements OnInit {
  private readonly service = inject(ExamenService);
  private readonly operation = inject(OperationService);
  private readonly route = inject(ActivatedRoute);
  private readonly auth = inject(AuthService);

  readonly id = Number(this.route.snapshot.paramMap.get('id'));
  readonly liste = signal<ListeCorrection | null>(null);
  readonly filtre = signal<Filtre>('');
  readonly recherche = signal('');
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly libellesEtat = LIBELLES_ETAT_CORRECTION;
  readonly voitSuivi = this.auth.aRole('ADMIN', 'PROF', 'SURVEILLANT');
  corrigeVisible = false;
  prevenir = false;
  readonly certificats = signal<CertificatVue[]>([]);

  readonly lignes = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    const f = this.filtre();
    return (this.liste()?.copies ?? []).filter((l) =>
      (!f || (f === 'MOI' ? this.aFaireParMoi(l) : l.etat === f))
      && (!q || [l.libelle, l.classe].some((v) => v?.toLowerCase().includes(q))));
  });

  /** Raison pour laquelle les notes ne peuvent pas encore etre publiees. */
  readonly blocage = computed(() => {
    const l = this.liste();
    if (!l) {
      return null;
    }
    if (l.fenetreOuverte) {
      return 'L\'examen est encore ouvert : attendez la fin de la fenetre ou cloturez-le.';
    }
    if (l.enCours > 0) {
      return `${l.enCours} copie(s) pas encore remise(s) : remettez-les depuis le suivi.`;
    }
    const restantes = l.aCorriger + l.secondTour + l.arbitrage;
    if (restantes > 0) {
      return `${restantes} copie(s) a corriger ou a arbitrer.`;
    }
    if (!l.copies.length) {
      return 'Aucune copie remise.';
    }
    return null;
  });

  ngOnInit(): void {
    this.charger();
  }

  charger(): void {
    this.service.correction(this.id).subscribe({
      next: (l) => this.recevoir(l),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  private recevoir(l: ListeCorrection): void {
    this.liste.set(l);
    this.corrigeVisible = l.corrigeVisible;
    this.erreur.set(null);
    if (l.arbitre) {
      this.service.certificats(this.id).subscribe({ next: (c) => this.certificats.set(c), error: () => this.certificats.set([]) });
    }
  }

  telechargerCertificat(c: CertificatVue): void {
    this.service.certificatPdf(c.id).subscribe({
      next: (b) => telecharger(b, `certificat-${c.matricule}.pdf`),
      error: () => this.erreur.set('Telechargement du certificat impossible.')
    });
  }

  /** Copie ou l'utilisateur a encore quelque chose a faire. */
  aFaireParMoi(l: LigneCorrection): boolean {
    if (l.monTour == null || l.etat === 'CORRIGEE') {
      return false;
    }
    return !l.tours.some((t) => t.moi && t.terminee && t.tour === l.monTour);
  }

  libelleAction(l: LigneCorrection): string {
    if (l.monTour == null) {
      return 'Voir';
    }
    if (l.monTour === 3) {
      return l.etat === 'ARBITRAGE' ? 'Arbitrer' : 'Reprendre';
    }
    return l.etat === 'CORRIGEE' || !this.aFaireParMoi(l) ? 'Revoir' : 'Corriger';
  }

  /** Une seule confirmation, qui dit ce que les eleves verront (l'intercepteur ne redemande pas). */
  async publier(): Promise<void> {
    const anonyme = !!this.liste()?.anonyme;
    const message = `Les eleves verront leur note, la moyenne de l'examen et le detail de leur copie${this.corrigeVisible ? ', avec le corrige' : ''}.`
      + (anonyme ? ' Les noms des eleves apparaitront dans la correction.' : '')
      + (this.prevenir ? ' Un message WhatsApp partira vers chaque eleve et son parent.' : '')
      + ' Vous pourrez retirer la publication plus tard.';
    if (!(await this.operation.confirmer({ titre: 'Publier les notes ?', message, libelleAction: 'Publier' }))) {
      return;
    }
    this.enCours.set(true);
    this.service.publierNotes(this.id, this.corrigeVisible, this.prevenir).subscribe({
      next: (l) => {
        this.enCours.set(false);
        this.recevoir(l);
        this.succes.set('Notes publiees : les eleves les voient dans leur espace.' + (this.prevenir ? ' Messages WhatsApp en cours d\'envoi.' : ''));
        this.prevenir = false;
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Publication impossible.');
      }
    });
  }

  retirer(): void {
    this.enCours.set(true);
    this.service.retirerPublication(this.id).subscribe({
      next: (l) => {
        this.enCours.set(false);
        this.recevoir(l);
        this.succes.set('Publication retiree : les notes ne sont plus visibles des eleves.');
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Operation impossible.');
      }
    });
  }
}
