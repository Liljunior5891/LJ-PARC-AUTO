import { DatePipe, DecimalPipe } from '@angular/common';
import { HttpBackend, HttpClient } from '@angular/common/http';
import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { environment } from '../../../environments/environment';

interface Hotel {
  code: string; nom: string; adresse?: string; ville?: string; telephone?: string; description?: string; logo?: string;
  heureArrivee: string; heureDepart: string; taxeSejour: number; acomptePourcent: number; paiementArrivee: boolean; paiementEnLigne: boolean;
}
interface Offre { typeId: number; nom: string; description?: string; capacite: number; nuits: number; total: number; taxe: number; restantes: number; }
interface Suivi {
  jeton: string; numero: string; statut: string; typeNom: string; arrivee: string; depart: string; nuits: number; adultes: number;
  clientNom: string; total: number; acompte?: number; paye: number; reseau?: string; message: string;
}

const iso = (d: Date) => d.toLocaleDateString('sv-SE');
const plus = (date: string, n: number) => { const d = new Date(date + 'T00:00:00'); d.setDate(d.getDate() + n); return iso(d); };

/**
 * Page publique de reservation d'un hotel (/hotel-en-ligne/:code) et suivi
 * d'une reservation (/hotel-en-ligne/:code/suivi/:jeton). Sans compte : le jeton du lien suffit.
 */
@Component({
  selector: 'app-hotel-en-ligne',
  imports: [FormsModule, DatePipe, DecimalPipe],
  templateUrl: './hotel-en-ligne.html',
  styleUrls: ['../eleve/_eleve.scss', './hotel-en-ligne.scss']
})
export class HotelEnLigne implements OnInit, OnDestroy {
  private readonly http = new HttpClient(inject(HttpBackend));
  readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  readonly code = this.route.snapshot.paramMap.get('code') ?? '';
  private readonly base = `${environment.apiUrl}/public/hotel/${encodeURIComponent(this.code)}`;

  readonly aujourdhui = iso(new Date());
  readonly hotel = signal<Hotel | null>(null);
  readonly offres = signal<Offre[] | null>(null);
  readonly choisie = signal<Offre | null>(null);
  readonly suivi = signal<Suivi | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly introuvable = signal(false);
  readonly enCours = signal(false);
  arrivee = this.aujourdhui;
  depart = plus(this.aujourdhui, 1);
  adultes = 1;
  enfants = 0;
  d = { clientNom: '', telephone: '', email: '', paiement: 'ARRIVEE' as 'ARRIVEE' | 'MOBILE_MONEY', reseau: 'FLOOZ', telephonePaiement: '' };
  private minuterie: ReturnType<typeof setInterval> | null = null;

  readonly acompte = computed(() => {
    const o = this.choisie();
    const h = this.hotel();
    if (!o || !h) {
      return 0;
    }
    // Meme arrondi que le serveur : a la centaine superieure, sans depasser le total.
    const total = o.total + o.taxe;
    return Math.min(total, Math.ceil((total * h.acomptePourcent) / 100 / 100) * 100);
  });

  ngOnInit(): void {
    this.http.get<Hotel>(this.base).subscribe({
      next: (h) => {
        this.hotel.set(h);
        if (!h.paiementArrivee) {
          this.d.paiement = 'MOBILE_MONEY';
        }
      },
      error: () => this.introuvable.set(true)
    });
    const jeton = this.route.snapshot.paramMap.get('jeton');
    if (jeton) {
      this.lireSuivi(jeton);
      // Le paiement mobile money se confirme sur le telephone du client : on relit l'etat en attendant.
      this.minuterie = setInterval(() => {
        if (this.suivi()?.statut === 'EN_ATTENTE_PAIEMENT') {
          this.lireSuivi(jeton);
        }
      }, 8000);
    }
  }

  ngOnDestroy(): void {
    if (this.minuterie) {
      clearInterval(this.minuterie);
    }
  }

  private lireSuivi(jeton: string): void {
    this.http.get<Suivi>(`${this.base}/reservations/${encodeURIComponent(jeton)}`).subscribe({
      next: (s) => this.suivi.set(s),
      error: (e) => this.erreur.set(e?.status === 404 ? 'Réservation introuvable : vérifiez le lien reçu.' : 'Suivi indisponible pour le moment.')
    });
  }

  changerArrivee(v: string): void {
    this.arrivee = v;
    if (this.depart <= v) {
      this.depart = plus(v, 1);
    }
  }

  chercher(): void {
    this.erreur.set(null);
    this.choisie.set(null);
    this.http.get<Offre[]>(`${this.base}/disponibilites`, { params: { arrivee: this.arrivee, depart: this.depart, personnes: this.adultes } }).subscribe({
      next: (l) => this.offres.set(l),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Recherche impossible.')
    });
  }

  valide(): boolean {
    const okTel = (t: string) => t.replace(/\D/g, '').length >= 8;
    return !!this.choisie() && !!this.d.clientNom.trim() && okTel(this.d.telephone)
      && (this.d.paiement === 'ARRIVEE' || (!!this.d.reseau && okTel(this.d.telephonePaiement || this.d.telephone)));
  }

  reserver(): void {
    const o = this.choisie();
    if (!o || !this.valide() || this.enCours()) {
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    const mobile = this.d.paiement === 'MOBILE_MONEY';
    this.http.post<Suivi>(`${this.base}/reservations`, {
      typeId: o.typeId, arrivee: this.arrivee, depart: this.depart, adultes: this.adultes, enfants: this.enfants || 0,
      clientNom: this.d.clientNom.trim(), telephone: this.d.telephone.trim(), email: this.d.email.trim() || null, paiement: this.d.paiement,
      reseau: mobile ? this.d.reseau : null, telephonePaiement: mobile ? (this.d.telephonePaiement || this.d.telephone).trim() : null
    }).subscribe({
      next: (s) => {
        this.enCours.set(false);
        // La page de suivi (son lien est aussi envoye par WhatsApp) relit la reservation par son jeton.
        this.router.navigate(['/hotel-en-ligne', this.code, 'suivi', s.jeton]);
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.status === 429 ? 'Trop de demandes : réessayez dans quelques minutes.' : e?.error?.message ?? 'Réservation impossible pour le moment.');
      }
    });
  }

  libelleStatut(s: string): string {
    return { EN_ATTENTE_PAIEMENT: 'En attente du paiement', CONFIRMEE: 'Confirmée', EN_COURS: 'Séjour en cours', TERMINEE: 'Séjour terminé',
      ANNULEE: 'Annulée', NO_SHOW: 'Non venue' }[s] ?? s;
  }
}
