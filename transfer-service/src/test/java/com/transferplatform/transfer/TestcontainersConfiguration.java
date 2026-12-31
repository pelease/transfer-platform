package com.transferplatform.transfer;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"))
                .withCopyFileToContainer(
                        MountableFile.forHostPath("../docker/postgres/init/02-transfer-db.sql"),
                        "/docker-entrypoint-initdb.d/02-transfer-db.sql"
                );
    }

    @Bean
    DynamicPropertyRegistrar postgresProperties(PostgreSQLContainer postgreSQLContainer) {
        return registry ->
                registry.add("spring.datasource.url", () -> "jdbc:postgresql://%s:%d/transfer_db"
                        .formatted(postgreSQLContainer.getHost(), postgreSQLContainer.getMappedPort(5432)));
    }
}
