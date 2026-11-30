package pt.ua.tqs.flexmotion_cycles.acceptance;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import io.cucumber.spring.CucumberContextConfiguration;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;

/** Full application with PostgreSQL in a container for the acceptance scenarios. */
@CucumberContextConfiguration
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, AcceptanceClockConfiguration.class,
        TestAccounts.class})
@ActiveProfiles("it")
@AutoConfigureMockMvc
public class CucumberSpringConfiguration {
}
