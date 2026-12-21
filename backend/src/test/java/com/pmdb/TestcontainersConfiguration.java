package com.pmdb;

import com.pmdb.security.AuthTestSupport;
import com.pmdb.security.TestProxyFilter;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	static final String JWKS_URI = "app.sso.jwks-uri";

	/** The SSO service's public keys: the tests' own ones, unless the run named others ({@link TestBackendApplication}). */
	@Bean
	DynamicPropertyRegistrar ssoKeys() {
		return registry -> registry.add(JWKS_URI,
				() -> System.getProperty(JWKS_URI, AuthTestSupport.jwksUri()));
	}

	@Bean
	TestProxyFilter testProxyFilter() {
		return new TestProxyFilter();
	}

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse("postgres:17"));
	}

}
