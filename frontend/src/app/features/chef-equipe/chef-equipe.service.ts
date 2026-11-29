import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

import { DepartRequete, FicheVerger, Periode, ProblemeRequete, SaisieRequete, Tournee } from './chef-equipe.modeles';

const ADRESSE = '/api/chef-equipe/tournees';

/** Appels au serveur de l'espace du chef d'équipe. Le serveur ne renvoie que les tournées de ce chef. */
@Injectable({ providedIn: 'root' })
export class ChefEquipeService {
  private readonly http = inject(HttpClient);

  tournees(periode: Periode): Observable<Tournee[]> {
    return this.http.get<Tournee[]>(ADRESSE, { params: { periode } });
  }

  tournee(id: string): Observable<Tournee> {
    return this.http.get<Tournee>(`${ADRESSE}/${id}`);
  }

  ficheVerger(id: string, ordre: number): Observable<FicheVerger> {
    return this.http.get<FicheVerger>(`${ADRESSE}/${id}/etapes/${ordre}/verger`);
  }

  demarrer(id: string, requete: DepartRequete): Observable<Tournee> {
    return this.http.post<Tournee>(`${ADRESSE}/${id}/demarrer`, requete);
  }

  saisir(id: string, ordre: number, requete: SaisieRequete): Observable<Tournee> {
    return this.http.put<Tournee>(`${ADRESSE}/${id}/etapes/${ordre}`, requete);
  }

  retirer(id: string, ordre: number, motif: string): Observable<Tournee> {
    return this.http.post<Tournee>(`${ADRESSE}/${id}/etapes/${ordre}/retirer`, { motif });
  }

  signaler(id: string, requete: ProblemeRequete): Observable<Tournee> {
    return this.http.post<Tournee>(`${ADRESSE}/${id}/problemes`, requete);
  }

  livrer(id: string): Observable<Tournee> {
    return this.http.post<Tournee>(`${ADRESSE}/${id}/livrer`, {});
  }
}
