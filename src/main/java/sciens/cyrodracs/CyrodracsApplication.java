package sciens.cyrodracs;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@EnableCyrodracs
public class CyrodracsApplication {

    public static void main(String[] args) {
        SpringApplication.run(CyrodracsApplication.class, args);
    }

}
