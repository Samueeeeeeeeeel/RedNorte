package cl.duoc.rednorte;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.TimeZone;

@SpringBootApplication(scanBasePackages = "cl.duoc.rednorte")
@EntityScan(basePackages = "cl.duoc.rednorte")
@EnableJpaRepositories(basePackages = "cl.duoc.rednorte")
@EnableScheduling
public class RedNorteApplication {

    @PostConstruct
    public void init() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Santiago"));
    }

    public static void main(String[] args) {
        SpringApplication.run(RedNorteApplication.class, args);
    }
}