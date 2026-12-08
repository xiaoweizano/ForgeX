package ${project.packageName};

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Application entry point. MyBatis-Plus auto-configuration registers every {@code @Mapper}
 * interface under the application package, so providers may contribute mappers from any
 * sub-package without declaring a fixed mapper package here.
 */
@SpringBootApplication
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
