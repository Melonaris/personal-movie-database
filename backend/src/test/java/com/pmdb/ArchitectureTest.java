package com.pmdb;

import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.equivalentTo;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.nameMatching;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.model.entity.Entry;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.GenreRepository;
import com.pmdb.repository.SeriesSeasonRepository;
import com.pmdb.repository.TagRepository;
import com.pmdb.repository.WatchEventRepository;
import com.pmdb.repository.WatchthroughRepository;
import com.pmdb.security.SessionContext;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.EntityManager;
import java.lang.reflect.Field;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The layer rules of docs/architecture.md, checked on the compiled main classes. The last test makes sure the custom
 * rules really catch a violation.
 */
class ArchitectureTest {

	static final JavaClasses MAIN = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
		.importPackages("com.pmdb");

	/** No feature packages: everything lives in a layer or a supporting package. */
	static final ArchRule ONLY_LAYER_PACKAGES = classes().should()
		.resideInAnyPackage("com.pmdb", "com.pmdb.controller..", "com.pmdb.service..", "com.pmdb.model..",
				"com.pmdb.repository..", "com.pmdb.security..", "com.pmdb.config..", "com.pmdb.exception..");

	/** controller → service → repository; nobody calls upwards. */
	static final ArchRule LAYERS = layeredArchitecture().consideringOnlyDependenciesInLayers()
		.layer("Controller")
		.definedBy("com.pmdb.controller..")
		.layer("Service")
		.definedBy("com.pmdb.service..")
		.layer("Repository")
		.definedBy("com.pmdb.repository..")
		.whereLayer("Controller")
		.mayNotBeAccessedByAnyLayer()
		.whereLayer("Service")
		.mayOnlyBeAccessedByLayers("Controller")
		.whereLayer("Repository")
		.mayOnlyBeAccessedByLayers("Service");

	/** DTOs are the API contract and stay in the controller layer. */
	static final ArchRule DTOS_ONLY_IN_CONTROLLERS = noClasses().that()
		.resideOutsideOfPackage("com.pmdb.controller..")
		.should()
		.dependOnClassesThat()
		.resideInAPackage("com.pmdb.controller.dto..");

	/** Services, repositories and the model never know the controller layer at all. */
	static final ArchRule NOTHING_BELOW_KNOWS_CONTROLLERS = noClasses().that()
		.resideInAnyPackage("com.pmdb.service..", "com.pmdb.repository..", "com.pmdb.model..")
		.should()
		.dependOnClassesThat()
		.resideInAPackage("com.pmdb.controller..");

	/** Controllers don't touch repositories or entities (so they can't return an entity); mappers do the mapping. */
	static final ArchRule CONTROLLERS_ARE_THIN = noClasses().that()
		.resideInAPackage("com.pmdb.controller")
		.should()
		.dependOnClassesThat()
		.resideInAnyPackage("com.pmdb.repository..", "com.pmdb.model.entity..");

	/** DTOs are never JPA entities and never contain them. */
	static final ArchRule DTOS_ARE_NOT_ENTITIES = noClasses().that()
		.resideInAPackage("com.pmdb.controller.dto..")
		.should()
		.dependOnClassesThat()
		.resideInAnyPackage("com.pmdb.model.entity..", "jakarta.persistence..");

	/** No JPQL, native SQL or EntityManager outside the repository layer. */
	static final ArchRule ENTITY_MANAGER_ONLY_IN_REPOSITORIES = noClasses().that()
		.resideOutsideOfPackage("com.pmdb.repository..")
		.should()
		.dependOnClassesThat()
		.areAssignableTo(EntityManager.class);

	/** No reflection reads or writes of field values (reading annotations and declarations is fine). */
	static final ArchRule NO_REFLECTIVE_FIELD_ACCESS = noClasses().should()
		.callMethodWhere(target(owner(equivalentTo(Field.class)))
			.and(target(nameMatching("(get|set)(Boolean|Byte|Char|Short|Int|Long|Float|Double)?|setAccessible"))))
		.as("no class reads or writes field values via java.lang.reflect.Field");

	/** The repositories whose reads must always carry the session's visibility. */
	static final Set<String> GUARDED_REPOSITORIES = Stream
		.of(EntryRepository.class, TagRepository.class, GenreRepository.class, WatchEventRepository.class,
				WatchthroughRepository.class, SeriesSeasonRepository.class)
		.map(Class::getName)
		.collect(Collectors.toSet());

	/** Writes that return nothing the session couldn't see already. */
	static final Set<String> UNGUARDED_METHODS = Set.of("save", "saveAndFlush", "flush");

	/**
	 * Outside {@code repository/}, entries, labels and watch data are only read (or deleted) through repository
	 * methods that take a {@link SessionContext}. The inherited {@code findById} / {@code findAll} / {@code count}
	 * have no hidden filter.
	 */
	static final ArchRule REPOSITORIES_ONLY_THROUGH_SESSION_CONTEXT = classes().that()
		.resideOutsideOfPackage("com.pmdb.repository..")
		.should(new ArchCondition<JavaClass>(
				"call the entry, label and watch-data repositories only through methods taking a SessionContext") {
			@Override
			public void check(JavaClass item, ConditionEvents events) {
				for (JavaMethodCall call : item.getMethodCallsFromSelf()) {
					if (!GUARDED_REPOSITORIES.contains(call.getTargetOwner().getName())
							|| UNGUARDED_METHODS.contains(call.getName())) {
						continue;
					}
					boolean withContext = call.getTarget()
						.getRawParameterTypes()
						.stream()
						.anyMatch(t -> t.isEquivalentTo(SessionContext.class));
					if (!withContext) {
						events.add(SimpleConditionEvent.violated(call, call.getDescription()));
					}
				}
			}
		});

	@Test
	void noFeaturePackages() {
		ONLY_LAYER_PACKAGES.check(MAIN);
	}

	@Test
	void controllerServiceRepository() {
		LAYERS.check(MAIN);
		NOTHING_BELOW_KNOWS_CONTROLLERS.check(MAIN);
		CONTROLLERS_ARE_THIN.check(MAIN);
	}

	@Test
	void dtosStayInTheControllerLayer() {
		DTOS_ONLY_IN_CONTROLLERS.check(MAIN);
		DTOS_ARE_NOT_ENTITIES.check(MAIN);
	}

	@Test
	void queriesOnlyInRepositories() {
		ENTITY_MANAGER_ONLY_IN_REPOSITORIES.check(MAIN);
	}

	@Test
	void noReflectionOnEntityValues() {
		NO_REFLECTIVE_FIELD_ACCESS.check(MAIN);
	}

	@Test
	void hiddenFilteredRepositoriesAreOnlyCalledWithASessionContext() {
		REPOSITORIES_ONLY_THROUGH_SESSION_CONTEXT.check(MAIN);
	}

	/** The custom rules do catch violations (checked against the deliberately bad class below). */
	@Test
	void theRulesCatchViolations() {
		JavaClasses bad = new ClassFileImporter().importClasses(BadService.class);
		assertThatThrownBy(() -> REPOSITORIES_ONLY_THROUGH_SESSION_CONTEXT.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("findById");
		assertThatThrownBy(() -> NO_REFLECTIVE_FIELD_ACCESS.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("Field.set");
	}

	/** A service that breaks the rules; never instantiated. */
	@SuppressWarnings("unused")
	static class BadService {

		Object leak(EntryRepository entries, UUID id) {
			return entries.findById(id);
		}

		void write(Entry entry) throws Exception {
			Field title = Entry.class.getDeclaredField("title");
			title.set(entry, "x");
		}

	}

}
