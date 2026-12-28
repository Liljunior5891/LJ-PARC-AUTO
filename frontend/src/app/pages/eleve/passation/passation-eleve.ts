import { Component, HostListener, OnDestroy, OnInit, effect, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { EspaceEleveService } from '../../../core/services/espace-eleve.service';
import { CameraPassation } from './camera-passation';
import { CodesPassation } from './codes-passation';
import { CopieOuverte } from './copie-ouverte';
import { EnvoiPassation } from './envoi-passation';
import { MediasPassation } from './medias-passation';
import { RemisePassation } from './remise-passation';
import { ReponsesPassation } from './reponses-passation';
import { SurveillancePassation } from './surveillance-passation';
import { TempsPassation } from './temps-passation';

/**
 * Ecran de passation. Tout ce que fait l'eleve est garde sur l'appareil
 * d'abord (reponses, sorties, remise), puis envoye au serveur des que le reseau
 * le permet : une coupure ne fait rien perdre et ne bloque pas l'examen.
 * <p>
 * Surveillance : plein ecran, sortie de l'onglet ou de l'application, copier-
 * coller, clic droit, raccourcis et impression sont detectes et notes. Les
 * captures d'ecran ne peuvent pas etre bloquees par un navigateur ; le filigrane
 * au nom de l'eleve rend toute photo de l'ecran reconnaissable.
 */
@Component({
  selector: 'app-passation-eleve',
  imports: [FormsModule],
  providers: [CameraPassation, CodesPassation, CopieOuverte, EnvoiPassation, MediasPassation, RemisePassation, ReponsesPassation, SurveillancePassation, TempsPassation],
  templateUrl: './passation-eleve.html',
  styleUrl: './passation-eleve.scss',
  host: {
    '(document:visibilitychange)': 'surveillance.surVisibilite()',
    '(window:blur)': 'surveillance.surPerteFocus()',
    '(window:focus)': 'surveillance.surFocus()',
    '(document:fullscreenchange)': 'surveillance.surPleinEcran()',
    '(document:copy)': 'surveillance.surCopie($event)',
    '(document:cut)': 'surveillance.surCopie($event)',
    '(document:paste)': 'surveillance.surCollage($event)',
    '(document:contextmenu)': 'surveillance.surClicDroit($event)',
    '(document:keydown)': 'surveillance.surTouche($event)',
    '(document:keyup)': 'surveillance.surToucheRelachee($event)',
    '(window:beforeprint)': 'surveillance.surImpression()'
  }
})
export class PassationEleve implements OnInit, OnDestroy {
  private readonly service = inject(EspaceEleveService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  readonly camera = inject(CameraPassation);
  readonly codes = inject(CodesPassation);
  readonly copie = inject(CopieOuverte);
  readonly envoi = inject(EnvoiPassation);
  readonly illustrations = inject(MediasPassation);
  readonly remise = inject(RemisePassation);
  readonly reponses = inject(ReponsesPassation);
  readonly surveillance = inject(SurveillancePassation);
  readonly temps = inject(TempsPassation);

  private minuterie?: ReturnType<typeof setInterval>;
  readonly batterieFaible = signal<number | null>(null);

  constructor() {
    // Copie terminee, quel qu'en soit le chemin : la camera s'eteint et l'ecran redevient normal.
    effect(() => {
      if (this.copie.terminee()) {
        this.camera.arreterCamera();
        if (document.fullscreenElement) {
          document.exitFullscreen().catch(() => undefined);
        }
      }
    });
  }

  ngOnInit(): void {
    this.copie.copieId = Number(this.route.snapshot.paramMap.get('copieId'));
    if (!this.service.jeton && !this.service.lireCopie(this.copie.copieId)) {
      this.router.navigate(['/eleve'], { replaceUrl: true });
      return;
    }
    this.copie.c = this.service.lireCopie(this.copie.copieId);
    if (this.copie.c) {
      this.illustrations.chargerMedias(this.copie.c.passation);
    }
    if (this.copie.copieId < 0) {
      // Copie commencee avec le sujet telecharge : le serveur l'apprendra au retour du reseau.
      this.envoi.synchroniser();
    } else {
      this.envoi.rafraichirDepuisServeur();
    }
    this.minuterie = setInterval(() => this.temps.chaqueSeconde(), 1000);
    this.surveillerBatterie();
    if (this.copie.c?.entree) {
      this.camera.demarrerCamera();
    }
  }

  ngOnDestroy(): void {
    clearInterval(this.minuterie);
    clearTimeout(this.envoi.synchroPrevue);
    this.camera.arreterCamera();
    Object.values(this.illustrations.medias()).forEach((u) => URL.revokeObjectURL(u));
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => undefined);
    }
  }

  filigrane(): string[] {
    const p = this.copie.p;
    if (!p) {
      return [];
    }
    const heure = new Date(this.temps.maintenant()).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
    return Array.from({ length: 48 }, () => `${p.eleve} · ${p.matricule} · ${heure}`);
  }

  entrer(): void {
    if (!this.copie.c) {
      return;
    }
    if (this.copie.p?.pleinEcran && this.surveillance.pleinEcranPossible) {
      document.documentElement.requestFullscreen().catch(() => undefined);
    }
    this.copie.c.entree = true;
    this.copie.garder();
    this.camera.demarrerCamera();
  }

  aller(i: number): void {
    if (!this.copie.c || !this.copie.p || i < 0 || i >= this.copie.p.questions.length) {
      return;
    }
    if (!this.copie.p.retourArriere && i < this.copie.c.position) {
      return;
    }
    this.copie.c.position = i;
    this.copie.garder();
  }

  private surveillerBatterie(): void {
    const n = navigator as Navigator & { getBattery?: () => Promise<{ level: number; charging: boolean;
      addEventListener: (t: string, f: () => void) => void }> };
    n.getBattery?.().then((b) => {
      const lire = () => this.batterieFaible.set(!b.charging && b.level < 0.2 ? Math.round(b.level * 100) : null);
      lire();
      b.addEventListener('levelchange', lire);
      b.addEventListener('chargingchange', lire);
    }).catch(() => undefined);
  }

  retourEspace(): void {
    this.router.navigate(['/eleve/examens']);
  }

  @HostListener('window:online')
  surRetourReseau(): void {
    this.copie.enLigne.set(true);
    this.surveillance.incident('RETOUR_RESEAU');
    this.envoi.synchroniser();
  }

  @HostListener('window:offline')
  surPerteReseau(): void {
    this.copie.enLigne.set(false);
    this.surveillance.incident('PERTE_RESEAU');
  }

  @HostListener('window:beforeunload', ['$event'])
  surDepart(e: BeforeUnloadEvent): void {
    if (this.copie.c?.entree && !this.copie.terminee()) {
      e.preventDefault();
      e.returnValue = '';
    }
  }

  /** Session expiree : la copie reste sur l'appareil, elle sera reprise apres la reconnexion. */
  reconnecter(): void {
    this.service.oublierSession();
    this.router.navigate(['/eleve'], { queryParams: { code: this.service.dernierCode } });
  }
}
