package org.opendma.rest.server.model;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.opendma.api.OdmaGuid;
import org.opendma.api.OdmaObject;
import org.opendma.api.OdmaQName;

import org.opendma.rest.server.OpendmaProblem;

final class ContinuationToken {

    private ContinuationToken() {
    }

    static String encode(OdmaObject object, OdmaQName property, String mark) {
        return scope(object, property) + encodePart(mark);
    }

    static String decode(OdmaObject object, OdmaQName property, String token) {
        String scope = scope(object, property);
        if (!token.startsWith(scope)) {
            throw OpendmaProblem.invalidContinuation();
        }
        try {
            return new String(Base64.getUrlDecoder().decode(token.substring(scope.length())), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            throw OpendmaProblem.invalidContinuation();
        }
    }

    private static String scope(OdmaObject object, OdmaQName property) {
        OdmaGuid guid = object.getGuid();
        return encodePart(guid.getRepositoryId().toString()) + "." + encodePart(guid.getObjectId().toString())
                + "." + encodePart(property.toString()) + ".";
    }

    private static String encodePart(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
