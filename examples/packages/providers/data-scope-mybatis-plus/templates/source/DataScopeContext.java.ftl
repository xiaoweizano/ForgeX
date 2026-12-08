package ${project.packageName}.datascope;

import java.util.List;
import java.util.Set;

/**
 * The data scope resolved for the current request. Put it on the request context at login (or in a
 * filter) so the MyBatis-Plus interceptor can read it while rewriting SQL. Identity infrastructure
 * tables are exempt from scope rewriting (see the interceptor configuration); endpoints annotated
 * {@code @DataScopeIgnore} set the bypass flag instead.
 */
public final class DataScopeContext {

    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    /** When set, the current request's queries run without scope rewriting (endpoint exclusion). */
    private static final ThreadLocal<Boolean> BYPASS = new ThreadLocal<>();

    /**
     * The data scope resolved for the current request. Put it on the request context at login (or
     * in a filter) so the MyBatis-Plus interceptor can read it while rewriting SQL.
     */
    public static void setBypass(boolean bypass) {
        BYPASS.set(bypass);
    }

    public static boolean bypass() {
        Boolean value = BYPASS.get();
        return value != null && value;
    }

    private DataScopeContext() {}

    public enum Strategy {
        ALL,
        CURRENT_DEPARTMENT,
        DEPARTMENT_AND_DESCENDANTS,
        EXPLICIT_DEPARTMENTS,
        OWN_RECORDS
    }

    /** Immutable scope description. Precedence: OWN_RECORDS > EXPLICIT_DEPARTMENTS > others. */
    public record Scope(Strategy strategy, String account, String department, List<String> explicitDepartments) {

        public Scope {
            explicitDepartments = explicitDepartments == null ? List.of() : List.copyOf(explicitDepartments);
        }

        public static Scope all() {
            return new Scope(Strategy.ALL, null, null, List.of());
        }

        public static Scope ownRecords(String account) {
            return new Scope(Strategy.OWN_RECORDS, account, null, List.of());
        }

        public static Scope department(String department) {
            return new Scope(Strategy.CURRENT_DEPARTMENT, null, department, List.of());
        }

        public static Scope departmentAndDescendants(String department) {
            return new Scope(Strategy.DEPARTMENT_AND_DESCENDANTS, null, department, List.of());
        }

        public static Scope explicit(List<String> departments) {
            return new Scope(Strategy.EXPLICIT_DEPARTMENTS, null, null, departments);
        }
    }

    public static void set(Scope scope) {
        CURRENT.set(scope);
    }

    public static Scope current() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }

    /** Departments that are authoritative for descendant matching, resolved by the application. */
    private static final ThreadLocal<Set<String>> DESCENDANTS = new ThreadLocal<>();

    public static void setDescendantDepartments(Set<String> departments) {
        DESCENDANTS.set(departments);
    }

    public static Set<String> descendantDepartments() {
        Set<String> value = DESCENDANTS.get();
        return value == null ? Set.of() : value;
    }

    public static void clearAll() {
        clear();
        BYPASS.remove();
        DESCENDANTS.remove();
    }
}