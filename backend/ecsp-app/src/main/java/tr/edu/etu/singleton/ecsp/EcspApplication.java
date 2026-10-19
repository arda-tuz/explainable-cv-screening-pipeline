package tr.edu.etu.singleton.ecsp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Spring Boot entry point of ECSP (ARC-01). Not a pattern participant: the pattern objects are
 * built by the plain-Java composition root {@code EcspAssembly} and exposed as beans by {@code
 * EcspConfiguration} (section 3). Placed in the root package so that component and entity scanning
 * cover {@code api}, {@code infrastructure.config} and {@code infrastructure.persistence} without
 * extra annotations (there are no Spring Data repository interfaces, DEC-DB-03); domain and
 * application classes carry no Spring annotations, so scanning them finds nothing.
 */
@SpringBootApplication(
    exclude = UserDetailsServiceAutoConfiguration.class) // no in-memory user (17.2.3)
public class EcspApplication {

  /**
   * Starts the application.
   *
   * @param args command-line arguments passed to Spring Boot
   */
  public static void main(String[] args) {
    SpringApplication.run(EcspApplication.class, args);
  }
}
