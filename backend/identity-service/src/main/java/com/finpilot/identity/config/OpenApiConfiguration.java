package com.finpilot.identity.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(info = @Info(
        title = "FinPilot Identity API",
        version = "v1",
        description = "Account registration, login, and short-lived bearer token issuance."))
public class OpenApiConfiguration {
}
