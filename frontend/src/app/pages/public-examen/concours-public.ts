import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ConcoursPublic, DemandeInscription } from '../../core/models/examen';
import { PublicExamenService } from '../../core/services/public-examen.service';

/**
 * Concours ouverts au public d'un etablissement (/concours/:code), et
 * inscription a l'un d'eux (/concours/:code/:id), frais payes par mobile money.
 */
@Component({
  selector: 'app-concours-public',
  imports: [FormsModule, RouterLink, DatePipe, DecimalPipe],
  templateUrl: './concours-public.html',
  styleUrls: ['../eleve/_eleve.scss', './public-examen.scss']
})
export class ConcoursPublicPage implements OnInit {
  private readonly service = inject(PublicExamenService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly code = this.route.snapshot.paramMap.get('code') ?? '';
  readonly id = Number(this.route.snapshot.paramMap.get('id')) || null;
  readonly etablissement = signal<string | null>(null);
  readonly liste = signal<ConcoursPublic[]>([]);
  readonly concours = signal<ConcoursPublic | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly charge = signal(false);
  d: DemandeInscription = { nom: '', prenom: '', dateNaissance: null, telephone: '', email: '', reseau: '', telephonePaiement: '' };

  ngOnInit(): void {
    this.service.etablissement(this.code).subscribe({
      next: (e) => this.etablissement.set(e.nom),
      error: () => this.erreur.set('Etablissement inconnu : verifiez le lien.')
    });
    if (this.id) {
      this.service.unConcours(this.code, this.id).subscribe({
        next: (c) => {
          this.concours.set(c);
          this.charge.set(true);
        },
        error: (e) => {
          this.charge.set(true);
          this.erreur.set(e?.error?.message ?? 'Concours introuvable.');
        }
      });
    } else {
      this.service.concours(this.code).subscribe({
        next: (l) => {
          this.liste.set(l);
          this.charge.set(true);
        },
        error: () => this.charge.set(true)
      });
    }
  }

  valide(): boolean {
    const c = this.concours();
    if (!c || !this.d.nom.trim() || this.d.telephone.replace(/\D/g, '').length < 8) {
      return false;
    }
    return !c.frais || !!this.d.reseau;
  }

  inscrire(): void {
    const c = this.concours();
    if (!c || !this.valide() || this.enCours()) {
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    this.service.inscrire(this.code, c.id, this.d).subscribe({
      next: (s) => {
        this.enCours.set(false);
        // Le jeton reste dans l'adresse de la page de suivi (lien aussi envoye par WhatsApp).
        this.router.navigate(['/concours', this.code, 'suivi', s.jeton], { state: { suivi: s } });
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Inscription impossible pour le moment.');
      }
    });
  }
}
