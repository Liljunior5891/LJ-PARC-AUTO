import { DatePipe } from '@angular/common';
import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import {
  EtatLigneSuivi,
  IncidentCopie,
  LIBELLES_ETAT_SUIVI,
  LIBELLES_INCIDENT,
  LIBELLES_PHASE,
  LigneSuivi,
  CodesHorsLigne,
  PhotoCopie,
  ResultatImportCopie,
  SuiviExamen
} from '../../../core/models/examen';
import { ExamenService, telecharger } from '../../../core/services/examen.service';
import { Modale } from '../../../shared/modale';
import { SaisieNombre } from '../../../shared/saisie-nombre';
import { IconeTrait } from '../../../shared/icone-trait';

/**
 * Suivi en direct d'un examen : qui n'a pas commence, qui compose, qui est
 * sorti ou bloque, qui a remis. Rafraichi toutes les 10 secondes.
 */
@Component({
  selector: 'app-suivi-examen',
  imports: [IconeTrait, SaisieNombre, FormsModule, RouterLink, DatePipe, Modale],
  templateUrl: './suivi-examen.html',
  styleUrl: './suivi-examen.scss'
})
export class SuiviExamenPage implements OnInit, OnDestroy {
  private readonly service = inject(ExamenService);
  private readonly route = inject(ActivatedRoute);
  private readonly auth = inject(AuthService);
  private minuterie?: ReturnType<typeof setInterval>;

  readonly suivi = signal<SuiviExamen | null>(null);
  readonly filtre = signal<EtatLigneSuivi | ''>('');
  readonly recherche = signal('');
  readonly erreur = signal<string | null>(null);
  readonly journal = signal<{ ligne: LigneSuivi; incidents: IncidentCopie[]; photos: PhotoCopie[] } | null>(null);
  /** Photos de la camera chargees avec le jeton de connexion, par identifiant. */
  readonly photosUrl = signal<Record<number, string>>({});
  readonly ajoutTemps = signal<LigneSuivi | null>(null);
  readonly aRemettre = signal<LigneSuivi | null>(null);
  minutes = 10;
  readonly horsLigne = signal<CodesHorsLigne | null>(null);
  readonly importEnCours = signal(false);
  readonly resultatsImport = signal<ResultatImportCopie[]>([]);
  readonly paquetEnCours = signal(false);
  /** Le paquet du kit contient le corrige : administrateur et prof seulement. */
  readonly peutPreparerKit = this.auth.aRole('ADMIN', 'PROF');

  readonly libellesEtat = LIBELLES_ETAT_SUIVI;
  readonly libellesPhase = LIBELLES_PHASE;
  readonly peutAgir = this.auth.aRole('ADMIN', 'SURVEILLANT', 'PROF');
  readonly peutCorriger = this.auth.aRole('ADMIN', 'PROF', 'CORRECTEUR');

