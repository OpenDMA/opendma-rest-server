package org.opendma.rest.server.model;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.opendma.api.OdmaQName;
import org.opendma.rest.server.IncludeSpecParser.IncludeSpec;
import org.opendma.rest.server.OpendmaProblem;

public class IncludeListSpec {

    private boolean includeDefault = false;
    private boolean hasWildcards = false;
    private Map<OdmaQName, String> includeSpecMap = new HashMap<OdmaQName, String>();
    
    public IncludeListSpec(List<IncludeSpec> includeList) {
        for (IncludeSpec includeSpec : includeList) {
            String token = includeSpec.nextTokenPrefix;
            if ("default".equals(includeSpec.propertySpec)) {
                if (token != null) {
                    throw OpendmaProblem.invalidContinuation();
                }
                includeDefault = true;
                continue;
            }

            OdmaQName name;
            try {
                name = OdmaQName.fromString(includeSpec.propertySpec);
            } catch (IllegalArgumentException e) {
                throw OpendmaProblem.invalidRequest("Include entries must use qualified property names.");
            }
            if (name.getNamespace().equals("*") || name.getName().equals("*")) {
                if (token != null) {
                    throw OpendmaProblem.invalidContinuation();
                }
                hasWildcards = true;
            }
            if (token != null && includeSpecMap.get(name) != null) {
                throw OpendmaProblem.invalidContinuation();
            }
            if (token != null || !includeSpecMap.containsKey(name)) {
                includeSpecMap.put(name, token);
            }
        }
    }

    Set<OdmaQName> getContinuationProperties() {
        Set<OdmaQName> names = new HashSet<>();
        includeSpecMap.forEach((name, token) -> {
            if (token != null) {
                names.add(name);
            }
        });
        return names;
    }

    public boolean isDefaultIncluded() {
        return includeDefault;
    }
    
    public boolean hasWildcards() {
        return hasWildcards;
    }
    
    public OdmaQName[] getIncludedPropertyNames() {
        return includeSpecMap.keySet().toArray(new OdmaQName[includeSpecMap.keySet().size()]);
    }
    
    public boolean isPropertyIncluded(OdmaQName propName) {
        if(includeSpecMap.containsKey(propName)) {
            return true;
        }
        if(hasWildcards) {
            for(OdmaQName qn : includeSpecMap.keySet()) {
                if(qn.getNamespace().equals("*") && qn.getName().equals("*")) {
                    return true;
                }
                if(qn.getNamespace().equals("*") && qn.getName().equals(propName.getName())) {
                    return true;
                }
                if(qn.getNamespace().equals(propName.getNamespace()) && qn.getName().equals("*")) {
                    return true;
                }
            }
        }
        return false;
    }
    
    public String getNextToken(OdmaQName propName) {
        return includeSpecMap.get(propName);
    }
    
}
