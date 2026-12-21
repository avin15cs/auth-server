package io.github.avin15cs.authserver.config;

import io.github.avin15cs.authserver.client.ClientMetadataRepository;
import io.github.avin15cs.authserver.client.EnabledRegisteredClientRepository;
import io.github.avin15cs.authserver.security.LocalUserPrincipal;
import java.util.List;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.jackson.SecurityJacksonModules;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.client.JdbcRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;

@Configuration
public class OAuthPersistenceConfig {

    @Bean
    JdbcRegisteredClientRepository jdbcRegisteredClientRepository(JdbcOperations jdbc) {
        return new JdbcRegisteredClientRepository(jdbc);
    }

    @Bean
    @Primary
    RegisteredClientRepository registeredClientRepository(
            JdbcRegisteredClientRepository delegate,
            ClientMetadataRepository metadata) {
        return new EnabledRegisteredClientRepository(delegate, metadata);
    }

    @Bean
    OAuth2AuthorizationService authorizationService(
            JdbcOperations jdbc,
            RegisteredClientRepository clients) {
        var validator = BasicPolymorphicTypeValidator.builder()
                .allowIfSubType(LocalUserPrincipal.class)
                // LocalUserPrincipal uses List.copyOf; accept both immutable list implementations.
                .allowIfSubType(List.of().getClass())
                .allowIfSubType(List.of("").getClass());
        JsonMapper mapper = JsonMapper.builder()
                .addModules(SecurityJacksonModules.getModules(getClass().getClassLoader(), validator))
                .build();
        var service = new JdbcOAuth2AuthorizationService(jdbc, clients);
        service.setAuthorizationRowMapper(
                new JdbcOAuth2AuthorizationService.JsonMapperOAuth2AuthorizationRowMapper(clients, mapper));
        service.setAuthorizationParametersMapper(
                new JdbcOAuth2AuthorizationService.JsonMapperOAuth2AuthorizationParametersMapper(mapper));
        return service;
    }

    @Bean
    OAuth2AuthorizationConsentService authorizationConsentService(
            JdbcOperations jdbc,
            RegisteredClientRepository clients) {
        return new JdbcOAuth2AuthorizationConsentService(jdbc, clients);
    }
}
