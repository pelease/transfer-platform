package com.transferplatform.account;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@TestConfiguration(proxyBeanMethods = false)
//@Profile("test")
public class TestcontainersConfiguration {

    @Bean
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"))
                .withCopyFileToContainer(
                        MountableFile.forHostPath("../docker/postgres/init/01-databases.sql"),
                        "/docker-entrypoint-initdb.d/01-databases.sql"
                );
    }

    @Bean
    DynamicPropertyRegistrar postgresProperties(PostgreSQLContainer postgreSQLContainer) {
        return registry ->
            registry.add("spring.datasource.url", () -> "jdbc:postgresql://%s:%d/account_db"
                    .formatted(postgreSQLContainer.getHost(), postgreSQLContainer.getMappedPort(5432)));
    }
}
