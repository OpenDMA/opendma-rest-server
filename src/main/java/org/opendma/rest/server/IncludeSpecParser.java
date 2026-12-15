package org.opendma.rest.server;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class IncludeSpecParser {

    public static class IncludeSpec {
        public final String nextTokenPrefix;
        public final String propertySpec;

        public IncludeSpec(String nextTokenPrefix, String propertySpec) {
            this.nextTokenPrefix = nextTokenPrefix;
            this.propertySpec = propertySpec;
        }

        @Override
        public String toString() {
            return "IncludeSpec(" + nextTokenPrefix + ", " + propertySpec + ")";
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof IncludeSpec)) return false;
            IncludeSpec pair = (IncludeSpec) o;
            return Objects.equals(nextTokenPrefix, pair.nextTokenPrefix) && Objects.equals(propertySpec, pair.propertySpec);
        }

        @Override
        public int hashCode() {
            return Objects.hash(nextTokenPrefix, propertySpec);
        }
    }

    public static List<IncludeSpec> parse(String input) {
        List<IncludeSpec> result = new ArrayList<>();
        
        if (input == null || input.isEmpty()) {
            return result;
        }

        StringBuilder part = new StringBuilder();
        String token = null;
        boolean escaped = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (escaped) {
                part.append(c);
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == ';') {
                addEntry(result, token, part);
                part.setLength(0);
                token = null;
            } else if (c == '@') {
                if (token != null) {
                    throw OpendmaProblem.invalidRequest("Invalid include entry.");
                }
                token = part.toString();
                part.setLength(0);
            } else {
                part.append(c);
            }
        }
        if (escaped) {
            throw OpendmaProblem.invalidRequest("Incomplete escape in include.");
        }
        addEntry(result, token, part);
        return result;
    }

    private static void addEntry(List<IncludeSpec> result, String token, StringBuilder property) {
        if (token != null && token.isEmpty()) {
            throw OpendmaProblem.invalidContinuation();
        }
        if (property.length() == 0) {
            throw OpendmaProblem.invalidRequest("An include entry requires a property name.");
        }
        result.add(new IncludeSpec(token, property.toString()));
    }
}
