package com.example.minibank.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.config.EnableMongoAuditing;

/**
 * Attiva l'auditing di Spring Data MongoDB: i campi {@code @CreatedDate} e {@code @LastModifiedDate}
 * dei documenti vengono valorizzati automaticamente a ogni salvataggio.
 */
@Configuration
@EnableMongoAuditing
public class MongoConfig {
}
