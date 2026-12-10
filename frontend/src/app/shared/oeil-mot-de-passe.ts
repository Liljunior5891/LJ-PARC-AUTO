import { Directive, ElementRef, OnDestroy, OnInit, Renderer2, inject } from '@angular/core';

const OEIL = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12Z"/><circle cx="12" cy="12" r="3"/></svg>';
const OEIL_BARRE = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M3 3l18 18M10.6 5.1A10.8 10.8 0 0 1 12 5c6.4 0 10 7 10 7a17 17 0 0 1-3.2 4.1M6.6 6.6A17.4 17.4 0 0 0 2 12s3.6 7 10 7a10 10 0 0 0 5.4-1.6M9.9 9.9a3 3 0 0 0 4.2 4.2"/></svg>';

/**
 * Oeil des champs de mot de passe et de code PIN : un bouton dans le champ
 * montre ou masque ce qui a ete saisi. S'applique a tout input type="password"
 * d'un composant qui importe la directive.
 */
@Directive({ selector: 'input[type=password]' })
export class OeilMotDePasse implements OnInit, OnDestroy {
  private readonly champ = inject(ElementRef<HTMLInputElement>).nativeElement as HTMLInputElement;
  private readonly rendu = inject(Renderer2);
  private enveloppe?: HTMLElement;

  ngOnInit(): void {
    const parent = this.champ.parentNode;
    if (!parent) {
      return;
    }
    this.enveloppe = this.rendu.createElement('span');
    this.rendu.addClass(this.enveloppe, 'champ-oeil');
    this.rendu.insertBefore(parent, this.enveloppe, this.champ);
    this.rendu.appendChild(this.enveloppe, this.champ);
    const bouton: HTMLButtonElement = this.rendu.createElement('button');
    bouton.type = 'button';
    bouton.className = 'oeil-mdp';
    const afficher = (visible: boolean) => {
      this.champ.type = visible ? 'text' : 'password';
      bouton.innerHTML = visible ? OEIL_BARRE : OEIL;
      bouton.setAttribute('aria-label', visible ? 'Masquer la saisie' : 'Afficher la saisie');
      bouton.setAttribute('aria-pressed', String(visible));
    };
    afficher(false);
    bouton.addEventListener('click', () => afficher(this.champ.type === 'password'));
    this.rendu.appendChild(this.enveloppe, bouton);
  }

  ngOnDestroy(): void {
    // Le champ part avec son enveloppe : rien ne reste dans la page.
    this.enveloppe?.remove();
  }
}
