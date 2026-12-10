import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ExamenDetail, ListeInscriptions } from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { IconeTrait } from '../../../shared/icone-trait';

/** Candidats inscrits en ligne a un concours, et frais encaisses. */
@Component({
  selector: 'app-inscriptions-concours',
  imports: [IconeTrait, RouterLink, DatePipe, DecimalPipe],
  templateUrl: './inscriptions-concours.html',
  styleUrl: '../_examen-commun.scss'
})
export class InscriptionsConcours implements OnInit {
  private readonly service = inject(ExamenService);
  private readonly route = inject(ActivatedRoute);

  readonly id = Number(this.route.snapshot.paramMap.get('id'));
  readonly liste = signal<ListeInscriptions | null>(null);
  readonly examen = signal<ExamenDetail | null>(null);
  readonly codeEtablissement = signal<string | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly copie = signal(false);

  ngOnInit(): void {
    this.charger();
    this.service.examen(this.id).subscribe({
      next: (x) => {
        this.examen.set(x);
        this.service.etablissements().subscribe((liste) =>
          this.codeEtablissement.set(liste.find((e) => e.id === x.resume.etablissementId)?.codePublic ?? null));
      }
    });
  }

  charger(): void {
    this.service.inscriptions(this.id).subscribe({
      next: (l) => this.liste.set(l),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  lienPublic(): string {
    return `${window.location.origin}/concours/${this.codeEtablissement()}/${this.id}`;
  }

  copier(): void {
    navigator.clipboard?.writeText(this.lienPublic()).then(() => {
      this.copie.set(true);
      setTimeout(() => this.copie.set(false), 2000);
    });
  }
}
