import { DatePipe } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { DomSanitizer, SafeHtml } from '@angular/platform-browser';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { ExamenKit } from '../../../core/models/examen';
import { ExamenService, telecharger } from '../../../core/services/examen.service';
import { IconeTrait } from '../../../shared/icone-trait';

/**
 * Kit de salle : Nova installe sur un mini-PC en salle. L'administrateur importe le paquet de
 * l'examen telecharge sur le serveur ; les eleves composent par le Wi-Fi du kit ; les copies
 * partent au serveur toutes les 2 minutes des qu'internet est la.
 */
@Component({
  selector: 'app-kit-salle',
  imports: [DatePipe, RouterLink, IconeTrait],
  templateUrl: './kit-salle.html',
  styleUrl: './kit-salle.scss'
})
export class KitSalle implements OnInit, OnDestroy {
  private readonly service = inject(ExamenService);
  private readonly auth = inject(AuthService);
  private readonly sanitizer = inject(DomSanitizer);
  private minuterie?: ReturnType<typeof setInterval>;

  readonly examens = signal<ExamenKit[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly importEnCours = signal(false);
  readonly envoiEnCours = signal<number | null>(null);
  readonly adresse = signal<{ adresse: string; qr: SafeHtml } | null>(null);
  readonly peutImporter = this.auth.aRole('ADMIN');

  ngOnInit(): void {
    this.charger();
    this.minuterie = setInterval(() => this.charger(), 15_000);
  }

  ngOnDestroy(): void {
    clearInterval(this.minuterie);
  }

  charger(): void {
    this.service.examensKit().subscribe({
      next: (l) => {
        this.examens.set(l);
        const code = l.find((x) => x.codeEtablissement)?.codeEtablissement;
        if (code && !this.adresse()) {
          this.service.adresseKit(code).subscribe((a) =>
            this.adresse.set({ adresse: a.adresse, qr: this.sanitizer.bypassSecurityTrustHtml(a.svg) }));
        }
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  importer(evenement: Event): void {
    const entree = evenement.target as HTMLInputElement;
    const fichier = entree.files?.[0];
    entree.value = '';
    if (!fichier) {
      return;
    }
    this.importEnCours.set(true);
    this.erreur.set(null);
    this.succes.set(null);
    this.service.importerPaquetSalle(fichier).subscribe({
      next: (x) => {
        this.importEnCours.set(false);
        this.succes.set(`« ${x.titre} » est pret sur le kit : ${x.elevesAttendus} eleve(s), ${x.questions} question(s).`);
        this.charger();
      },
      error: (e) => {
        this.importEnCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Import impossible.');
      }
    });
  }

  envoyer(x: ExamenKit): void {
    this.envoiEnCours.set(x.id);
    this.service.envoyerCopiesKit(x.id).subscribe({
      next: () => {
        this.envoiEnCours.set(null);
        this.charger();
      },
      error: (e) => {
        this.envoiEnCours.set(null);
        this.erreur.set(e?.error?.message ?? 'Envoi impossible.');
      }
    });
  }

  /** Fiches a decouper : matricule et PIN de salle de chaque eleve (le mot de passe habituel ne sert pas sur le kit). */
  imprimerPins(x: ExamenKit): void {
    const f = window.open('', '_blank');
    if (!f) {
      return;
    }
    this.service.pinsKit(x.id).subscribe({
      next: (liste) => {
        const esc = (t: string | null) => (t ?? '').replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]!));
        const fiches = liste.map((e) => `<div class="fiche"><strong>${esc(e.eleve)}</strong><span>${esc(e.classe)}</span>
          <span>Matricule : <b>${esc(e.matricule)}</b></span><span>PIN : <b class="pin">${esc(e.pin)}</b></span></div>`).join('');
        f.document.write(`<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>PIN - ${esc(x.titre)}</title>
          <style>body{font-family:sans-serif;margin:1.5rem}h1{font-size:1.2rem}.grille{display:grid;grid-template-columns:repeat(3,1fr);gap:0}
          .fiche{border:1px dashed #888;padding:.7rem;display:flex;flex-direction:column;gap:.2rem;break-inside:avoid}
          .pin{font-family:monospace;font-size:1.3rem;letter-spacing:.15em}</style></head><body>
          <h1>${esc(x.titre)} : connexion au kit de salle</h1>
          <p>Wi-Fi du kit, adresse ${esc(this.adresse()?.adresse ?? '')} ; code etablissement ${esc(x.codeEtablissement)}, matricule et PIN ci-dessous.</p>
          <div class="grille">${fiches}</div><script>window.print()</script></body></html>`);
        f.document.close();
      },
      error: () => {
        f.close();
        this.erreur.set('Fiches de connexion indisponibles.');
      }
    });
  }

  fichier(x: ExamenKit): void {
    this.service.fichierCopiesKit(x.id).subscribe({
      next: (b) => telecharger(b, `copies-salle-${x.titre.replace(/[^A-Za-z0-9]+/g, '-').toLowerCase()}.json`),
      error: () => this.erreur.set('Fichier des copies indisponible.')
    });
  }
}
