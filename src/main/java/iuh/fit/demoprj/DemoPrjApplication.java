package iuh.fit.demoprj;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class DemoPrjApplication {

    public static void main(String[] args) {
        SpringApplication.run(DemoPrjApplication.class, args);
    }

}


