package iuh.fit.demoprj.config;

import iuh.fit.demoprj.model.entity.*;
import iuh.fit.demoprj.model.enums.Role;
import iuh.fit.demoprj.repository.*;

import java.math.BigDecimal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class DataInitializer {
    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);
    // Minimum length for a seeded admin password. The admin seed is opt-in
    // only: both homegear.admin.seed-email and homegear.admin.seed-password
    // must be set (e.g. via .env). There is no demo admin account and no
    // hardcoded password anywhere in the code.
    private static final int MIN_SEED_PASSWORD_LENGTH = 12;

    @Bean
    CommandLineRunner seedData(UserAccountRepository accounts, CategoryRepository categories,
                                ProductRepository products, PasswordEncoder encoder,
                                @Value("${homegear.admin.seed-email:}") String seedAdminEmail,
                                @Value("${homegear.admin.seed-password:}") String seedAdminPassword) {
        return args -> {
            if (accounts.count() == 0) {
                seedAdminAccount(accounts, encoder, seedAdminEmail, seedAdminPassword);
            }
            if (categories.count() == 0) {
                Category kitchen = categories.save(new Category("Thiết bị nhà bếp"));
                Category smart = categories.save(new Category("Thiết bị thông minh"));
                products.save(new Product("Nồi chiên không dầu", new BigDecimal("1890000"), 20,
                        "Nồi chiên dung tích lớn, tiết kiệm dầu.", kitchen));
                products.save(new Product("Ổ cắm thông minh Wi-Fi", new BigDecimal("350000"), 50,
                        "Điều khiển thiết bị từ xa bằng điện thoại.", smart));
            }
        };
    }

    private void seedAdminAccount(UserAccountRepository accounts, PasswordEncoder encoder,
                                  String seedAdminEmail, String seedAdminPassword) {
        if (seedAdminEmail == null || seedAdminEmail.isBlank()
                || seedAdminPassword == null || seedAdminPassword.isBlank()) {
            log.warn("No admin seed configured (homegear.admin.seed-email / "
                    + "homegear.admin.seed-password are blank); no admin account was created. "
                    + "Set both once for the first setup, then change the password after logging in.");
            return;
        }
        String email = seedAdminEmail.trim().toLowerCase();
        if (accounts.findByEmailIgnoreCase(email).isPresent()) {
            return;
        }
        if (seedAdminPassword.length() < MIN_SEED_PASSWORD_LENGTH) {
            log.warn("Admin seed password must be at least {} characters; "
                    + "no admin account was created.", MIN_SEED_PASSWORD_LENGTH);
            return;
        }
        accounts.save(new UserAccount("Administrator", email,
                encoder.encode(seedAdminPassword), Role.ADMIN));
        log.warn("Seeded admin account {} from configuration. Change its password "
                + "after the first login and remove the seed credentials.", email);
    }
}
