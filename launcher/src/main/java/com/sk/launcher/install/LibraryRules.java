package com.sk.launcher.install;

import com.fasterxml.jackson.databind.JsonNode;

/** Minimal evaluator for the Mojang {@code rules} block in version JSON. */
final class LibraryRules {

    static boolean allows(JsonNode rules) {
        // Mojang convention: rules apply in order, last matching rule wins.
        // Default is "allowed" if no rule applies.
        boolean allowed = true;
        for (JsonNode rule : rules) {
            if (!osMatches(rule.get("os"))) continue;
            allowed = rule.get("action").asText().equals("allow");
        }
        return allowed;
    }

    private static boolean osMatches(JsonNode os) {
        if (os == null) return true;
        if (!os.has("name")) return true;
        String name = os.get("name").asText();
        String current = System.getProperty("os.name").toLowerCase();
        if (name.equals("windows")) return current.contains("win");
        if (name.equals("osx"))     return current.contains("mac");
        if (name.equals("linux"))   return current.contains("linux") || current.contains("nix");
        return false;
    }
}
