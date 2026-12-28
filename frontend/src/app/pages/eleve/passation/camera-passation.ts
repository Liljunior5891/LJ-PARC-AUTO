import { Injectable, inject, signal } from '@angular/core';
import { EspaceEleveService } from '../../../core/services/espace-eleve.service';
import { ExamenHorsLigneService } from '../../../core/services/examen-hors-ligne.service';
import { CopieOuverte } from './copie-ouverte';
import { SurveillancePassation } from './surveillance-passation';

/** Photos de l'eleve prises a intervalle regulier quand l'examen le demande. */
@Injectable()
export class CameraPassation {
  private readonly service = inject(EspaceEleveService);
  private readonly horsLigne = inject(ExamenHorsLigneService);
  private readonly copie = inject(CopieOuverte);
  private readonly surveillance = inject(SurveillancePassation);

  private flux: MediaStream | null = null;
  private video: HTMLVideoElement | null = null;
  private minuteriePhotos?: ReturnType<typeof setInterval>;
  readonly cameraRefusee = signal(false);

  /**
   * Quand l'examen la demande : une photo de l'eleve toutes les N secondes,
   * envoyee si le reseau est la (hors ligne, la photo est simplement perdue).
   * Un refus est note au journal de la copie.
   */
  demarrerCamera(): void {
    const p = this.copie.p ?? this.copie.c?.passation;
    if (!p?.camera || this.flux || this.copie.terminee()) {
      return;
    }
    if (!navigator.mediaDevices?.getUserMedia) {
      this.cameraRefusee.set(true);
      this.surveillance.incident('CAMERA_REFUSEE', 'Camera indisponible sur cet appareil');
      return;
    }
    navigator.mediaDevices.getUserMedia({ video: { width: 320, height: 240, facingMode: 'user' }, audio: false })
      .then((flux) => {
        this.flux = flux;
        this.cameraRefusee.set(false);
        const v = document.createElement('video');
        v.muted = true;
        v.playsInline = true;
        v.srcObject = flux;
        v.setAttribute('aria-label', 'Votre camera');
        Object.assign(v.style, {
          position: 'fixed', right: '12px', bottom: '12px', width: '96px', height: '72px', objectFit: 'cover',
          borderRadius: '8px', border: '2px solid #fff', boxShadow: '0 2px 8px rgba(0,0,0,.3)', zIndex: '60'
        });
        document.body.appendChild(v);
        v.play().catch(() => undefined);
        this.video = v;
        setTimeout(() => this.prendrePhoto(), 3000);
        this.minuteriePhotos = setInterval(() => this.prendrePhoto(), Math.max(15, p.cameraIntervalleSecondes) * 1000);
      })
      .catch((e) => {
        this.cameraRefusee.set(true);
        this.surveillance.incident('CAMERA_REFUSEE', String(e?.name ?? 'Refus'));
      });
  }

  private prendrePhoto(): void {
    const v = this.video;
    if (!v || !v.videoWidth || !this.copie.c || this.copie.c.remise || this.copie.terminee()) {
      return;
    }
    const toile = document.createElement('canvas');
    toile.width = 320;
    toile.height = Math.round(320 * v.videoHeight / v.videoWidth);
    toile.getContext('2d')?.drawImage(v, 0, 0, toile.width, toile.height);
    toile.toBlob((b) => {
      if (!b || !this.copie.c) {
        return;
      }
      if (navigator.onLine && this.copie.copieId > 0) {
        this.service.envoyerPhoto(this.copie.copieId, b).subscribe({ error: () => undefined });
      } else {
        // Hors ligne : la photo attend sur l'appareil, envoyee avec son heure au retour du reseau.
        this.horsLigne.ajouterAttente({ examenId: this.copie.c.passation.examenId, type: 'PHOTO', contenu: b,
          le: new Date(Date.now() + this.copie.c.decalage).toISOString() }).catch(() => undefined);
      }
    }, 'image/jpeg', 0.6);
  }

  arreterCamera(): void {
    clearInterval(this.minuteriePhotos);
    this.flux?.getTracks().forEach((t) => t.stop());
    this.flux = null;
    this.video?.remove();
    this.video = null;
  }
}
