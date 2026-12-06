package com.example.minibank.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * <b>Meta-annotazione</b> (lezione 13): raccoglie in un nome solo tutto ciò che serve a un test di integrazione.
 * <ul>
 *   <li>applicazione completa ({@code @SpringBootTest}) con profilo {@code test} e {@code MockMvc};</li>
 *   <li>PostgreSQL e MongoDB veri in container ({@link ContainerCondivisi});</li>
 *   <li>tabelle svuotate prima di ogni test ({@code pulizia-database.sql}).</li>
 * </ul>
 * Tutti i test che la usano hanno la stessa configurazione, quindi Spring riusa lo stesso contesto:
 * l'applicazione parte una volta sola.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@ImportTestcontainers(ContainerCondivisi.class)
@Sql("/pulizia-database.sql")
public @interface TestDiIntegrazione {
}
