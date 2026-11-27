package com.tecnofilm.gestiondocumental.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Documentación OpenAPI / Swagger UI para la API REST de Tecnofilm.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI tecnofilmOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Sistema Integral de Gestión Documental - Tecnofilm S.A.C.")
                        .version("0.3.0")
                        .description("API REST empresarial para centralización, digitalización histórica, búsqueda y control documental.")
                        .contact(new Contact()
                                .name("Área de Sistemas - Tecnofilm S.A.C.")
                                .email("sistemas@tecnofilm.local")));
    }
}
