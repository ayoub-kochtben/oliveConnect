import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { EtapeTournee, etapesActives, etatEtape, Tournee, tonnes } from './chef-equipe.modeles';
import { ChefEquipeService } from './chef-equipe.service';

function etape(changement: Partial<EtapeTournee>): EtapeTournee {
  return {
    ordre: 1, demandeId: 'd1', numeroDemande: 'D-0001', vergerId: 'v1', nomVerger: 'Verger Nord', agriculteurId: 'a1',
    nomAgriculteur: 'Ali Ben Salah', type: 'URGENTE', quantiteEstimeeKg: 3500, quantiteRecolteeKg: null, avancementPourcent: null,
    statutVerger: null, retiree: null, motifRetrait: null, ...changement,
  };
}

describe('Espace du chef d’équipe', () => {
  it('affiche « À venir » tant que rien n’est saisi, puis l’état du verger, et « Retiré » pour un verger retiré', () => {
    expect(etatEtape(etape({})).libelle).toBe('À venir');
    expect(etatEtape(etape({ statutVerger: 'EN_RECOLTE' })).libelle).toBe('En récolte');
    expect(etatEtape(etape({ statutVerger: 'RECOLTE' })).libelle).toBe('Récolté');
    expect(etatEtape(etape({ retiree: true, statutVerger: 'EN_RECOLTE' })).libelle).toBe('Retiré');
  });

  it('ne compte pas les vergers retirés dans les étapes à récolter', () => {
    const tournee = { etapes: [etape({ ordre: 1 }), etape({ ordre: 2, retiree: true })] } as Tournee;
    expect(etapesActives(tournee).map((candidate) => candidate.ordre)).toEqual([1]);
  });

  it('écrit les quantités en kilos ou en tonnes', () => {
    expect(tonnes(850)).toBe('850 kg');
    expect(tonnes(4700)).toBe('4,7 t');
  });

  it('appelle les adresses de l’espace du chef d’équipe', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(ChefEquipeService);
    const api = TestBed.inject(HttpTestingController);

    service.tournees('A_VENIR').subscribe();
    expect(api.expectOne((requete) => requete.url === '/api/chef-equipe/tournees' && requete.params.get('periode') === 'A_VENIR').request.method).toBe('GET');
    service.demarrer('t1', { controles: [], presences: [], commentaire: null }).subscribe();
    expect(api.expectOne('/api/chef-equipe/tournees/t1/demarrer').request.method).toBe('POST');
    service.saisir('t1', 2, { quantiteRecolteeKg: 100, avancementPourcent: 25, statutVerger: 'EN_RECOLTE' }).subscribe();
    const saisie = api.expectOne('/api/chef-equipe/tournees/t1/etapes/2');
    expect(saisie.request.method).toBe('PUT');
    expect(saisie.request.body.quantiteRecolteeKg).toBe(100);
    service.livrer('t1').subscribe();
    expect(api.expectOne('/api/chef-equipe/tournees/t1/livrer').request.method).toBe('POST');
    api.verify();
  });
});
