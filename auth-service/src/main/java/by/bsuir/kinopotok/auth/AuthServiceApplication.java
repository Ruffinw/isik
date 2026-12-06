package by.bsuir.kinopotok.auth;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.ApplicationRunner;

@SpringBootApplication(scanBasePackages = "by.bsuir.kinopotok")
public class AuthServiceApplication {
    public static void main(String[] args) { SpringApplication.run(AuthServiceApplication.class, args); }

    @Bean
    ApplicationRunner bootstrap(AuthService service) {
        return args -> service.bootstrapAdmin(System.getenv("BOOTSTRAP_ADMIN_EMAIL"),
                System.getenv("BOOTSTRAP_ADMIN_PASSWORD"));
    }
}
