package ${project.packageName}.app;

import ${project.packageName}.core.Core;

/** Application module entry point. */
public final class Main {

    private Main() {}

    public static void main(String[] args) {
        System.out.println("${project.name?xml} " + Core.version());
    }
}
