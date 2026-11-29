import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

import { EtatSource, ImportDonnees, PageImports, ResultatImport, SourceImport, VerificationFichier } from './imports.modeles';

const ADRESSE = '/api/administration/imports';

/** Appels au serveur de la page « Imports » (réservée à l'administrateur). */
@Injectable({ providedIn: 'root' })
export class ImportsService {
  private readonly http = inject(HttpClient);

  sources(): Observable<EtatSource[]> {
    return this.http.get<EtatSource[]>(`${ADRESSE}/sources`);
  }

  journal(source: SourceImport | null, resultat: ResultatImport | null, page: number, taille = 20): Observable<PageImports> {
    let params = new HttpParams().set('page', page).set('taille', taille);
    if (source) params = params.set('source', source);
    if (resultat) params = params.set('resultat', resultat);
    return this.http.get<PageImports>(ADRESSE, { params });
  }

  consulter(id: string): Observable<ImportDonnees> {
    return this.http.get<ImportDonnees>(`${ADRESSE}/${id}`);
  }

  /** Le fichier est protégé par le jeton : on le télécharge, puis le navigateur l'enregistre. */
  refus(id: string): Observable<Blob> {
    return this.http.get(`${ADRESSE}/${id}/refus`, { responseType: 'blob' });
  }

  lancerTout(): Observable<ImportDonnees[]> {
    return this.http.post<ImportDonnees[]>(`${ADRESSE}/lancer`, {});
  }

  lancer(source: SourceImport): Observable<ImportDonnees[]> {
    return this.http.post<ImportDonnees[]>(`${ADRESSE}/${source}/lancer`, {});
  }

  verifier(source: SourceImport, fichier: File): Observable<VerificationFichier> {
    return this.http.post<VerificationFichier>(`${ADRESSE}/${source}/verification`, this.formulaire(fichier));
  }

  importer(source: SourceImport, fichier: File): Observable<ImportDonnees> {
    return this.http.post<ImportDonnees>(`${ADRESSE}/${source}/fichier`, this.formulaire(fichier));
  }

  private formulaire(fichier: File): FormData {
    const formulaire = new FormData();
    formulaire.append('fichier', fichier, fichier.name);
    return formulaire;
  }
}
