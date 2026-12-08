package ${project.packageName};

/**
 * Application entry point. Keep the console bootstrap small and put behavior into testable
 * members such as {@link #greet(String)}.
 */
public final class Main {

    private Main() {}

    /** Greets a name; kept trivial on purpose so the generated test has something real to assert. */
    public static String greet(String name) {
        if (name == null || name.isBlank()) {
            return "Hello, stranger";
        }
        return "Hello, " + name.strip();
    }

    public static void main(String[] args) {
        String name = args.length > 0 ? args[0] : "world";
        System.out.println(greet(name));
    }
}
