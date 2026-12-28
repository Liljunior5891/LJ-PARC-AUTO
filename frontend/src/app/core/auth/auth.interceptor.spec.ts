import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AuthService } from './auth.service';
import { authInterceptor } from './auth.interceptor';
import { VerrouService } from '../services/verrou.service';
import { environment } from '../../../environments/environment';

describe('lectures refusees par le verrou', () => {
  const url = `${environment.apiUrl}/pdv/articles/caisse`;
  const refus = { status: 423, statusText: 'Locked' };
  const auth = { token: 'a', utilisateur: () => ({ id: 1 }) };
  let http: HttpClient;
  let serveur: HttpTestingController;
  let verrou: VerrouService;

  beforeEach(() => {
    auth.token = 'a';
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting(),
        { provide: AuthService, useValue: auth }
      ]
    });
    http = TestBed.inject(HttpClient);
    serveur = TestBed.inject(HttpTestingController);
    verrou = TestBed.inject(VerrouService);
  });

  const deverrouiller = () => (verrou as unknown as { deverrouiller(): void }).deverrouiller();
  const refuser = () => serveur.expectOne(url).flush({ code: 'ECRAN_VERROUILLE' }, refus);

  it('repartent une fois le code saisi', () => {
    let recu: unknown = null;
    http.get(url).subscribe((r) => (recu = r));
    refuser();
    expect(recu).toBeNull();
    expect(verrou.verrouille()).toBeTrue();
    deverrouiller();
    serveur.expectOne(url).flush(['riz']);
    expect(recu).toEqual(['riz']);
  });

  it("n'attendent qu'une fois par adresse", () => {
    let refuses = 0;
    http.get(url).subscribe({ error: () => refuses++ });
    refuser();
    http.get(url).subscribe({ error: () => refuses++ });
    refuser();
    expect(refuses).toBe(1);
    deverrouiller();
    serveur.expectOne(url).flush([]);
  });

  it("ne repartent pas pour l'utilisateur suivant", () => {
    let refuse = false;
    http.get(url).subscribe({ error: () => (refuse = true) });
    refuser();
    auth.token = 'b';
    deverrouiller();
    serveur.expectNone(url);
    expect(refuse).toBeTrue();
  });
});
