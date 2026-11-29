/** Modèles de l'espace du responsable logistique (miroirs des classes Java du même nom). */

export type TypeRessource = 'TRACTEUR' | 'BENNE' | 'OUVRIER' | 'MATERIEL';
export type StatutTournee = 'PLANIFIEE' | 'EN_COURS' | 'LIVREE' | 'CLOTUREE' | 'ANNULEE';
export type MotifIndisponibilite = 'PANNE' | 'REVISION' | 'CONGE' | 'AUTRE';
export type StatutApprovisionnement = 'A_COMMANDER' | 'COMMANDEE' | 'RECUE' | 'ANNULEE';
export type TypeATraiter = 'CONFLIT' | 'PROBLEME' | 'STOCK';

export interface AccueilLogistique {
  date: string;
  disponibilites: { type: TypeRessource; libelle: string; total: number; libresAujourdhui: number; libresDemain: number }[];
  indisponiblesAujourdhui: number;
  aTraiter: ATraiter[];
  charge: { date: string; tournees: number; bennes: number; ouvriers: number; tracteurs: number }[];
  commandesEnCours: number;
}

export interface ATraiter {
  type: TypeATraiter;
  titre: string;
  detail: string;
  tourneeId: string | null;
  ressourceId: string | null;
  problemeIdentifiant: string | null;
  date: string | null;
}

export interface CaseCalendrier {
  date: string;
  tourneeId: string | null;
  numeroTournee: string | null;
  statutTournee: StatutTournee | null;
  indisponibiliteId: string | null;
  motif: MotifIndisponibilite | null;
  libelleMotif: string | null;
  conflit: boolean;
}

export interface LigneCalendrier {
  ressourceId: string;
  code: string;
  type: TypeRessource;
  libelleType: string;
  nom: string;
  capaciteKg: number | null;
  nomEquipe: string | null;
  etat: string;
  libelleEtat: string;
  cases: CaseCalendrier[];
}

export interface Calendrier {
  du: string;
  au: string;
  jours: string[];
  lignes: LigneCalendrier[];
  conflits: number;
}

export interface TourneeConcernee {
  id: string;
  numero: string;
  date: string;
  nomChefEquipe: string;
  libelleStatut: string;
}

export interface Indisponibilite {
  id: string;
  ressourceId: string;
  codeRessource: string;
  libelleType: string;
  nomRessource: string;
  debut: string;
  fin: string;
  motif: MotifIndisponibilite;
  libelleMotif: string;
  detail: string | null;
  nomAuteur: string;
  tournees: TourneeConcernee[];
}

export interface IndisponibiliteRequete {
  ressourceId: string;
  debut: string;
  fin: string;
  motif: MotifIndisponibilite | null;
  detail: string | null;
}

export interface VerificationIndisponibilite {
  erreurs: Record<string, string>;
  tournees: TourneeConcernee[];
}

export interface AffectationTournee {
  ressourceId: string;
  type: TypeRessource;
  code: string;
  nom: string;
  capaciteKg: number | null;
  nomEquipe: string | null;
}

export interface TourneeLogistique {
  id: string;
  numero: string;
  date: string;
  libelleStatut: string;
  statut: StatutTournee;
  nomChefEquipe: string;
  nomPressoir: string;
  quantiteEstimeeKg: number;
  affectations: AffectationTournee[];
  problemes: { identifiant: string; libelleType: string; codeRessource: string | null; description: string; traite: boolean; nomAuteur: string }[];
  remplacements: { ancienCode: string; nouveauCode: string; motif: string }[];
}

export interface Candidate {
  id: string;
  code: string;
  type: TypeRessource;
  nom: string;
  capaciteKg: number | null;
  nomEquipe: string | null;
}

export interface OptionsRemplacement {
  tournee: TourneeLogistique;
  ancienne: AffectationTournee;
  candidates: Candidate[];
}

export interface Commande {
  id: string;
  numero: string;
  materielId: string | null;
  codeMateriel: string | null;
  designation: string;
  quantite: number;
  fournisseur: string | null;
  statut: StatutApprovisionnement;
  libelleStatut: string;
  dateDemande: string;
  dateLivraisonPrevue: string | null;
  dateReception: string | null;
  nomAuteur: string;
}

export interface Stock {
  id: string;
  code: string;
  nom: string;
  quantite: number;
  seuilStock: number | null;
  sousLeSeuil: boolean;
  enCommande: number;
}

export interface CommandeRequete {
  materielId: string | null;
  designation: string | null;
  quantite: number | null;
  fournisseur: string | null;
  dateLivraisonPrevue: string | null;
  dejaCommandee: boolean;
}

// --- Apparence ---

export const ICONES_RESSOURCE: Record<TypeRessource, string> = { TRACTEUR: '🚜', BENNE: '🧺', OUVRIER: '👷', MATERIEL: '🪢' };

export const TYPES_RESSOURCE: { code: TypeRessource; libelle: string }[] = [
  { code: 'TRACTEUR', libelle: 'Tracteurs' }, { code: 'BENNE', libelle: 'Bennes' },
  { code: 'OUVRIER', libelle: 'Ouvriers' }, { code: 'MATERIEL', libelle: 'Matériel' },
];

export const MOTIFS: { code: MotifIndisponibilite; libelle: string }[] = [
  { code: 'PANNE', libelle: 'Panne' }, { code: 'REVISION', libelle: 'Révision' }, { code: 'CONGE', libelle: 'Congé' }, { code: 'AUTRE', libelle: 'Autre' },
];

export const COULEURS_COMMANDE: Record<StatutApprovisionnement, string> = {
  A_COMMANDER: 'bg-amber-100 text-amber-800',
  COMMANDEE: 'bg-sky-100 text-sky-800',
  RECUE: 'bg-olive-100 text-olive-900',
  ANNULEE: 'bg-gray-200 text-gray-700',
};

/** Date au format AAAA-MM-JJ, avec un décalage en jours. */
export function jour(decalage = 0, depuis = new Date()): string {
  const date = new Date(depuis);
  date.setDate(date.getDate() + decalage);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

/** Lundi de la semaine qui contient cette date. */
export function lundi(date: Date): Date {
  const resultat = new Date(date);
  const decalage = (resultat.getDay() + 6) % 7;
  resultat.setDate(resultat.getDate() - decalage);
  return resultat;
}

/** Ce qu'affiche une case du calendrier, et ses couleurs. */
export function apparenceCase(laCase: CaseCalendrier): { texte: string; classes: string } | null {
  if (laCase.conflit) return { texte: `${laCase.numeroTournee} !`, classes: 'border-l-4 border-amber-600 bg-amber-100 text-amber-900' };
  if (laCase.indisponibiliteId) return { texte: laCase.libelleMotif ?? 'Indisponible', classes: 'border-l-4 border-red-600 bg-red-50 text-red-800' };
  if (laCase.tourneeId) return { texte: laCase.numeroTournee ?? '', classes: 'border-l-4 border-olive-700 bg-olive-100 text-olive-900' };
  return null;
}