  readonly lignes = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return (this.suivi()?.lignes ?? []).filter((l) => (!this.filtre() || l.etat === this.filtre())
      && (!q || [l.eleve, l.matricule, l.classe].some((v) => v?.toLowerCase().includes(q))));
  });

  private id = 0;

  ngOnInit(): void {
    this.id = Number(this.route.snapshot.paramMap.get('id'));
    this.charger();
    this.minuterie = setInterval(() => this.charger(), 10_000);
  }

  // ------------------------------------------------------------ sans internet

  ouvrirHorsLigne(): void {
    this.resultatsImport.set([]);
    this.service.codesHorsLigne(this.id).subscribe({
      next: (c) => this.horsLigne.set(c),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Codes indisponibles.')
    });
  }

  /** XXXXX-XXXXX : plus facile a lire a voix haute et a recopier. */
  formater(code: string): string {
    return code.length === 10 ? `${code.slice(0, 5)}-${code.slice(5)}` : code;
  }

  /** Feuille des codes a imprimer pour la salle (a garder par le surveillant). */
  imprimerCodes(): void {
    const c = this.horsLigne();
    const f = window.open('', '_blank');
    if (!c || !f) {
      return;
    }
    const esc = (t: string) => t.replace(/[&<>"]/g, (x) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[x]!));
    const lignes = c.prolongations.map((p) => `<tr><td>+${p.minutes} min</td><td>n° ${p.numero}</td><td class="code">${this.formater(p.code)}</td><td></td></tr>`).join('');
    f.document.write(`<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>Codes - ${esc(c.titre)}</title>
      <style>body{font-family:sans-serif;margin:2rem}h1{font-size:1.3rem}.depart{font-size:2rem;letter-spacing:.15em;font-family:monospace}
      table{border-collapse:collapse;width:100%}td,th{border:1px solid #999;padding:.5rem;text-align:left}.code{font-family:monospace;font-size:1.2rem;letter-spacing:.1em}</style>
      </head><body><h1>${esc(c.titre)} : codes du surveillant</h1>
      <p>Document confidentiel : ne pas afficher avant le debut de l'examen.</p>
      <h2>Code de depart</h2><p class="depart">${this.formater(c.codeDepart)}</p>
      <p>A donner en salle au debut de l'examen : il ouvre le sujet telecharge, meme sans internet.</p>
      <h2>Codes de prolongation</h2>
      <p>Apres une coupure, donnez a la salle un code pour rendre le temps perdu. Chaque code ne sert qu'une fois par copie. Cochez les codes utilises.</p>
      <table><tr><th>Temps rendu</th><th>Numero</th><th>Code</th><th>Utilise a</th></tr>${lignes}</table>
      <script>window.print()</script></body></html>`);
    f.document.close();
  }

  /** Paquet a importer sur le kit de salle : examen, questions, medias et eleves attendus. */
  telechargerPaquet(): void {
    const h = this.horsLigne();
    if (!h) {
      return;
    }
    this.paquetEnCours.set(true);
    this.service.paquetSalle(h.examenId).subscribe({
      next: (b) => {
        this.paquetEnCours.set(false);
        telecharger(b, `kit-salle-examen-${h.examenId}.json`);
      },
      error: async (e) => {
        this.paquetEnCours.set(false);
        // Reponse en blob : le message d'erreur est a relire en JSON.
        let message = 'Paquet indisponible.';
        try {
          message = JSON.parse(await (e?.error as Blob).text())?.message ?? message;
        } catch { /* message par defaut */ }
        this.resultatsImport.set([{ fichier: 'Kit de salle', accepte: false, message }]);
      }
    });
  }

  /** Rend les questions modifiables : les sujets deja telecharges (appareils, kit) sont annules. */
  annulerTelechargements(): void {
    const h = this.horsLigne();
    if (!h) {
      return;
    }
    this.service.annulerTelechargements(h.examenId).subscribe({
      next: () => this.ouvrirHorsLigne(),
      error: (e) => this.resultatsImport.set([{ fichier: 'Sujets telecharges', accepte: false,
        message: e?.error?.message ?? 'Annulation impossible.' }])
    });
  }

  importer(evenement: Event): void {
    const entree = evenement.target as HTMLInputElement;
    const fichiers = Array.from(entree.files ?? []);
    entree.value = '';
    if (!fichiers.length) {
      return;
    }
    this.importEnCours.set(true);
    this.service.importerCopies(this.id, fichiers).subscribe({
      next: (r) => {
        this.importEnCours.set(false);
        this.resultatsImport.set(r);
        this.charger();
      },
      error: (e) => {
        this.importEnCours.set(false);
        this.resultatsImport.set([{ fichier: fichiers.length + ' fichier(s)', accepte: false, message: e?.error?.message ?? 'Import impossible.' }]);
      }
    });
  }

  ngOnDestroy(): void {
    clearInterval(this.minuterie);
    Object.values(this.photosUrl()).forEach((u) => URL.revokeObjectURL(u));
  }

  charger(): void {
    this.service.suivi(this.id).subscribe({
      next: (s) => {
        this.suivi.set(s);
        s.lignes.forEach((l) => l.dernierePhotoId && this.chargerPhoto(l.dernierePhotoId));
        this.erreur.set(null);
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  etats(): EtatLigneSuivi[] {
    return ['PAS_COMMENCE', 'EN_COURS', 'VERROUILLEE', 'TEMPS_ECOULE', 'REMISE', 'ABSENT'];
  }

  /** Minutes restantes d'une copie en cours, d'apres l'heure du serveur. */
  restant(l: LigneSuivi): number | null {
    const s = this.suivi();
    if (!s || !l.finPrevue || (l.etat !== 'EN_COURS' && l.etat !== 'VERROUILLEE')) {
      return null;
    }
    return Math.max(0, Math.ceil((new Date(l.finPrevue).getTime() - new Date(s.maintenant).getTime()) / 60000));
  }

  ouvrirJournal(l: LigneSuivi): void {
    if (!l.copieId) {
      return;
    }
    const copieId = l.copieId;
    this.service.incidents(copieId).subscribe({
      next: (i) => {
        this.journal.set({ ligne: l, incidents: i, photos: [] });
        if (this.suivi()?.camera && this.peutAgir) {
          this.service.photos(copieId).subscribe({
            next: (p) => {
              const j = this.journal();
              if (j && j.ligne.copieId === copieId) {
                this.journal.set({ ...j, photos: p });
                p.forEach((x) => this.chargerPhoto(x.id));
              }
            }
          });
        }
      }
    });
  }

  private readonly enChargement = new Set<number>();

  private chargerPhoto(id: number): void {
    if (this.photosUrl()[id] || this.enChargement.has(id) || !this.peutAgir) {
      return;
    }
    this.enChargement.add(id);
    this.service.photo(id).subscribe({
      next: (b) => {
        this.enChargement.delete(id);
        this.photosUrl.update((m) => ({ ...m, [id]: URL.createObjectURL(b) }));
      },
      error: () => this.enChargement.delete(id)
    });
  }

  libelleIncident(type: string): string {
    return LIBELLES_INCIDENT[type] ?? type;
  }

  debloquer(l: LigneSuivi): void {
    if (l.copieId) {
      this.service.debloquer(l.copieId).subscribe({
        next: () => this.charger(),
        error: (e) => this.erreur.set(e?.error?.message ?? 'Deblocage impossible.')
      });
    }
  }

  confirmerTemps(): void {
    const l = this.ajoutTemps();
    if (!l?.copieId) {
      return;
    }
    this.service.ajouterTemps(l.copieId, Number(this.minutes)).subscribe({
      next: () => {
        this.ajoutTemps.set(null);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Ajout impossible.')
    });
  }

  confirmerRemise(): void {
    const l = this.aRemettre();
    if (!l?.copieId) {
      return;
    }
    this.service.remettre(l.copieId).subscribe({
      next: () => {
        this.aRemettre.set(null);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Remise impossible.')
    });
  }
}
