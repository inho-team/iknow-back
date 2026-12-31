package example;

import org.junit.jupiter.api.Test;
import org.springframework.util.ClassUtils;
import static org.junit.jupiter.api.Assertions.assertEquals;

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
    }
}
