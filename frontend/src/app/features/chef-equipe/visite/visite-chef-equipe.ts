import { Injectable } from '@angular/core';

import { EtatVisiteGuidee } from '../../../shared/visite-guidee/etat-visite-guidee';
import { EtapeVisite } from '../../../shared/visite-guidee/visite-guidee';

/** Les 5 étapes de la visite de l'espace du chef d'équipe ; chaque cible est un attribut data-visite. */
export const ETAPES_VISITE_CHEF_EQUIPE: EtapeVisite[] = [
  { cible: 'aujourdhui', titre: 'Votre tournée du jour', texte: 'Les vergers à récolter, les ressources et la consigne du responsable de collecte. « Démarrer » le jour prévu.' },
  { cible: 'tournees', titre: 'Mes tournées', texte: 'Les tournées à venir et celles déjà terminées, avec ce qui a été récolté et pesé.' },
  { cible: 'signaler', titre: 'Signaler un problème', texte: 'Panne, ressource absente, accès impossible : la logistique et la collecte sont prévenues tout de suite.' },
  { cible: 'aide', titre: 'Besoin d’aide ?', texte: 'Chaque écran a son aide : touchez « ? » en haut à droite.' },
  { cible: 'cloche', titre: 'Notifications', texte: 'La cloche vous prévient d’une nouvelle tournée, d’une ressource remplacée ou d’une tournée annulée.' },
];

/** État de la visite guidée de l'espace du chef d'équipe. */
@Injectable({ providedIn: 'root' })
export class VisiteChefEquipe extends EtatVisiteGuidee {}
