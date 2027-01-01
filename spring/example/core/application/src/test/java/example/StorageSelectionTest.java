package example;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.util.ClassUtils;

class StorageSelectionTest {
    @Test
    void loadsOnlyTheSelectedStorageTechnology() {
        var selected = System.getProperty("storage");
        var loader = getClass().getClassLoader();
        assertEquals("mybatis".equals(selected), ClassUtils.isPresent("org.apache.ibatis.session.SqlSession", loader));
        assertEquals("jpa".equals(selected), ClassUtils.isPresent("jakarta.persistence.EntityManager", loader));
        assertEquals("jpa".equals(selected), ClassUtils.isPresent("org.hibernate.Session", loader));
        assertEquals("jpa".equals(selected), ClassUtils.isPresent("com.querydsl.jpa.impl.JPAQueryFactory", loader));
        assertEquals(!"none".equals(selected), ClassUtils.isPresent("org.h2.Driver", loader));
        var features = Arrays.asList(System.getProperty("workflowFeatures").split(","));
        assertEquals(
                "jdbc".equals(selected) && features.contains("note"),
                ClassUtils.isPresent("example.storage.jdbc.JdbcNoteStore", loader));
        assertEquals(features.contains("account"), ClassUtils.isPresent("example.account.SessionController", loader));
        assertEquals(features.contains("account"), ClassUtils.isPresent("example.accountjdbc.JdbcAccounts", loader));
        assertEquals(
                features.contains("organization"),
                ClassUtils.isPresent("example.organization.OrganizationController", loader));
        assertEquals(
                features.contains("organization"),
                ClassUtils.isPresent("example.organizationjdbc.JdbcOrganizations", loader));
        assertEquals(features.contains("note"), ClassUtils.isPresent("example.note.NoteService", loader));
        assertEquals(features.contains("note"), ClassUtils.isPresent("example.notejdbc.JdbcNotes", loader));
        if (!"none".equals(selected)) {
            assertEquals(features.contains("note"), ClassUtils.isPresent("example.domain.NoteStore", loader));
            assertEquals(
                    features.contains("note"), ClassUtils.isPresent("run.iknow.back.search.SearchRequest", loader));
            assertEquals(
                    features.contains("note"),
                    ClassUtils.isPresent("run.iknow.back.idempotency.JdbcIdempotency", loader));
            assertEquals(features.contains("note"), ClassUtils.isPresent("run.iknow.back.lock.Versioned", loader));
            assertEquals(features.contains("note"), ClassUtils.isPresent("run.iknow.back.audit.AuditInfo", loader));
            assertEquals(
                    features.contains("note"),
                    ClassUtils.isPresent("run.iknow.back.softdelete.SoftDeleteStore", loader));
        }
        assertEquals(features.contains("report"), ClassUtils.isPresent("example.report.ReportController", loader));
        assertEquals(features.contains("report"), ClassUtils.isPresent("example.reportjdbc.ReportWorker", loader));
    }
}
