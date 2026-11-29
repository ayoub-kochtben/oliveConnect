import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { apparenceCase, CaseCalendrier, jour, lundi } from './logistique.modeles';
import { LogistiqueService } from './logistique.service';

function laCase(changement: Partial<CaseCalendrier>): CaseCalendrier {
  return {
    date: '2026-12-02', tourneeId: null, numeroTournee: null, statutTournee: null, indisponibiliteId: null, motif: null,
    libelleMotif: null, conflit: false, ...changement,
  };
}

describe('Espace logistique', () => {
  it('affiche une case de calendrier : libre, tournée, indisponible, ou conflit en priorité', () => {
    expect(apparenceCase(laCase({}))).toBeNull();
    expect(apparenceCase(laCase({ tourneeId: 't1', numeroTournee: 'T-0042' }))?.texte).toBe('T-0042');
    expect(apparenceCase(laCase({ indisponibiliteId: 'i1', libelleMotif: 'Panne' }))?.texte).toBe('Panne');
    const conflit = apparenceCase(laCase({ tourneeId: 't1', numeroTournee: 'T-0042', indisponibiliteId: 'i1', conflit: true }));
    expect(conflit?.texte).toBe('T-0042 !');
    expect(conflit?.classes).toContain('amber');
  });

  it('commence la semaine le lundi', () => {
    expect(jour(0, lundi(new Date(2026, 11, 3)))).toBe('2026-11-30');
    expect(jour(0, lundi(new Date(2026, 11, 6)))).toBe('2026-11-30');
    expect(jour(0, lundi(new Date(2026, 11, 7)))).toBe('2026-12-07');
  });

  it('appelle les adresses de l’espace logistique', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(LogistiqueService);
    const api = TestBed.inject(HttpTestingController);

    service.calendrier('2026-11-30', '2026-12-06', 'BENNE').subscribe();
    const calendrier = api.expectOne((requete) => requete.url === '/api/logistique/calendrier');
    expect(calendrier.request.params.get('type')).toBe('BENNE');
    service.remplacer('t1', 'r1', 'r2', 'Panne').subscribe();
    const remplacement = api.expectOne('/api/logistique/tournees/t1/remplacements');
    expect(remplacement.request.body).toEqual({ ancienneRessourceId: 'r1', nouvelleRessourceId: 'r2', motif: 'Panne' });
    service.changerCommande('c1', 'recevoir').subscribe();
    expect(api.expectOne('/api/logistique/approvisionnements/c1/recevoir').request.method).toBe('POST');
    api.verify();
  });
});
