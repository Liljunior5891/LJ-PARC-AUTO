import { Component, ElementRef, OnDestroy, OnInit, inject, signal, viewChild } from '@angular/core';
import { DomSanitizer, SafeHtml } from '@angular/platform-browser';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ExamenService } from '../../../core/services/examen.service';

/**
 * Ecran a projeter dans la salle : code QR et code a 6 chiffres qui changent
 * toutes les 30 secondes. L'eleve scanne le QR avec son telephone (il ouvre
 * son espace) ou tape le code sur son ordinateur. Une photo du code envoyee
 * a un absent ne sert plus une minute plus tard.
 */
@Component({
  selector: 'app-entree-salle',
  imports: [RouterLink],
  templateUrl: './entree-salle.html',
  styleUrl: './entree-salle.scss'
})
export class EntreeSalle implements OnInit, OnDestroy {
  private readonly service = inject(ExamenService);
  private readonly route = inject(ActivatedRoute);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly zone = viewChild<ElementRef<HTMLElement>>('zone');
  private minuterie?: ReturnType<typeof setTimeout>;
  private decompte?: ReturnType<typeof setInterval>;

  readonly id = Number(this.route.snapshot.paramMap.get('id'));
  readonly titre = signal('');
  readonly code = signal('');
  readonly qr = signal<SafeHtml | null>(null);
  readonly restant = signal(0);
  readonly erreur = signal<string | null>(null);

  ngOnInit(): void {
    this.rafraichir();
    this.decompte = setInterval(() => this.restant.update((s) => Math.max(0, s - 1)), 1000);
  }

  ngOnDestroy(): void {
    clearTimeout(this.minuterie);
    clearInterval(this.decompte);
  }

  private rafraichir(): void {
    clearTimeout(this.minuterie);
    this.service.entree(this.id).subscribe({
      next: (e) => {
        this.titre.set(e.titre);
        this.code.set(e.code);
        this.qr.set(this.sanitizer.bypassSecurityTrustHtml(e.svg));
        this.restant.set(e.secondesRestantes);
        this.erreur.set(null);
        this.minuterie = setTimeout(() => this.rafraichir(), (e.secondesRestantes + 1) * 1000);
      },
      error: (e) => {
        this.erreur.set(e?.error?.message ?? 'Code indisponible : nouvel essai dans 5 secondes.');
        this.minuterie = setTimeout(() => this.rafraichir(), 5000);
      }
    });
  }

  pleinEcran(): void {
    const el = this.zone()?.nativeElement;
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => undefined);
    } else {
      el?.requestFullscreen?.().catch(() => undefined);
    }
  }
}
