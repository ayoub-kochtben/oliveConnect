// Redirige /api et /ws vers l'API Spring Boot pendant le développement (npm start).
// Port 8081 par défaut ; si ce port est pris sur le poste (Oracle…), lancer l'API et l'interface avec la même
// variable d'environnement PORT_API (ex. 8082).
const cible = `http://localhost:${process.env.PORT_API || 8081}`;

export default {
  '/api': { target: cible, secure: false },
  '/ws': { target: cible, secure: false, ws: true },
};
