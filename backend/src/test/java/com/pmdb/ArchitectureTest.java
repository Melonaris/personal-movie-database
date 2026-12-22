package com.pmdb;

import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.equivalentTo;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.nameMatching;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.repository.CastRoleRepository;
import com.pmdb.repository.CollectionChildRepository;
import com.pmdb.repository.CollectionMemberRepository;
import com.pmdb.repository.CollectionReachRepository;
import com.pmdb.repository.RankingMaintenanceRepository;
import com.pmdb.repository.CollectionRepository;
import com.pmdb.repository.ComposerRepository;
import com.pmdb.repository.FilmmakerRepository;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.EntryShortRepository;
import com.pmdb.repository.EpisodeReleaseRepository;
import com.pmdb.repository.GenreRepository;
import com.pmdb.repository.NetworkRepository;
import com.pmdb.repository.PersonRepository;
import com.pmdb.repository.RoundEntryRepository;
import com.pmdb.repository.SavedSearchRepository;
import com.pmdb.repository.SeriesCheckRepository;
import com.pmdb.repository.SeriesSeasonRepository;
import com.pmdb.repository.StudioRepository;
import com.pmdb.repository.TagRepository;
import com.pmdb.repository.WatchEventRepository;
import com.pmdb.repository.WatchthroughRepository;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import java.lang.invoke.MethodHandle;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.BeanWrapperImpl;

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

	/** The Criteria API builds queries too, so it belongs in the repository layer as well. */
	static final ArchRule CRITERIA_ONLY_IN_REPOSITORIES = noClasses().that()
		.resideOutsideOfPackage("com.pmdb.repository..")
		.should()
		.dependOnClassesThat()
		.resideInAPackage("jakarta.persistence.criteria..");

	/** Controllers never see raw JSON trees; request and response DTOs are typed. */
	static final ArchRule CONTROLLERS_USE_NO_JSON_NODE = noClasses().that()
		.resideInAPackage("com.pmdb.controller..")
		.should()
		.dependOnClassesThat()
		.haveFullyQualifiedName("tools.jackson.databind.JsonNode")
		.orShould()
		.dependOnClassesThat()
		.haveFullyQualifiedName("com.fasterxml.jackson.databind.JsonNode");

	/** The model depends on no other layer ("every layer may use model/"). */
	static final ArchRule MODEL_DEPENDS_ON_NO_LAYER = noClasses().that()
		.resideInAPackage("com.pmdb.model..")
		.should()
		.dependOnClassesThat()
		.resideInAnyPackage("com.pmdb.service..", "com.pmdb.repository..", "com.pmdb.controller..", "com.pmdb.config..");

	/**
	 * No package cycles between the top-level packages, supporting packages included (review R26): {@code security}
	 * depends on {@code service} and {@code model} only, {@code config} wires {@code security} and {@code service},
	 * {@code exception} depends on nothing, and nobody depends back on {@code config}.
	 */
	static final ArchRule NO_PACKAGE_CYCLES = slices().matching("com.pmdb.(*)..").should().beFreeOfCycles();

	/**
	 * No reflection reads, writes or invocations on entity values (reading annotations and declarations is fine):
	 * neither {@code java.lang.reflect.Field} / {@code Method.invoke} / {@code MethodHandle.invoke*}, nor Spring's
	 * {@code BeanWrapper}, {@code DirectFieldAccessor} and {@code ReflectionUtils}.
	 */
	static final ArchRule NO_REFLECTIVE_FIELD_ACCESS = noClasses().should()
		.callMethodWhere(target(owner(equivalentTo(Field.class)))
			.and(target(nameMatching("(get|set)(Boolean|Byte|Char|Short|Int|Long|Float|Double)?|setAccessible"))))
		.orShould()
		.callMethodWhere(target(owner(equivalentTo(Method.class))).and(target(nameMatching("invoke"))))
		.orShould()
		.callMethodWhere(target(owner(equivalentTo(MethodHandle.class))).and(target(nameMatching("invoke.*"))))
		.orShould()
		.dependOnClassesThat()
		.haveNameMatching(
				"org\\.springframework\\.beans\\.(BeanWrapper.*|DirectFieldAccessor.*)|org\\.springframework\\.util\\.ReflectionUtils.*")
		.as("no class reads, writes or invokes entity values via reflection (Field, Method.invoke, MethodHandle, "
				+ "BeanWrapper, DirectFieldAccessor, ReflectionUtils)");

	/** The one repository method that may still take {@code boolean fullAccess}: the native pg_trgm query. */
	static final String NATIVE_EXCEPTION = EntryRepository.class.getName() + ".similarTitles";

	/**
	 * The hidden filter is {@code VisibilitySpecs} (review R24): no repository method takes a {@code boolean fullAccess}
	 * and filters on its own, except the documented native pg_trgm query {@code EntryRepository.similarTitles}. The
	 * parameter names come from {@code -parameters}, which Spring Boot's parent POM turns on; without them the rule
	 * fails instead of passing silently.
	 */
	static final ArchRule NO_FULL_ACCESS_FLAG_IN_REPOSITORIES = methods().that()
		.areDeclaredInClassesThat()
		.resideInAPackage("com.pmdb.repository..")
		.should(new ArchCondition<JavaMethod>(
				"take no boolean parameter named fullAccess (except " + NATIVE_EXCEPTION + ")") {
			@Override
			public void check(JavaMethod method, ConditionEvents events) {
				if (method.getFullName().startsWith(NATIVE_EXCEPTION + "(")) {
					return;
				}
				Method reflected = method.reflect();
				if (reflected.isSynthetic()) {
					return;
				}
				for (Parameter parameter : reflected.getParameters()) {
					if (!parameter.isNamePresent()) {
						events.add(SimpleConditionEvent.violated(method,
								method.getFullName() + " was compiled without parameter names (-parameters)"));
					}
					else if (parameter.getType() == boolean.class && parameter.getName().equals("fullAccess")) {
						events.add(SimpleConditionEvent.violated(method,
								method.getFullName() + " takes boolean fullAccess; use VisibilitySpecs instead"));
					}
				}
			}
		});

	/**
	 * The repositories whose reads must always carry the session's visibility (plus those a build profile adds through
	 * {@link TestSupplement#GUARDED_REPOSITORIES}).
	 */
	static final Set<String> GUARDED_REPOSITORIES = Stream
		.concat(Stream
			.of(EntryRepository.class, TagRepository.class, GenreRepository.class, WatchEventRepository.class,
					WatchthroughRepository.class, SeriesSeasonRepository.class, SavedSearchRepository.class,
					PersonRepository.class, CastRoleRepository.class, ComposerRepository.class,
					FilmmakerRepository.class, StudioRepository.class, NetworkRepository.class,
					RoundEntryRepository.class, CollectionRepository.class, CollectionChildRepository.class,
					CollectionMemberRepository.class, EntryShortRepository.class, SeriesCheckRepository.class,
					EpisodeReleaseRepository.class)
			.map(Class::getName), TestSupplement.lines(TestSupplement.GUARDED_REPOSITORIES).stream())
		.collect(Collectors.toSet());

	/** Writes that return nothing the session couldn't see already. */
	static final Set<String> UNGUARDED_METHODS = Set.of("save", "saveAndFlush", "flush");

	/** {@code security/} depends only on {@code service/} and {@code model/} (review R27). */
	static final ArchRule SECURITY_DEPENDS_ONLY_ON_SERVICE_AND_MODEL = noClasses().that()
		.resideInAPackage("com.pmdb.security..")
		.should()
		.dependOnClassesThat()
		.resideInAnyPackage("com.pmdb.controller..", "com.pmdb.repository..", "com.pmdb.config..");

	/** {@code exception/} depends on nothing of the application (review R27). */
	static final ArchRule EXCEPTION_DEPENDS_ON_NOTHING = noClasses().that()
		.resideInAPackage("com.pmdb.exception..")
		.should()
		.dependOnClassesThat()
		.resideInAnyPackage("com.pmdb.controller..", "com.pmdb.service..", "com.pmdb.repository..", "com.pmdb.model..",
				"com.pmdb.security..", "com.pmdb.config..");

	/** Nothing depends on {@code config/} (review R27). */
	static final ArchRule NOTHING_DEPENDS_ON_CONFIG = noClasses().that()
		.resideOutsideOfPackage("com.pmdb.config..")
		.should()
		.dependOnClassesThat()
		.resideInAPackage("com.pmdb.config..");

	/** No static session lookup: only {@code security/} may touch the SecurityContextHolder (review R27). */
	static final ArchRule NO_STATIC_SESSION_LOOKUP = noClasses().that()
		.resideOutsideOfPackage("com.pmdb.security..")
		.should()
		.dependOnClassesThat()
		.haveFullyQualifiedName("org.springframework.security.core.context.SecurityContextHolder");

	/**
	 * The one reader of the session outside a controller parameter, {@code security/CurrentSession}, only picks the
	 * frontend build ({@code config/WebConfig}) and the handler mapping ({@code security/}); everything that returns
	 * data gets the {@code SessionContext} passed explicitly (review R49).
	 */
	static final ArchRule CURRENT_SESSION_ONLY_IN_SECURITY_AND_CONFIG = noClasses().that()
		.resideOutsideOfPackages("com.pmdb.security..", "com.pmdb.config..")
		.should()
		.dependOnClassesThat()
		.belongToAnyOf(com.pmdb.security.CurrentSession.class)
		.as("only security/ and config/ use CurrentSession");

	/**
	 * Services get the {@code SessionContext} from the request. Only the daily episode check (step 35), which has none,
	 * acts as {@code SessionContext.FULL}; its helpers get it passed (plus a build profile's own classes).
	 */
	static final ArchRule FULL_CONTEXT_ONLY_IN_THE_EPISODE_CHECK = noClasses().that()
		.resideInAnyPackage("com.pmdb.service..", "com.pmdb.controller..", "com.pmdb.config..")
		.and()
		.doNotHaveFullyQualifiedName("com.pmdb.service.EpisodeCheckService")
		.and(com.tngtech.archunit.base.DescribedPredicate.describe("are not a build profile's own",
				(JavaClass c) -> !TestSupplement.lines(TestSupplement.PROFILE_CLASSES).contains(c.getName())))
		.should()
		.accessField(SessionContext.class, "FULL");

	/** No Hibernate filter: hidden filtering is VisibilitySpecs only (review R27). */
	static final ArchRule NO_HIBERNATE_FILTERS = noClasses().should()
		.dependOnClassesThat()
		.haveNameMatching("org\\.hibernate\\.annotations\\.(Filter|FilterDef|Filters|FilterDefs|FilterJoinTable)")
		.as("no class uses a Hibernate filter");

	/**
	 * Full-only endpoints (docs/architecture.md → "Normal and full build", API surface) are controllers marked
	 * {@code @FullAccessOnly} and never {@code @Controller}s too: the normal handler mapping must not see them, or a
	 * normal session would get their answers (or a 405) instead of an unknown path's.
	 */
	static final ArchRule FULL_ACCESS_ONLY_CONTROLLERS = classes().that()
		.areAnnotatedWith(com.pmdb.security.FullAccessOnly.class)
		.should()
		.resideInAPackage("com.pmdb.controller")
		.andShould()
		.notBeMetaAnnotatedWith(org.springframework.stereotype.Controller.class);

	/**
	 * Repositories that hold nothing hidden-relevant: the collections' reach table, whose repository
	 * has no read method at all (only the maintenance write {@code rebuild}, see {@link #MAINTENANCE_CALLERS}); the
	 * ranking's maintenance statements (step 32), unfiltered by design but only ever called by {@code RankingService},
	 * which returns nothing from them ({@link #RANKING_MAINTENANCE_ONLY_FROM_THE_RANKING}); plus those a build profile
	 * adds through {@link TestSupplement#UNGUARDED_REPOSITORIES}.
	 */
	static final Set<String> UNGUARDED_REPOSITORIES = Stream
		.concat(Stream.of(CollectionReachRepository.class,
				RankingMaintenanceRepository.class).map(Class::getName),
				TestSupplement.lines(TestSupplement.UNGUARDED_REPOSITORIES).stream())
		.collect(Collectors.toSet());

	/**
	 * Every repository is either guarded ({@link #GUARDED_REPOSITORIES}) or explicitly unguarded
	 * ({@link #UNGUARDED_REPOSITORIES}), so a new one fails until somebody decides (review R27).
	 */
	static final ArchRule EVERY_REPOSITORY_IS_CLASSIFIED = classes().that()
		.resideInAPackage("com.pmdb.repository")
		.and()
		.areInterfaces()
		.and()
		.areAssignableTo(org.springframework.data.repository.Repository.class)
		.should(new ArchCondition<JavaClass>("be in GUARDED_REPOSITORIES or UNGUARDED_REPOSITORIES") {
			@Override
			public void check(JavaClass item, ConditionEvents events) {
				if (!GUARDED_REPOSITORIES.contains(item.getName()) && !UNGUARDED_REPOSITORIES.contains(item.getName())) {
					events.add(SimpleConditionEvent.violated(item, item.getName()
							+ " is neither guarded nor unguarded: add it to GUARDED_REPOSITORIES (it holds hidden-relevant data)"
							+ " or UNGUARDED_REPOSITORIES (it does not)"));
				}
			}
		});

	/**
	 * Outside {@code repository/}, entries, labels and watch data are only read (or deleted) through repository
	 * methods that take a {@link SessionContext}. The inherited {@code findById} / {@code findAll} / {@code count}
	 * have no hidden filter.
	 */
	static final ArchRule REPOSITORIES_ONLY_THROUGH_SESSION_CONTEXT = classes().that()
		.resideOutsideOfPackage("com.pmdb.repository..")
		.should(new ArchCondition<JavaClass>(
				"call the guarded repositories only through methods taking a SessionContext") {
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

	/**
	 * The link-only repository methods return hidden rows unfiltered (or, for the {@code CollectionRepository} ones,
	 * answer on the whole collection graph in both modes for the service's rules), so only the services that link may
	 * call them (R54): method (owner simple name + "." + name) to the allowed caller classes.
	 */
	static final java.util.Map<String, Set<String>> LINK_ONLY_CALLERS = java.util.Map.ofEntries(
			java.util.Map.entry("GenreRepository.findForLinking", Set.of("com.pmdb.service.LabelService")),
			java.util.Map.entry("PersonRepository.findForLinking",
					Set.of("com.pmdb.service.CastService", "com.pmdb.service.ImportService")),
			java.util.Map.entry("CastRoleRepository.rolePairsOf", Set.of("com.pmdb.service.CastService")),
			java.util.Map.entry("ComposerRepository.findForLinking", Set.of("com.pmdb.service.ComposerService")),
			java.util.Map.entry("FilmmakerRepository.findForLinking", Set.of("com.pmdb.service.FilmmakerService")),
			java.util.Map.entry("StudioRepository.findForLinking", Set.of("com.pmdb.service.LabelService")),
			java.util.Map.entry("NetworkRepository.findForLinking", Set.of("com.pmdb.service.LabelService")),
			// step 28: the loop check and the removal rule (28.3a: on the whole graph, whichever mode empties it)
			java.util.Map.entry("CollectionRepository.reaches", Set.of("com.pmdb.service.CollectionService")),
			java.util.Map.entry("CollectionRepository.parentsOf", Set.of("com.pmdb.service.CollectionService")),
			java.util.Map.entry("CollectionRepository.holdersOfTrashed", Set.of("com.pmdb.service.CollectionService")),
			java.util.Map.entry("CollectionRepository.isEmpty", Set.of("com.pmdb.service.CollectionService")));

	static final ArchRule LINK_ONLY_METHODS_ONLY_WHERE_THEY_LINK = onlyCalledFrom(LINK_ONLY_CALLERS,
			"call the link-only repository methods only from the services that link");

	/**
	 * The maintenance writes of derived data (step 28): the collections' reach table is rebuilt only by the services that
	 * change links or collections, in the same transaction ({@code CollectionService} after every such
	 * write, {@code ImportService} once after an import; plan.md → Feature 20, "Data model").
	 */
	static final java.util.Map<String, Set<String>> MAINTENANCE_CALLERS = java.util.Map.of(
			"CollectionReachRepository.rebuild",
			Set.of("com.pmdb.service.CollectionService", "com.pmdb.service.ImportService"),
			// step 28.2: the collections' advisory lock, the same writers; 28.15: and the trash's restore, which brings
			// back memberships a concurrent removal could otherwise count as empty
			"CollectionReachRepository.lock",
			Set.of("com.pmdb.service.CollectionService", "com.pmdb.service.ImportService",
					"com.pmdb.service.TrashService"));

	static final ArchRule MAINTENANCE_WRITES_ONLY_WHERE_COLLECTIONS_CHANGE = onlyCalledFrom(MAINTENANCE_CALLERS,
			"call the maintenance writes only from the services that change what they derive from");

	/**
	 * Step 32: the ranking's maintenance statements (its lock and the rebuild after a permanent delete) work on every
	 * round and entry unfiltered, so no class but {@code RankingService} may use {@link RankingMaintenanceRepository}
	 * at all (any method, any dependency; plan.md → Feature 14 "Permanent delete and the rounds").
	 */
	static final ArchRule RANKING_MAINTENANCE_ONLY_FROM_THE_RANKING = noClasses().that()
		.doNotHaveFullyQualifiedName("com.pmdb.service.RankingService")
		.and()
		.doNotHaveFullyQualifiedName(RankingMaintenanceRepository.class.getName())
		.should()
		.dependOnClassesThat()
		.haveFullyQualifiedName(RankingMaintenanceRepository.class.getName());

	/** The methods in {@code callers} (owner simple name + "." + name) are called only from their listed classes. */
	static ArchRule onlyCalledFrom(java.util.Map<String, Set<String>> callers, String description) {
		return classes().should(new ArchCondition<JavaClass>(description) {
			@Override
			public void check(JavaClass item, ConditionEvents events) {
				for (JavaMethodCall call : item.getMethodCallsFromSelf()) {
					String key = call.getTargetOwner().getSimpleName() + "." + call.getName();
					Set<String> allowed = callers.get(key);
					if (allowed != null && !allowed.contains(item.getName())) {
						events.add(SimpleConditionEvent.violated(call, call.getDescription()));
					}
				}
			}
		});
	}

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
	void fullOnlyControllersAreInvisibleToTheNormalHandlerMapping() {
		FULL_ACCESS_ONLY_CONTROLLERS.check(MAIN);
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
	void criteriaOnlyInRepositories() {
		CRITERIA_ONLY_IN_REPOSITORIES.check(MAIN);
	}

	@Test
	void controllersUseNoJsonNode() {
		CONTROLLERS_USE_NO_JSON_NODE.check(MAIN);
	}

	@Test
	void modelDependsOnNoLayer() {
		MODEL_DEPENDS_ON_NO_LAYER.check(MAIN);
	}

	@Test
	void noPackageCycles() {
		NO_PACKAGE_CYCLES.check(MAIN);
	}

	@Test
	void supportingPackagesDependOnlyOnWhatTheyMay() {
		SECURITY_DEPENDS_ONLY_ON_SERVICE_AND_MODEL.check(MAIN);
		EXCEPTION_DEPENDS_ON_NOTHING.check(MAIN);
		NOTHING_DEPENDS_ON_CONFIG.check(MAIN);
	}

	@Test
	void noStaticSessionLookupAndNoHibernateFilter() {
		NO_STATIC_SESSION_LOOKUP.check(MAIN);
		CURRENT_SESSION_ONLY_IN_SECURITY_AND_CONFIG.check(MAIN);
		NO_HIBERNATE_FILTERS.check(MAIN);
		FULL_CONTEXT_ONLY_IN_THE_EPISODE_CHECK.check(MAIN);
	}

	@Test
	void everyRepositoryIsClassified() {
		EVERY_REPOSITORY_IS_CLASSIFIED.check(MAIN);
	}

	@Test
	void noReflectionOnEntityValues() {
		NO_REFLECTIVE_FIELD_ACCESS.check(MAIN);
	}

	@Test
	void repositoriesTakeNoFullAccessFlag() {
		NO_FULL_ACCESS_FLAG_IN_REPOSITORIES.check(MAIN);
	}

	@Test
	void hiddenFilteredRepositoriesAreOnlyCalledWithASessionContext() {
		REPOSITORIES_ONLY_THROUGH_SESSION_CONTEXT.check(MAIN);
	}

	@Test
	void linkOnlyMethodsAreOnlyCalledWhereTheyLink() {
		LINK_ONLY_METHODS_ONLY_WHERE_THEY_LINK.check(MAIN);
	}

	@Test
	void maintenanceWritesAreOnlyCalledWhereCollectionsChange() {
		MAINTENANCE_WRITES_ONLY_WHERE_COLLECTIONS_CHANGE.check(MAIN);
	}

	@Test
	void theRankingsMaintenanceIsOnlyUsedByTheRankingService() {
		RANKING_MAINTENANCE_ONLY_FROM_THE_RANKING.check(MAIN);
	}

	/** The system property the demo profile sets for its test run (pom.xml, profile {@code demo}). */
	static final String DEMO_RUN = "pmdb.demo";

	/**
	 * In the demo run every rule above must also have looked at the profile's own main classes: the test fails if the
	 * supplement lists none or one of them was not imported, so that coverage can't silently vanish.
	 */
	@Test
	@EnabledIfSystemProperty(named = DEMO_RUN, matches = "true")
	void theDemoRunImportedTheProfilesClasses() {
		List<String> expected = TestSupplement.lines(TestSupplement.PROFILE_CLASSES);
		assertThat(expected).as(TestSupplement.PROFILE_CLASSES + " (on the test classpath of the profile)").isNotEmpty();
		assertThat(MAIN.stream().map(JavaClass::getName).toList()).as("main classes imported by ArchitectureTest")
			.containsAll(expected);
	}

	/** Without the profile none of the supplements is on the classpath, so the shared lists are exactly the ones above. */
	@Test
	@DisabledIfSystemProperty(named = DEMO_RUN, matches = "true")
	void theNormalRunHasNoSupplement() {
		assertThat(TestSupplement.ALL).as("supplements on the classpath without the profile (left over in target/ from a"
				+ " profile run? ./mvnw clean test)")
			.noneMatch(TestSupplement::present);
	}

	/** The custom rules do catch violations (checked against the deliberately bad class below). */
	@Test
	void theRulesCatchViolations() {
		JavaClasses bad = new ClassFileImporter().importClasses(BadService.class);
		JavaClasses badController = new ClassFileImporter().importClasses(com.pmdb.controller.BadController.class);
		JavaClasses badModel = new ClassFileImporter().importClasses(com.pmdb.model.BadModel.class);
		JavaClasses badRepository = new ClassFileImporter().importClasses(com.pmdb.repository.BadRepository.class);
		JavaClasses cyclic = new ClassFileImporter().importClasses(com.pmdb.cyca.CycleA.class, com.pmdb.cycb.CycleB.class);
		assertThatThrownBy(() -> REPOSITORIES_ONLY_THROUGH_SESSION_CONTEXT.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("findById");
		assertThatThrownBy(() -> NO_REFLECTIVE_FIELD_ACCESS.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("Field.set");
		assertThatThrownBy(() -> NO_REFLECTIVE_FIELD_ACCESS.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("Method.invoke");
		assertThatThrownBy(() -> NO_REFLECTIVE_FIELD_ACCESS.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("MethodHandle.invoke");
		assertThatThrownBy(() -> NO_REFLECTIVE_FIELD_ACCESS.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("BeanWrapper");
		assertThatThrownBy(() -> CRITERIA_ONLY_IN_REPOSITORIES.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("CriteriaBuilder");
		assertThatThrownBy(() -> CONTROLLERS_USE_NO_JSON_NODE.check(badController)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("JsonNode");
		assertThatThrownBy(() -> MODEL_DEPENDS_ON_NO_LAYER.check(badModel)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("SearchService");
		assertThatThrownBy(() -> NO_FULL_ACCESS_FLAG_IN_REPOSITORIES.check(badRepository))
			.isInstanceOf(AssertionError.class)
			.hasMessageContaining("BadRepository.findLeaky")
			.hasMessageContaining("takes boolean fullAccess");
		assertThatThrownBy(() -> LINK_ONLY_METHODS_ONLY_WHERE_THEY_LINK.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("PersonRepository.findForLinking");
		assertThatThrownBy(() -> LINK_ONLY_METHODS_ONLY_WHERE_THEY_LINK.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("CollectionRepository.reaches");
		assertThatThrownBy(() -> MAINTENANCE_WRITES_ONLY_WHERE_COLLECTIONS_CHANGE.check(bad))
			.isInstanceOf(AssertionError.class)
			.hasMessageContaining("CollectionReachRepository.rebuild");
		assertThatThrownBy(() -> RANKING_MAINTENANCE_ONLY_FROM_THE_RANKING.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("RankingMaintenanceRepository");
		JavaClasses badSecurity = new ClassFileImporter().importClasses(com.pmdb.security.BadSecurity.class);
		JavaClasses badException = new ClassFileImporter().importClasses(com.pmdb.exception.BadException.class);
		JavaClasses badUnlisted = new ClassFileImporter().importClasses(com.pmdb.repository.BadUnlistedRepository.class);
		assertThatThrownBy(() -> SECURITY_DEPENDS_ONLY_ON_SERVICE_AND_MODEL.check(badSecurity))
			.isInstanceOf(AssertionError.class)
			.hasMessageContaining("EntryRepository");
		assertThatThrownBy(() -> EXCEPTION_DEPENDS_ON_NOTHING.check(badException)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("FieldType");
		assertThatThrownBy(() -> NOTHING_DEPENDS_ON_CONFIG.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("CacheConfig");
		assertThatThrownBy(() -> NO_STATIC_SESSION_LOOKUP.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("SecurityContextHolder");
		assertThatThrownBy(() -> CURRENT_SESSION_ONLY_IN_SECURITY_AND_CONFIG.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("CurrentSession.isFull");
		assertThatThrownBy(() -> FULL_CONTEXT_ONLY_IN_THE_EPISODE_CHECK
			.check(new ClassFileImporter().importClasses(com.pmdb.service.BadFullContext.class)))
			.isInstanceOf(AssertionError.class)
			.hasMessageContaining("SessionContext.FULL");
		assertThatThrownBy(() -> NO_HIBERNATE_FILTERS.check(bad)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("Filter");
		assertThatThrownBy(() -> EVERY_REPOSITORY_IS_CLASSIFIED.check(badUnlisted)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("BadUnlistedRepository");
		assertThatThrownBy(() -> NO_PACKAGE_CYCLES.check(cyclic)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("Cycle");
		JavaClasses badFullOnly = new ClassFileImporter().importClasses(com.pmdb.controller.BadFullAccessController.class);
		assertThatThrownBy(() -> FULL_ACCESS_ONLY_CONTROLLERS.check(badFullOnly)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("BadFullAccessController");
	}

	/** A service that breaks the rules; never instantiated. */
	@SuppressWarnings("unused")
	@org.hibernate.annotations.Filter(name = "hiddenFilter")
	static class BadService {

		com.pmdb.config.CacheConfig config;

		Object lookup() {
			return org.springframework.security.core.context.SecurityContextHolder.getContext();
		}

		boolean full() {
			return com.pmdb.security.CurrentSession.isFull();
		}

		Object invoke(Method method, Entry entry) throws Exception {
			return method.invoke(entry);
		}

		Object handle(MethodHandle handle, Entry entry) throws Throwable {
			return handle.invoke(entry);
		}

		Object wrap(Entry entry) {
			return new BeanWrapperImpl(entry);
		}

		Object criteria(CriteriaBuilder builder) {
			return builder.createQuery();
		}

		Object link(PersonRepository people, SessionContext ctx) {
			return people.findForLinking(ctx, 1);
		}

		boolean loop(CollectionRepository collections, SessionContext ctx, UUID from, UUID to) {
			return collections.reaches(ctx, from, to);
		}

		void rebuild(CollectionReachRepository reach) {
			reach.rebuild();
		}

		void rebuildRanking(RankingMaintenanceRepository ranking) {
			ranking.renumberPlaces();
		}

		Object leak(EntryRepository entries, UUID id) {
			return entries.findById(id);
		}

		void write(Entry entry) throws Exception {
			Field title = Entry.class.getDeclaredField("title");
			title.set(entry, "x");
		}

	}

}
