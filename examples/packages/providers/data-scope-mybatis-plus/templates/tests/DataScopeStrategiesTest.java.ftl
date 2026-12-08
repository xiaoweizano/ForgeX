package ${project.packageName}.datascope;

import static org.assertj.core.api.Assertions.assertThat;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import javax.sql.DataSource;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Verifies the five data-scope strategies against seeded rows through the real MyBatis-Plus data
 * permission interceptor. The demo mapper queries the table with the configured alias so the
 * scoped predicate columns match the generated SQL.
 */
@SpringBootTest(
        properties = {
            // The probe table stands in for an identity-infrastructure table that must stay unscoped;
            // the identity tables themselves stay exempt so the bootstrap still works.
            "forgex.data-scope.exempt-tables=auth_account,rbac_role,rbac_permission,rbac_account_role,rbac_role_permission,exempt_demo"
        })
@ActiveProfiles("test")
class DataScopeStrategiesTest {

    @Autowired
    DataSource dataSource;

    @Autowired
    ScopeDemoMapper mapper;

    @Autowired
    ExemptDemoMapper exemptMapper;

    @BeforeEach
    void seed() throws Exception {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE IF EXISTS scope_demo");
            statement.execute("DROP TABLE IF EXISTS exempt_demo");
            statement.execute(
                    "CREATE TABLE scope_demo ("
                            + "id BIGINT PRIMARY KEY, "
                            + "name VARCHAR(80) NOT NULL, "
                            + "dept_id VARCHAR(40) NOT NULL, "
                            + "create_by VARCHAR(40) NOT NULL)");
            statement.execute("INSERT INTO scope_demo VALUES (1, 'a1', 'd1', 'u1')");
            statement.execute("INSERT INTO scope_demo VALUES (2, 'a2', 'd1', 'u2')");
            statement.execute("INSERT INTO scope_demo VALUES (3, 'a3', 'd2', 'u1')");
            statement.execute("INSERT INTO scope_demo VALUES (4, 'a4', 'd2', 'u3')");
            statement.execute("INSERT INTO scope_demo VALUES (5, 'a5', 'd3', 'u2')");
            statement.execute("INSERT INTO scope_demo VALUES (6, 'a6', 'd1', 'other')");
            statement.execute("CREATE TABLE exempt_demo (id BIGINT PRIMARY KEY, name VARCHAR(80) NOT NULL)");
            statement.execute("INSERT INTO exempt_demo VALUES (1, 'e1')");
            statement.execute("INSERT INTO exempt_demo VALUES (2, 'e2')");
        }
        DataScopeContext.clearAll();
    }

    @AfterEach
    void clearScope() {
        DataScopeContext.clearAll();
    }

    @Test
    void allDataSeesEveryRow() {
        DataScopeContext.set(DataScopeContext.Scope.all());
        assertThat(mapper.scopedRows()).hasSize(6);
    }

    @Test
    void currentDepartmentRestrictsToOneDepartment() {
        DataScopeContext.set(DataScopeContext.Scope.department("d1"));
        assertThat(mapper.scopedRows()).extracting(ScopeDemo::getName).containsExactly("a1", "a2", "a6");
    }

    @Test
    void departmentAndDescendantsIncludesDescendants() {
        DataScopeContext.setDescendantDepartments(java.util.Set.of("d2"));
        DataScopeContext.set(DataScopeContext.Scope.departmentAndDescendants("d1"));
        assertThat(mapper.scopedRows()).extracting(ScopeDemo::getName).containsExactly("a1", "a2", "a3", "a4", "a6");
    }

    @Test
    void explicitDepartmentsRestrictsToTheGivenSet() {
        DataScopeContext.set(DataScopeContext.Scope.explicit(List.of("d1", "d3")));
        assertThat(mapper.scopedRows()).extracting(ScopeDemo::getName).containsExactly("a1", "a2", "a5", "a6");
    }

    @Test
    void ownRecordsRestrictsToTheAccount() {
        DataScopeContext.set(DataScopeContext.Scope.ownRecords("u1"));
        assertThat(mapper.scopedRows()).extracting(ScopeDemo::getName).containsExactly("a1", "a3");
    }

    @Test
    void missingScopeFailsClosed() {
        // No scope set: the interceptor must not return unscoped data.
        assertThat(mapper.scopedRows()).isEmpty();
    }

    @Test
    void exemptTablesRunUnscopedEvenWithoutAScope() {
        // Identity infrastructure tables stay queryable (authentication and RBAC depend on this).
        DataScopeContext.set(DataScopeContext.Scope.ownRecords("u1"));
        assertThat(exemptMapper.countAll()).isEqualTo(2);
    }

    @TableName("scope_demo")
    static class ScopeDemo {

        @TableId(type = IdType.INPUT)
        Long id;

        String name;

        String deptId;

        String createBy;

        String getName() {
            return name;
        }
    }

    @TableName("exempt_demo")
    static class ExemptDemo {

        @TableId(type = IdType.INPUT)
        Long id;

        String name;
    }

    @Mapper
    interface ScopeDemoMapper extends BaseMapper<ScopeDemo> {

        /** The alias matches the configured table alias, so scoped predicate columns resolve. */
        @Select("SELECT t.id, t.name, t.dept_id, t.create_by FROM scope_demo t ORDER BY t.id")
        List<ScopeDemo> scopedRows();
    }

    @Mapper
    interface ExemptDemoMapper extends BaseMapper<ExemptDemo> {

        @Select("SELECT COUNT(*) FROM exempt_demo")
        int countAll();
    }
}
