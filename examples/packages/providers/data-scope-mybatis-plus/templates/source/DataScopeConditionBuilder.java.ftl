package ${project.packageName}.datascope;

import java.util.Set;
import net.sf.jsqlparser.expression.Alias;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.Parenthesis;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;

/**
 * Builds JSqlParser predicate expressions for each data-scope strategy. Identifiers are validated
 * as simple names and string values are emitted as quoted SQL literals, so user-provided values
 * never become raw SQL.
 */
public final class DataScopeConditionBuilder {

    private final String tableAlias;
    private final String departmentColumn;
    private final String ownerColumn;

    public DataScopeConditionBuilder(String tableAlias, String departmentColumn, String ownerColumn) {
        this.tableAlias = requireIdentifier(tableAlias);
        this.departmentColumn = requireIdentifier(departmentColumn);
        this.ownerColumn = requireIdentifier(ownerColumn);
    }

    public Expression build(Table table, DataScopeContext.Scope scope) {
        return switch (scope.strategy()) {
            case ALL -> allowAll();
            case CURRENT_DEPARTMENT -> departmentEquals(table, scope.department());
            case DEPARTMENT_AND_DESCENDANTS -> departmentIn(table, descendantDepartments(scope));
            case EXPLICIT_DEPARTMENTS -> departmentIn(table, scope.explicitDepartments());
            case OWN_RECORDS -> ownerEquals(table, scope.account());
        };
    }

    /** Deliberately non-permissive predicate used when no scope is set: scoped access fails closed. */
    public Expression failClosed() {
        return new EqualsTo(new LongValue(0), new LongValue(1));
    }

    private Expression allowAll() {
        return new EqualsTo(new LongValue(1), new LongValue(1));
    }

    private Expression departmentEquals(Table table, String department) {
        if (department == null || department.isBlank()) {
            return failClosed();
        }
        return new EqualsTo(new Column(table, departmentColumn), new StringValue(department));
    }

    private Expression ownerEquals(Table table, String account) {
        if (account == null || account.isBlank()) {
            return failClosed();
        }
        return new EqualsTo(new Column(table, ownerColumn), new StringValue(account));
    }

    private Expression departmentIn(Table table, java.util.List<String> departments) {
        if (departments == null || departments.isEmpty()) {
            return failClosed();
        }
        java.util.List<Expression> values = new java.util.ArrayList<>();
        for (String department : departments) {
            if (department != null && !department.isBlank()) {
                values.add(new StringValue(department));
            }
        }
        if (values.isEmpty()) {
            return failClosed();
        }
        // The parenthesed list renders the required "IN (...)" syntax on JSqlParser 5.x.
        InExpression in =
                new InExpression(new Column(table, departmentColumn), new ParenthesedExpressionList<>(values));
        return in;
    }

    private java.util.List<String> descendantDepartments(DataScopeContext.Scope scope) {
        if (scope.department() == null || scope.department().isBlank()) {
            return java.util.List.of();
        }
        Set<String> descendants = DataScopeContext.descendantDepartments();
        java.util.List<String> result = new java.util.ArrayList<>();
        result.add(scope.department());
        descendants.stream().sorted().forEach(result::add);
        return result;
    }

    static Expression combineAnd(Expression existing, Expression addition) {
        if (existing == null) {
            return addition;
        }
        Parenthesis parenthesis = new Parenthesis();
        parenthesis.addExpression(existing);
        return new net.sf.jsqlparser.expression.operators.conditional.AndExpression(parenthesis, addition);
    }

    Alias alias() {
        return new Alias(tableAlias);
    }

    private static String requireIdentifier(String value) {
        if (value == null || !value.matches("^[a-z][a-z0-9_]{0,63}$")) {
            throw new IllegalArgumentException("Invalid SQL identifier: " + value);
        }
        return value;
    }
}