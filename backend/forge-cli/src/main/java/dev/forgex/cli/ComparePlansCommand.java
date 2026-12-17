package dev.forgex.cli;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.core.generation.PlanDiff;
import dev.forgex.core.packages.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Compares two generation plan documents (as stored by the platform or emitted by
 * {@code generate --emit-plan}) and reports the structural differences: template, selected
 * capabilities with their frozen configuration, Maven dependencies and output files (V1.2).
 */
final class ComparePlansCommand {

    private ComparePlansCommand() {}

    static int run(String[] args, java.io.PrintStream out, java.io.PrintStream err) {
        Path left = null;
        Path right = null;
        boolean json = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--json" -> json = true;
                case "--help", "-h" -> {
                    usage(out);
                    return 0;
                }
                default -> {
                    if (args[i].startsWith("--")) {
                        err.println("Unknown option: " + args[i]);
                        return 2;
                    }
                    if (left == null) {
                        left = Path.of(args[i]);
                    } else if (right == null) {
                        right = Path.of(args[i]);
                    } else {
                        err.println("Exactly two plan documents are required.");
                        return 2;
                    }
                }
            }
        }
        if (left == null || right == null) {
            err.println("compare-plans requires two plan documents.");
            usage(err);
            return 2;
        }
        try {
            PlanDiff diff = PlanDiff.diff(readPlan(left), readPlan(right));
            if (json) {
                out.println(Json.toJson(diff));
            } else {
                printHuman(diff, left, right, out);
            }
            return diff.identical() ? 0 : 1;
        } catch (IOException e) {
            err.println("Could not read a plan document: " + e.getMessage());
            return 2;
        }
    }

    private static void printHuman(PlanDiff diff, Path left, Path right, java.io.PrintStream out) {
        out.println("Plan comparison");
        out.println("  left:  " + left);
        out.println("  right: " + right);
        if (diff.identical()) {
            out.println("Result: IDENTICAL");
            return;
        }
        if (!"unchanged".equals(diff.template().kind())) {
            out.println("  TEMPLATE " + diff.template().leftId() + "@"
                    + diff.template().leftVersion() + " → " + diff.template().rightId() + "@"
                    + diff.template().rightVersion());
        }
        for (PlanDiff.CapabilityChange change : diff.capabilities()) {
            out.println("  CAPABILITY " + change.kind().toUpperCase(Locale.ROOT) + "  " + change.capability() + " ("
                    + change.selection() + ")");
        }
        for (PlanDiff.DependencyChange change : diff.dependencies()) {
            String versions = change.leftVersion() == null
                    ? change.rightVersion()
                    : change.leftVersion() + " → " + change.rightVersion();
            out.println("  DEPENDENCY " + change.kind().toUpperCase(Locale.ROOT) + "  " + change.groupId() + ":"
                    + change.artifactId() + "  " + versions);
        }
        for (PlanDiff.FileChange change : diff.files()) {
            out.println("  FILE " + change.kind().toUpperCase(Locale.ROOT) + "  " + change.path());
        }
        out.println("Result: DIFFERENT ("
                + (diff.capabilities().size()
                        + diff.dependencies().size()
                        + diff.files().size())
                + " change(s))");
    }

    private static JsonNode readPlan(Path path) throws IOException {
        try {
            return Json.parseJson(Files.readString(path, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new IOException(path + " is not a valid plan document.");
        }
    }

    private static void usage(java.io.PrintStream stream) {
        stream.println("""
                ForgeX CLI — compare two generation plans (V1.2)

                Usage:
                  forge-cli compare-plans <left-plan.json> <right-plan.json> [--json]

                Plans come from a generation job snapshot or from `generate --emit-plan`.
                Exit codes: 0 identical, 1 different, 2 usage or I/O error.
                """);
    }
}
