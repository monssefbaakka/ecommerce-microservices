## 📝 Description

Décris brièvement les changements apportés par cette PR.

> Exemple : Ajoute la réservation de stock dans product-service, appelée par order-service via OpenFeign, avec tests et Swagger.

---

## 🔧 Type de changement

Coche la/les case(s) concernée(s) :

- [ ] Bug fix (modification non-rupture qui corrige un problème)
- [ ] Nouvelle fonctionnalité (modification non-rupture qui ajoute une fonctionnalité)
- [ ] Breaking change (modification qui impacte les fonctionnalités existantes)
- [ ] Documentation uniquement
- [ ] Refactor (amélioration du code sans changement de comportement)

---

## 📦 Détails des changements

| Composant | Fichier(s) | Rôle |
|-----------|------------|------|
| | | |
| | | |

---

## 🧪 Comment tester

### Prérequis
- Java 21
- Docker Desktop (en cours d'exécution)

### Lancer la plateforme
```bash
# Tous les services, la gateway, Eureka, PostgreSQL et RabbitMQ
docker compose -f infra/docker-compose.yml --profile app up -d --build --wait
```

Ou un seul service depuis l'IDE (voir `docs/development.md` pour les variables à exporter) :
```bash
docker compose -f infra/docker-compose.yml up -d     # PostgreSQL et RabbitMQ seulement
cd services/<service>
./mvnw spring-boot:run
```

### Vérifier les endpoints
| Ressource | URL |
|-----------|-----|
| API via la gateway | `http://localhost:8090/api/...` |
| Swagger UI d'un service | `http://localhost:8081/swagger-ui.html` à `:8084` |
| OpenAPI JSON d'un service | `http://localhost:8081/v3/api-docs` à `:8084` |

### Lancer les tests
```bash
# Dans chaque service modifié (Docker requis pour Testcontainers)
cd services/<service>
./mvnw verify
```

---

## ✅ Checklist avant merge

- [ ] Le code compile sans erreur (`./mvnw compile` dans chaque service modifié)
- [ ] Les tests passent (`./mvnw verify` dans chaque service modifié)
- [ ] La documentation Swagger est accessible (`/swagger-ui.html`)
- [ ] Le README a été mis à jour si nécessaire
- [ ] Aucun changement breaking sur les API existantes (ou documenté ci-dessus)
- [ ] Le style de code respecte les conventions du projet

---

## 📎 Informations complémentaires

- **Issue liée :** #
- **Branche source :** `nom-de-ta-branche`
- **Branche cible :** `main`
- **Dernier commit :** `hash-du-commit`

---

*Merci de contribuer au projet ! 🚀*