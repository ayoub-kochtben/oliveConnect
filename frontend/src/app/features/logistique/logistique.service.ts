import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

import {
  AccueilLogistique, Calendrier, Commande, CommandeRequete, Indisponibilite, IndisponibiliteRequete, OptionsRemplacement, Stock,
  TourneeLogistique, TypeRessource, VerificationIndisponibilite,
} from './logistique.modeles';

const ADRESSE = '/api/logistique';

/** Appels au serveur de l'espace du responsable logistique. */
@Injectable({ providedIn: 'root' })
export class LogistiqueService {
  private readonly http = inject(HttpClient);

  accueil(): Observable<AccueilLogistique> {
    return this.http.get<AccueilLogistique>(`${ADRESSE}/accueil`);
  }

  calendrier(du: string, au: string, type: TypeRessource | null): Observable<Calendrier> {
    const params: Record<string, string> = { du, au };
    if (type) params['type'] = type;
    return this.http.get<Calendrier>(`${ADRESSE}/calendrier`, { params });
  }

  indisponibilites(): Observable<Indisponibilite[]> {
    return this.http.get<Indisponibilite[]>(`${ADRESSE}/indisponibilites`);
  }

  verifierIndisponibilite(requete: IndisponibiliteRequete): Observable<VerificationIndisponibilite> {
    return this.http.post<VerificationIndisponibilite>(`${ADRESSE}/indisponibilites/verification`, requete);
  }

  declarerIndisponibilite(requete: IndisponibiliteRequete): Observable<Indisponibilite> {
    return this.http.post<Indisponibilite>(`${ADRESSE}/indisponibilites`, requete);
  }

  annulerIndisponibilite(id: string): Observable<Indisponibilite> {
    return this.http.post<Indisponibilite>(`${ADRESSE}/indisponibilites/${id}/annuler`, {});
  }

  optionsRemplacement(tourneeId: string, ressourceId: string): Observable<OptionsRemplacement> {
    return this.http.get<OptionsRemplacement>(`${ADRESSE}/tournees/${tourneeId}/remplacements/options`, { params: { ressourceId } });
  }

  remplacer(tourneeId: string, ancienneRessourceId: string, nouvelleRessourceId: string, motif: string): Observable<TourneeLogistique> {
    return this.http.post<TourneeLogistique>(`${ADRESSE}/tournees/${tourneeId}/remplacements`, { ancienneRessourceId, nouvelleRessourceId, motif });
  }

  traiterProbleme(tourneeId: string, identifiant: string, reponse: string | null, indisponibleJusquAu: string | null): Observable<TourneeLogistique> {
    return this.http.post<TourneeLogistique>(`${ADRESSE}/tournees/${tourneeId}/problemes/${identifiant}/traiter`, { reponse, indisponibleJusquAu });
  }

  commandes(): Observable<Commande[]> {
    return this.http.get<Commande[]>(`${ADRESSE}/approvisionnements`);
  }

  stocks(): Observable<Stock[]> {
    return this.http.get<Stock[]>(`${ADRESSE}/stocks`);
  }

  changerSeuil(materielId: string, seuilStock: number | null): Observable<Stock> {
    return this.http.put<Stock>(`${ADRESSE}/stocks/${materielId}/seuil`, { seuilStock });
  }

  creerCommande(requete: CommandeRequete): Observable<Commande> {
    return this.http.post<Commande>(`${ADRESSE}/approvisionnements`, requete);
  }

  changerCommande(id: string, action: 'commander' | 'recevoir' | 'annuler'): Observable<Commande> {
    return this.http.post<Commande>(`${ADRESSE}/approvisionnements/${id}/${action}`, {});
  }
}
