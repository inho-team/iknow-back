package example;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.*;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.*;
import static org.junit.jupiter.api.Assertions.*;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import fixture.BrokenController;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

class LayerBoundaryTest {
    private static final JavaClasses MAIN = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("example");

    private static final ArchRule WEB = noClasses()
            .that()
            .areAnnotatedWith(RestController.class)
            .or()
            .areAnnotatedWith(RestControllerAdvice.class)
            .should()
            .dependOnClassesThat(resideInAnyPackage(
                    "org.springframework.jdbc..",
                    "org.springframework.transaction..",
                    "javax.sql..",
                    "example.storage..",
                    "example.jdbc..",
                    "example.*jdbc.."));

    @Test
    void domainUsesOnlyJdkDomainAndSharedValueTypes() {
        classes()
                .that()
                .resideInAPackage("example.domain..")
                .and()
                .doNotHaveSimpleName("package-info")
                .should()
                .onlyDependOnClassesThat()
                .resideInAnyPackage(
                        "java..",
                        "example.domain..",
                        "run.iknow.back.audit",
                        "run.iknow.back.pagination",
                        "run.iknow.back.tenant",
                        "run.iknow.back.search",
                        "run.iknow.back.lock",
                        "run.iknow.back.softdelete")
                .check(MAIN);
    }

    @Test
    void adaptersOnlyUseTheirOwnPorts() {
        adapter("storage.jdbc", "example.domain..");
        adapter("storage.jpa", "example.domain..");
        adapter("storage.mybatis", "example.domain..");
        adapter("jdbc", "example.shared..");
        for (String feature : new String[] {"account", "organization", "note", "report"}) {
            adapter(feature + "jdbc", "example." + feature + "..", "example.shared..", "example.jdbc..");
        }
    }

    private static void adapter(String name, String... ports) {
        String own = "example." + name + "..";
        noClasses()
                .that()
                .resideInAPackage(own)
                .should()
                .dependOnClassesThat(resideInAPackage("example..")
                        .and(resideOutsideOfPackage(own))
                        .and(resideOutsideOfPackages(ports)))
                .allowEmptyShould(true)
                .check(MAIN);
    }

    @Test
    void controllersDoNotAccessPersistenceOrTransactions() {
        WEB.check(MAIN);
    }

    @Test
    void handlersDeclareResponseStatusAndHeaders() {
        methods()
                .that()
                .areMetaAnnotatedWith(RequestMapping.class)
                .or()
                .areAnnotatedWith(RequestMapping.class)
                .or()
                .areAnnotatedWith(ExceptionHandler.class)
                .should()
                .haveRawReturnType(ResponseEntity.class)
                .check(MAIN);
    }

    @Test
    void quotaDoesNotAcceptPasswordCallbacks() {
        noClasses()
                .that()
                .haveFullyQualifiedName("example.shared.WorkflowLimits")
                .or()
                .haveFullyQualifiedName("example.shared.Quota")
                .or()
                .haveFullyQualifiedName("example.jdbc.JdbcQuota")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("java.util.function..")
                .allowEmptyShould(true)
                .check(MAIN);
    }

    @Test
    void detectsInjectedDataSource() {
        var fixture = new ClassFileImporter().importClasses(BrokenController.class);
        var failure = assertThrows(AssertionError.class, () -> WEB.check(fixture));
        assertTrue(Objects.requireNonNull(failure.getMessage()).contains("javax.sql.DataSource"));
    }
}
