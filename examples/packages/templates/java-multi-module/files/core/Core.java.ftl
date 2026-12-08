package ${project.packageName}.core;

/** Core module entry point; real behavior lives in the generated modules. */
public final class Core {

    private Core() {}

    public static String version() {
        return "${project.version?xml}";
    }
}
