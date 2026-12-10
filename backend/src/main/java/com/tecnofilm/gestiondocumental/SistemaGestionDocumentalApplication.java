package com.tecnofilm.gestiondocumental;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class SistemaGestionDocumentalApplication {

    public static void main(String[] args) {
        SpringApplication.run(SistemaGestionDocumentalApplication.class, args);
    }

}

