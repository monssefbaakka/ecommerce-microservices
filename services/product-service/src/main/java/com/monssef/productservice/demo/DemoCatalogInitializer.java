package com.monssef.productservice.demo;

import com.monssef.productservice.category.Category;
import com.monssef.productservice.category.CategoryRepository;
import com.monssef.productservice.product.Product;
import com.monssef.productservice.product.ProductRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Fills an empty catalog at startup, so that the shop has something to show right after
 * "docker compose up". Opt-in (app.demo-data), and never touches a catalog that already has
 * a category or a product. Not a Flyway migration: those also run on the production database.
 */
@Slf4j
@Component
public class DemoCatalogInitializer implements ApplicationRunner {

    private record DemoProduct(String name, String description, String price, int stock) {
    }

    private record DemoCategory(String name, String description, List<DemoProduct> products) {
    }

    // One product out of stock and one almost: the shop shows both cases
    private static final List<DemoCategory> CATALOG = List.of(
            new DemoCategory("Téléphones", "Smartphones et téléphones reconditionnés", List.of(
                    new DemoProduct("Nova X1", "Écran OLED 6,1 pouces, 128 Go, deux jours d'autonomie.", "599.00", 25),
                    new DemoProduct("Nova X1 Pro", "Écran 120 Hz, 256 Go, triple capteur photo.", "899.00", 12),
                    new DemoProduct("Pixelia Lite", "Compact, 64 Go, idéal pour un premier smartphone.", "249.00", 40),
                    new DemoProduct("Nova X0 reconditionné", "Grade A, batterie neuve, garanti un an.", "329.00", 2))),
            new DemoCategory("Ordinateurs", "Portables, mini PC et écrans", List.of(
                    new DemoProduct("Altus 14", "Portable 14 pouces, 16 Go de RAM, SSD 512 Go, 1,2 kg.", "1099.00", 10),
                    new DemoProduct("Altus 16 Studio", "Portable 16 pouces pour la création, 32 Go de RAM, SSD 1 To.", "1899.00", 5),
                    new DemoProduct("Mini PC Cubo", "Silencieux, 16 Go de RAM, SSD 512 Go, Wi-Fi 6.", "479.00", 18),
                    new DemoProduct("Écran Vista 27", "27 pouces, QHD, pied réglable en hauteur.", "289.00", 22))),
            new DemoCategory("Audio", "Casques, écouteurs et enceintes", List.of(
                    new DemoProduct("Casque Onda", "Réduction de bruit active, 30 heures d'autonomie.", "199.00", 30),
                    new DemoProduct("Écouteurs Pico", "Sans fil, résistants à l'eau, boîtier de charge.", "79.90", 60),
                    new DemoProduct("Enceinte Terra", "Bluetooth, portable, douze heures d'écoute.", "89.00", 35),
                    new DemoProduct("Barre de son Aria", "2.1 canaux, caisson de basses sans fil.", "249.00", 0))),
            new DemoCategory("Maison connectée", "Éclairage, sécurité et confort", List.of(
                    new DemoProduct("Ampoule Lumo", "Connectée, blanc chaud à blanc froid, compatible Matter.", "14.90", 150),
                    new DemoProduct("Thermostat Calor", "Programmation à distance, économies d'énergie.", "139.00", 20),
                    new DemoProduct("Caméra Vigie", "Intérieure, vision nocturne, stockage local.", "59.00", 28),
                    new DemoProduct("Prise Watti", "Mesure la consommation, commande vocale.", "19.90", 90))),
            new DemoCategory("Accessoires", "Claviers, souris et chargeurs", List.of(
                    new DemoProduct("Clavier Tacto", "Mécanique, rétroéclairé, disposition AZERTY.", "109.00", 26),
                    new DemoProduct("Souris Glide", "Ergonomique, sans fil, silencieuse.", "49.90", 45),
                    new DemoProduct("Chargeur Volt 65 W", "Deux ports USB-C et un port USB-A.", "39.90", 80),
                    new DemoProduct("Sac Nomade", "Compartiment portable 16 pouces, tissu recyclé.", "69.00", 33))));

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final boolean enabled;

    public DemoCatalogInitializer(CategoryRepository categoryRepository, ProductRepository productRepository,
                                  @Value("${app.demo-data:false}") boolean enabled) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.enabled = enabled;
    }

    // One transaction: the whole catalog or nothing, never half of it left behind by a crash
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        if (categoryRepository.count() > 0 || productRepository.count() > 0) {
            log.info("Demo catalog not created: the catalog is not empty");
            return;
        }
        CATALOG.forEach(this::create);
        log.info("Demo catalog created: {} categories, {} products",
                CATALOG.size(), CATALOG.stream().mapToInt(category -> category.products().size()).sum());
    }

    private void create(DemoCategory demo) {
        Category category = new Category();
        category.setName(demo.name());
        category.setDescription(demo.description());
        Category saved = categoryRepository.save(category);
        demo.products().forEach(line -> {
            Product product = new Product();
            product.setName(line.name());
            product.setDescription(line.description());
            product.setPrice(new BigDecimal(line.price()));
            product.setStock(line.stock());
            product.setCategory(saved);
            productRepository.save(product);
        });
    }
}
