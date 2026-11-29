import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { ImportsService } from './imports.service';

describe('ImportsService', () => {
  it('filtre le journal et envoie le fichier sous le nom « fichier »', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(ImportsService);
    const api = TestBed.inject(HttpTestingController);

    service.journal('MATURITE', 'PARTIEL', 2).subscribe();
    const journal = api.expectOne((requete) => requete.url === '/api/administration/imports');
    expect(journal.request.params.get('source')).toBe('MATURITE');
    expect(journal.request.params.get('resultat')).toBe('PARTIEL');
    expect(journal.request.params.get('page')).toBe('2');

    service.verifier('METEO', new File(['delegation;date'], 'meteo_20261201.csv')).subscribe();
    const verification = api.expectOne('/api/administration/imports/METEO/verification');
    expect((verification.request.body as FormData).get('fichier')).toBeInstanceOf(File);
    api.verify();
  });
});
