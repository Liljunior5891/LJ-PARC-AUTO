import { Component, ElementRef, OnDestroy, output, signal, viewChild } from '@angular/core';

/** Lecteur natif des navigateurs mobiles recents ; absent ailleurs : la saisie et la douchette restent possibles. */
declare const BarcodeDetector: {
  new (options: { formats: string[] }): { detect(source: HTMLVideoElement): Promise<{ rawValue: string }[]> };
} | undefined;

/** Le meme code reste devant la camera : il n'est rendu qu'une fois par periode. */
const MEME_CODE = 4000;

/** Bouton qui ouvre la camera et rend chaque code lu, sans se fermer entre deux badges. */
@Component({
  selector: 'app-lecteur-camera',
  template: `
    @if (possible) {
      <button class="bouton secondaire" type="button" (click)="actif() ? arreter() : demarrer()">{{ actif() ? 'Fermer la caméra' : 'Lire avec la caméra' }}</button>
    }
    @if (erreur()) { <span class="message erreur">{{ erreur() }}</span> }
    @if (actif()) { <video #video playsinline muted aria-label="Caméra"></video> }
  `,
  styles: [`
    :host { display: contents; }
    video { flex-basis: 100%; width: min(100%, 420px); border-radius: 12px; }
  `]
})
export class LecteurCamera implements OnDestroy {
  readonly lu = output<string>();
  readonly possible = typeof BarcodeDetector !== 'undefined' && !!navigator.mediaDevices;
  readonly actif = signal(false);
  readonly erreur = signal<string | null>(null);
  private readonly video = viewChild<ElementRef<HTMLVideoElement>>('video');
  private flux?: MediaStream;
  private detruit = false;

  async demarrer(): Promise<void> {
    this.erreur.set(null);
    try {
      const flux = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } });
      if (this.detruit) {
        flux.getTracks().forEach((t) => t.stop());
        return;
      }
      this.flux = flux;
      this.actif.set(true);
      setTimeout(() => void this.lire());
    } catch {
      this.erreur.set("La caméra n'est pas accessible : saisissez le numéro.");
    }
  }

  private async lire(): Promise<void> {
    const video = this.video()?.nativeElement;
    if (!video || !this.flux || typeof BarcodeDetector === 'undefined') {
      return;
    }
    video.srcObject = this.flux;
    await video.play();
    const detecteur = new BarcodeDetector({ formats: ['qr_code', 'code_128'] });
    let dernier = '';
    let vuA = 0;
    while (this.actif()) {
      const code = (await detecteur.detect(video).catch(() => []))[0]?.rawValue;
      if (code) {
        if (code !== dernier || Date.now() - vuA > MEME_CODE) {
          this.lu.emit(code);
        }
        dernier = code;
        vuA = Date.now();
      }
      await new Promise((attente) => setTimeout(attente, 250));
    }
  }

  arreter(): void {
    this.actif.set(false);
    this.flux?.getTracks().forEach((t) => t.stop());
    this.flux = undefined;
  }

  ngOnDestroy(): void {
    this.detruit = true;
    this.arreter();
  }
}
