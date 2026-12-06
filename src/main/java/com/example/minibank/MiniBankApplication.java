package com.example.minibank;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * {@code @ConfigurationPropertiesScan} (lezione 08): registra come bean tutte le classi
 * annotate con {@code @ConfigurationProperties} nei package dell'applicazione.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class MiniBankApplication {

	public static void main(String[] args) {
		SpringApplication.run(MiniBankApplication.class, args);
	}

}
