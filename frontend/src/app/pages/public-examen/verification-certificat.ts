import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { VerificationCertificat as Verification } from '../../core/models/examen';
import { PublicExamenService } from '../../core/services/public-examen.service';

/** Page publique ouverte par le QR d'un certificat : il est authentique, ou pas. */
@Component({
  selector: 'app-verification-certificat',
  imports: [FormsModule, DatePipe, DecimalPipe],
  template: `
    <div class="page-eleve">
      <div class="marque"><img src="nova-detoure.png" alt="" /><strong>Nova Examen</strong><span>Verification de certificat</span></div>
      <form class="carte-eleve" (ngSubmit)="verifier()">
        <h1>Verifier un certificat</h1>
        <p class="doux">Saisissez le code imprime sous le QR du certificat, ou scannez le QR.</p>
        <div class="champ-eleve">
          <label for="v-code">Code du certificat</label>
          <input id="v-code" name="code" class="code" required maxlength="20" autocomplete="off" [(ngModel)]="code" />
        </div>
        <button class="bouton large" type="submit" [disabled]="enCours() || code.trim().length < 6">{{ enCours() ? 'Verification...' : 'Verifier' }}</button>
      </form>

      @if (erreur()) { <div class="message erreur">{{ erreur() }}</div> }

      @if (resultat(); as r) {
        <div class="carte-eleve verdict" [class.valide]="r.valide" [class.invalide]="!r.valide">
          <h2>{{ r.valide ? '✔ Certificat authentique' : '✖ Certificat revoque' }}</h2>
          @if (!r.valide) { <p>Ce certificat a ete annule par l'etablissement : il n'est plus valable.</p> }
          <dl>
            <dt>Titulaire</dt><dd>{{ r.candidat }}</dd>
            <dt>Epreuve</dt><dd>{{ r.examen }} ({{ r.matiere }})</dd>
            @if (r.note != null) { <dt>Note</dt><dd>{{ r.note | number: '1.0-2' }} / {{ r.noteSur }}@if (r.mention) { — mention {{ r.mention }} }</dd> }
            <dt>Delivre par</dt><dd>{{ r.etablissement }}@if (r.organisation && r.organisation !== r.etablissement) { ({{ r.organisation }}) }</dd>
            <dt>Le</dt><dd>{{ r.delivreLe | date: 'dd/MM/yyyy' }}</dd>
            <dt>Code</dt><dd><code>{{ r.code }}</code></dd>
          </dl>
        </div>
      }
    </div>
  `,
  styleUrls: ['../eleve/_eleve.scss', './public-examen.scss']
})
export class VerificationCertificat implements OnInit {
  private readonly service = inject(PublicExamenService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  code = '';
  readonly resultat = signal<Verification | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly enCours = signal(false);

  ngOnInit(): void {
    const c = this.route.snapshot.paramMap.get('code');
    if (c) {
      this.code = c;
      this.verifier();
    }
  }

  verifier(): void {
    const c = this.code.trim().toUpperCase();
    if (c.length < 6) {
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    this.resultat.set(null);
    this.service.verifier(c).subscribe({
      next: (r) => {
        this.enCours.set(false);
        this.resultat.set(r);
        this.router.navigate(['/verifier', r.code], { replaceUrl: true });
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.status === 404 ? 'Aucun certificat ne porte ce code : il est faux ou mal saisi.'
          : e?.error?.message ?? 'Verification impossible pour le moment.');
      }
    });
  }
}
