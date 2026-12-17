import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { environment } from '../../../environments/environment';
import { EtatPlateformeService, FeteDuJour } from '../../core/services/etat-plateforme.service';
import { DECORS } from '../../shared/fete/decors';

interface FeteReglee extends FeteDuJour {
  libelle: string;
  lunaire: boolean;
  active: boolean;
  decalage: number;
  debut: string;
  fin: string;
  enCours: boolean;
}

/** Decors de fete : activation, decalage des fetes musulmanes et apercu sur ce navigateur. */
@Component({
  selector: 'app-fetes-plateforme',
  imports: [DatePipe, RouterLink],
  template: `
    <div class="entete-page">
      <div>
        <h1>Décors de fête</h1>
        <p class="sous-titre">Pendant ces périodes, la page de connexion et tous les écrans sont décorés, chez toutes les entreprises.</p>
      </div>
    </div>

    @if (erreur()) { <div class="message erreur">{{ erreur() }}</div> }
    @if (etat.apercuFete(); as a) {
      <div class="message vide apercu">
        <span>Aperçu « {{ a.souhait }} » : visible sur ce navigateur seulement, jusqu'au rechargement de la page.</span>
        <a class="bouton petit" routerLink="/connexion">Voir la page de connexion</a>
        <button class="bouton petit" type="button" (click)="etat.apercuFete.set(null)">Arrêter l'aperçu</button>
      </div>
    }

    <section class="carte">
      <div class="tableau-conteneur">
        <table class="tableau">
          <thead><tr><th>Fête</th><th>Prochain décor</th><th>Décaler</th><th>Activée</th><th></th></tr></thead>
          <tbody>
            @for (f of fetes(); track f.code) {
              <tr>
                <td>
                  <span class="nom">
                    <img [src]="'/fetes/' + decors[f.code].motifs[0] + '.svg'" alt="" />
                    <span><strong>{{ f.libelle }}</strong><small>{{ f.souhait }}</small></span>
                  </span>
                </td>
                <td>
                  {{ f.debut | date: 'dd/MM/yyyy' }} au {{ f.fin | date: 'dd/MM/yyyy' }}
                  @if (f.enCours && f.active) { <small class="en-cours">en ce moment</small> }
                </td>
                <td>
                  @if (f.lunaire) {
                    <span class="decalage">
                      <button class="bouton petit" type="button" [disabled]="occupe() || f.decalage <= -3"
                              (click)="regler(f, f.active, f.decalage - 1)" [attr.aria-label]="'Avancer ' + f.libelle + ' d’un jour'">−</button>
                      <span>{{ f.decalage > 0 ? '+' : '' }}{{ f.decalage }} j</span>
                      <button class="bouton petit" type="button" [disabled]="occupe() || f.decalage >= 3"
                              (click)="regler(f, f.active, f.decalage + 1)" [attr.aria-label]="'Retarder ' + f.libelle + ' d’un jour'">+</button>
                    </span>
                  } @else { — }
                </td>
                <td>
                  <input class="bascule" type="checkbox" role="switch" [checked]="f.active" [disabled]="occupe()"
                         (change)="regler(f, $any($event.target).checked, f.decalage)" [attr.aria-label]="'Décor ' + f.libelle" />
                </td>
                <td><button class="bouton petit" type="button" (click)="etat.apercuFete.set(f)">Aperçu</button></td>
              </tr>
            }
          </tbody>
        </table>
      </div>
      <p class="note">Les dates du Ramadan, de l'Aïd et de la Tabaski sont calculées. Si la date annoncée au Togo diffère,
        décalez-la d'un jour ou deux. Le décalage reste en place les années suivantes : remettez-le à 0 après la fête.</p>
    </section>
  `,
  styles: `
    .nom { display: flex; align-items: center; gap: .75rem; }
    .nom img { flex: none; width: 32px; height: 32px; object-fit: contain; }
    .nom small { display: block; color: var(--couleur-texte-doux); }
    .en-cours { display: block; color: #1a7d4b; font-weight: 700; }
    .decalage { display: inline-flex; align-items: center; gap: .5rem; white-space: nowrap; }
    .apercu { display: flex; flex-wrap: wrap; align-items: center; gap: .6rem; }
    .apercu span { flex: 1 1 260px; }
    .note { margin: 1rem 0 0; color: var(--couleur-texte-doux); font-size: .9rem; }
    .bascule { position: relative; width: 44px; height: 24px; margin: 0; border-radius: 999px; background: #cfd6df;
      cursor: pointer; appearance: none; transition: background .18s ease; }
    .bascule::after { content: ''; position: absolute; top: 3px; left: 3px; width: 18px; height: 18px; border-radius: 50%;
      background: #fff; box-shadow: 0 1px 3px rgba(0, 0, 0, .25); transition: transform .18s ease; }
    .bascule:checked { background: #1a9e5c; }
    .bascule:checked::after { transform: translateX(20px); }
    .bascule:disabled { opacity: .55; cursor: not-allowed; }
    .bascule:focus-visible { outline: 2px solid var(--couleur-primaire-clair); outline-offset: 2px; }
  `
})
export class FetesPlateforme implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.apiUrl}/plateforme/fetes`;
  readonly etat = inject(EtatPlateformeService);
  readonly decors = DECORS;

  readonly fetes = signal<FeteReglee[]>([]);
  readonly occupe = signal(false);
  readonly erreur = signal<string | null>(null);

  ngOnInit(): void {
    this.http.get<FeteReglee[]>(this.api).subscribe({
      next: (l) => this.fetes.set(l),
      error: (e: HttpErrorResponse) => this.erreur.set(e.error?.message ?? 'Lecture des fêtes impossible.')
    });
  }

  regler(f: FeteReglee, active: boolean, decalage: number): void {
    this.occupe.set(true);
    this.erreur.set(null);
    this.http.put<FeteReglee[]>(`${this.api}/${f.code}`, { active, decalage }).subscribe({
      next: (l) => {
        this.fetes.set(l);
        this.occupe.set(false);
        this.etat.actualiser();
      },
      error: (e: HttpErrorResponse) => {
        this.occupe.set(false);
        // Lignes recreees : l'interrupteur revient a l'etat enregistre.
        const avant = this.fetes();
        this.fetes.set([]);
        setTimeout(() => this.fetes.set(avant));
        this.erreur.set(e.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }
}
