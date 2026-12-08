package dev.forgex.core.generator;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Managed documentation blocks for the {@code append-block} merge strategy. */
public final class DocumentationBlocks {

    private DocumentationBlocks() {}

    public static byte[] append(byte[] target, String packageId, String block) {
        String content = new String(target, StandardCharsets.UTF_8);
        String begin = "<!-- forgex:begin:" + packageId + " -->";
        String end = "<!-- forgex:end:" + packageId + " -->";
        String normalizedBlock = block.strip();
        String managed = begin + "\n" + normalizedBlock + "\n" + end;
        Pattern pattern = Pattern.compile(Pattern.quote(begin) + ".*?" + Pattern.quote(end), Pattern.DOTALL);
        Matcher matcher = pattern.matcher(content);
        String updated;
        if (matcher.find()) {
            updated = matcher.replaceFirst(Matcher.quoteReplacement(managed));
        } else {
            String separator = content.endsWith("\n") ? "\n" : "\n\n";
            updated = content + separator + managed + "\n";
        }
        return updated.getBytes(StandardCharsets.UTF_8);
    }

    public static List<String> knownMarkerBlocks(String content) {
        Matcher matcher = Pattern.compile("<!-- forgex:begin:([^ ]+) -->").matcher(content);
        java.util.Set<String> ids = new java.util.TreeSet<>();
        while (matcher.find()) {
            ids.add(matcher.group(1));
        }
        return List.copyOf(ids);
    }
}
