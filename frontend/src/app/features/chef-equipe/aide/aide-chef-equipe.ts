import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

import { GABARIT_AIDE, GuideAide, PageAide, QuestionAide } from '../../../shared/aide/page-aide';

const GUIDES: GuideAide[] = [
  {
    titre: 'Démarrer la tournée du jour',
    page: '/chef-equipe',
    lien: '/chef-equipe',
    etapes: [
      'Sur « Aujourd’hui », vérifiez les vergers, les ressources et la consigne.',
      'Touchez « Démarrer la tournée » : cochez les ressources présentes et indiquez les ouvriers présents par équipe.',
      'Une ressource absente ? Décochez-la : la logistique et la collecte sont prévenues pour la remplacer.',
      '« Confirmer le départ » : chaque agriculteur est prévenu que l’équipe arrive.',
    ],
  },
  {
    titre: 'Saisir la récolte d’un verger',
    page: '/chef-equipe/tournees',
    lien: '/chef-equipe',
    etapes: [
      'Ouvrez la tournée en cours puis le verger en cours de récolte.',
      'Indiquez la quantité récoltée (les boutons + 100 et + 500 ajoutent au total).',
      'Choisissez l’avancement ; « Terminé » passe le verger à « Récolté ».',
      '« Enregistrer » : l’agriculteur suit l’avancement en direct.',
    ],
  },
  {
    titre: 'Livrer au pressoir',
    page: '/chef-equipe/tournees',
    lien: '/chef-equipe',
    etapes: [
      'Quand chaque verger est « Récolté », touchez « Livrer au pressoir ».',
      'Vérifiez le récapitulatif : un dépassement de la capacité des bennes est signalé.',
      '« Confirmer le départ vers le pressoir » : le pressoir est prévenu et pèsera chaque benne.',
    ],
  },
  {
    titre: 'Signaler un problème',
    page: '/chef-equipe/signaler',
    lien: '/chef-equipe/signaler',
    etapes: [
      'Ouvrez « Signaler », choisissez le type (panne, ressource absente, accès impossible…).',
      'Pour une panne, choisissez la ressource concernée.',
      'Décrivez en quelques mots puis envoyez : la logistique et la collecte sont prévenues tout de suite.',
    ],
  },
];

const QUESTIONS: QuestionAide[] = [
  {
    question: 'Pourquoi je ne peux pas démarrer ma tournée ?',
    reponse: 'Une tournée ne démarre que le jour prévu. Si elle est prévue un autre jour, elle apparaît dans « Tournées », onglet « À venir ».',
  },
  {
    question: 'Un verger n’est pas mûr ou inaccessible',
    reponse: 'Dans la tournée, ouvrez le verger puis « Retirer ce verger de la tournée » avec le motif : sa demande sera replanifiée par la collecte.',
  },
  {
    question: 'Je ne peux pas livrer',
    reponse: 'Chaque verger encore dans la tournée doit être « Récolté ». Terminez la saisie ou retirez le verger qui n’a pas pu être récolté.',
  },
  {
    question: 'À quoi servent les quantités que je saisis ?',
    reponse: 'Au pressoir, le poids de chaque benne est partagé entre les vergers au prorata de ce que vous avez récolté : chaque agriculteur reçoit la bonne part.',
  },
  {
    question: 'Une ressource a été remplacée',
    reponse: 'Le responsable logistique peut remplacer une ressource en panne ou absente. Vous êtes prévenu et le remplacement apparaît dans la tournée.',
  },
];

/** Page /chef-equipe/aide : guides et questions du chef d'équipe. */
@Component({
  selector: 'app-aide-chef-equipe',
  imports: [RouterLink],
  template: GABARIT_AIDE,
})
export class AideChefEquipe extends PageAide {
  protected readonly tousLesGuides = GUIDES;
  protected readonly toutesLesQuestions = QUESTIONS;
  protected readonly accueil = '/chef-equipe';
  readonly titreContact = 'Un souci sur le terrain ?';
  readonly texteContact = 'Utilisez « Signaler » : le responsable logistique et le responsable de collecte sont prévenus immédiatement.';
}
