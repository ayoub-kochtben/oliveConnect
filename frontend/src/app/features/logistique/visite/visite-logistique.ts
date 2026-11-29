import { Injectable } from '@angular/core';

import { EtatVisiteGuidee } from '../../../shared/visite-guidee/etat-visite-guidee';
import { EtapeVisite } from '../../../shared/visite-guidee/visite-guidee';

/** Les 5 étapes de la visite de l'espace du responsable logistique ; chaque cible est un attribut data-visite. */
export const ETAPES_VISITE_LOGISTIQUE: EtapeVisite[] = [
  { cible: 'accueil', titre: 'À traiter', texte: 'Ressource indisponible dans une tournée, panne signalée par un chef d’équipe, matériel sous son seuil : tout arrive ici.' },
  { cible: 'calendrier', titre: 'Calendrier', texte: 'Chaque ressource jour par jour : tournées, indisponibilités et conflits à régler par un remplacement.' },
  { cible: 'ressources', titre: 'Ressources et équipes', texte: 'Tracteurs, bennes, ouvriers saisonniers, matériel et équipes d’ouvriers.' },
  { cible: 'approvisionnements', titre: 'Approvisionnements', texte: 'Stock du matériel, seuils et commandes : une commande reçue s’ajoute au stock.' },
  { cible: 'aide', titre: 'Besoin d’aide ?', texte: 'Chaque écran a son aide : touchez « ? » en haut à droite.' },
];

/** État de la visite guidée de l'espace du responsable logistique. */
@Injectable({ providedIn: 'root' })
export class VisiteLogistique extends EtatVisiteGuidee {}
