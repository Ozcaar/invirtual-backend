package com.ozcaar.invirtual.draft.service;

import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.node.ObjectNode;

// Both demo and acquired rights include these basic sections. Quota and validity come from the applied policy.
final class PublicationCapabilities {

    private static final Set<String> BASIC = Set.of("countdown", "location");

    private PublicationCapabilities() {
    }

    static List<String> available(List<String> supported) {
        return supported.stream().filter(BASIC::contains).toList();
    }

    static void writeSections(ObjectNode snapshot, String field, List<String> sections) {
        var array = snapshot.putArray(field);
        sections.forEach(array::add);
    }
}
