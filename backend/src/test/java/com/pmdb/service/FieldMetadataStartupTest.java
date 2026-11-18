package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.BackendApplication;
import com.pmdb.TestcontainersConfiguration;
import com.pmdb.exception.FieldMappingException;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.NestedExceptionUtils;

/**
 * The real app refuses to start when code and {@code field_definition} don't match. Starts the whole application
 * (own Postgres container) with an extra test-only migration that breaks the mapping.
 */
class FieldMetadataStartupTest {

	@Test
	void appRefusesToStartOnABrokenMapping() {
		SpringApplicationBuilder app = new SpringApplicationBuilder(BackendApplication.class, TestcontainersConfiguration.class)
			.web(WebApplicationType.NONE)
			.properties("spring.flyway.locations=classpath:db/migration,classpath:db/broken-mapping");

		assertThatThrownBy(app::run)
			.extracting(NestedExceptionUtils::getMostSpecificCause)
			.isInstanceOf(FieldMappingException.class)
			.extracting(Throwable::getMessage, InstanceOfAssertFactories.STRING)
			.contains("'favorite' has a field_definition row but no field in code")
			.contains("'description' is declared in code but has no field_definition row");
	}

}
