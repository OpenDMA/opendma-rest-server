package org.opendma.rest.server;

import java.io.IOException;
import java.io.InputStream;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedList;
import java.util.List;
import java.util.Properties;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.opendma.api.OdmaClass;
import org.opendma.api.OdmaContent;
import org.opendma.api.OdmaId;
import org.opendma.api.OdmaObject;
import org.opendma.api.OdmaProperty;
import org.opendma.api.OdmaQName;
import org.opendma.api.OdmaRepository;
import org.opendma.api.OdmaSearchResult;
import org.opendma.api.OdmaSession;
import org.opendma.api.OdmaSessionProvider;
import org.opendma.exceptions.OdmaAuthenticationException;
import org.opendma.exceptions.OdmaException;
import org.opendma.exceptions.OdmaObjectNotFoundException;
import org.opendma.exceptions.OdmaPropertyNotFoundException;
import org.opendma.exceptions.OdmaQuerySyntaxException;
import org.opendma.rest.server.model.Base64Coder;
import org.opendma.rest.server.model.IncludeListSpec;
import org.opendma.rest.server.model.RepositorySearchRequest;
import org.opendma.rest.server.model.SearchRequest;
import org.opendma.rest.server.model.SearchResponse;
import org.opendma.rest.server.model.ServiceObject;
import org.opendma.rest.server.model.ServiceRoot;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/opendma")
public class OpendmaController {

    protected static final String SERVICE_VERSION = "0.9";
    protected static final String UNKNOWN_OPENDMA_VERSION = "unknown";
    protected static final String OPENDMA_API_POM_PROPERTIES = "META-INF/maven/org.opendma/opendma-api/pom.properties";

    private final OdmaSessionProvider sessionProvider;
    protected final String opendmaVersion;

    private Log log = LogFactory.getLog(OpendmaController.class);    

    @Value("${rescanPreparedProperties:false}")
    private boolean rescanPreparedProperties;
    
    @Value("${ssoSupport:false}")
    private boolean ssoSupport;

    @Autowired
    public OpendmaController(OdmaSessionProvider sessionProvider) {
        this.sessionProvider = sessionProvider;
        this.opendmaVersion = detectOpendmaVersion();
    }
    
    @GetMapping(value = "/", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ServiceRoot> serviceRoot(HttpServletRequest httpRequest) {

        OdmaSession session;
        try {
            session = getSessionForRequest(httpRequest);
        } catch (OdmaAuthenticationException ae) {
            HttpHeaders headers = new HttpHeaders();
            headers.set("WWW-Authenticate", "Basic realm=\"OpenDMA REST Service\"");
            return new ResponseEntity<>(headers, HttpStatus.UNAUTHORIZED);
        } catch (Exception e) {
            log.error("Failed acquiring session", e);
            throw OpendmaProblem.serviceFailure();
        }

        ServiceRoot serviceRoot = new ServiceRoot(opendmaVersion, SERVICE_VERSION, session.getRepositoryIds(), session.getSupportedQueryLanguages());
        return new ResponseEntity<ServiceRoot>(serviceRoot, HttpStatus.OK);

    }

    protected String detectOpendmaVersion() {
        String classResourceName = OdmaObject.class.getName().replace('.', '/') + ".class";
        ClassLoader classLoader = OdmaObject.class.getClassLoader();
        URL classResource = classLoader == null
                ? ClassLoader.getSystemResource(classResourceName)
                : classLoader.getResource(classResourceName);

        if (classResource != null && "jar".equals(classResource.getProtocol())) {
            try {
                JarURLConnection connection = (JarURLConnection) classResource.openConnection();
                connection.setUseCaches(false);
                try (JarFile jarFile = connection.getJarFile()) {
                    String manifestVersion = getSpecificationVersion(jarFile.getManifest());
                    if (manifestVersion != null) {
                        return manifestVersion;
                    }
                    String pomVersion = getPomPropertiesVersion(jarFile);
                    if (pomVersion != null) {
                        return pomVersion;
                    }
                }
            } catch (IOException e) {
                log.warn("Failed reading OpenDMA API version from jar", e);
            }
        }

        Package odmaPackage = OdmaObject.class.getPackage();
        if (odmaPackage != null && isNotBlank(odmaPackage.getSpecificationVersion())) {
            return odmaPackage.getSpecificationVersion().trim();
        }

        String pomVersion = getPomPropertiesVersion(classLoader);
        if (pomVersion != null) {
            return pomVersion;
        }

        log.warn("Failed detecting OpenDMA API version");
        return UNKNOWN_OPENDMA_VERSION;
    }

    private String getSpecificationVersion(Manifest manifest) {
        if (manifest == null) {
            return null;
        }
        String specificationVersion = manifest.getMainAttributes().getValue("Specification-Version");
        return isNotBlank(specificationVersion) ? specificationVersion.trim() : null;
    }

    private String getPomPropertiesVersion(JarFile jarFile) throws IOException {
        if (jarFile.getEntry(OPENDMA_API_POM_PROPERTIES) == null) {
            return null;
        }
        try (InputStream inputStream = jarFile.getInputStream(jarFile.getEntry(OPENDMA_API_POM_PROPERTIES))) {
            return getPomPropertiesVersion(inputStream);
        }
    }

    private String getPomPropertiesVersion(ClassLoader classLoader) {
        InputStream inputStream = classLoader == null
                ? ClassLoader.getSystemResourceAsStream(OPENDMA_API_POM_PROPERTIES)
                : classLoader.getResourceAsStream(OPENDMA_API_POM_PROPERTIES);
        if (inputStream == null) {
            return null;
        }
        try (InputStream closeableInputStream = inputStream) {
            return getPomPropertiesVersion(closeableInputStream);
        } catch (IOException e) {
            log.warn("Failed reading OpenDMA API version from pom.properties", e);
            return null;
        }
    }

    private String getPomPropertiesVersion(InputStream inputStream) throws IOException {
        Properties properties = new Properties();
        properties.load(inputStream);
        String version = properties.getProperty("version");
        return isNotBlank(version) ? version.trim() : null;
    }

    private boolean isNotBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    @GetMapping(value = "/repo", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ServiceObject> getRepositoryInfo(
            @RequestParam("repoId") String repoId,
            @RequestParam(value = "include", required = false) String include,
            HttpServletRequest httpRequest) {
        return repository(repoId, include, httpRequest);
    }

    @GetMapping(value = "/obj/{repoid:.+}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ServiceObject> getRepositoryInfoLegacy(
            @PathVariable("repoid") String repoId,
            @RequestParam(value = "include", required = false) String include,
            HttpServletRequest httpRequest) {
        return repository(repoId, include, httpRequest);
    }

    private ResponseEntity<ServiceObject> repository(String repoId, String include, HttpServletRequest httpRequest) {

        IncludeListSpec includeListSpec = include == null ? null  : new IncludeListSpec(IncludeSpecParser.parse(include));

        OdmaSession session;
        try {
            session = getSessionForRequest(httpRequest);
        } catch (OdmaAuthenticationException ae) {
            HttpHeaders headers = new HttpHeaders();
            headers.set("WWW-Authenticate", "Basic realm=\"OpenDMA REST Service\"");
            return new ResponseEntity<>(headers, HttpStatus.UNAUTHORIZED);
        } catch (Exception e) {
            log.error("Failed acquiring session", e);
            throw OpendmaProblem.serviceFailure();
        }

        OdmaRepository repo;
        try {
            repo = session.getRepository(parseId(repoId, "repoId"));
        } catch (OdmaObjectNotFoundException e) {
            throw OpendmaProblem.notFound();
        }
        ServiceObject serviceRoot = new ServiceObject(repo, includeListSpec, rescanPreparedProperties);
        return new ResponseEntity<ServiceObject>(serviceRoot, HttpStatus.OK);

    }

    @GetMapping(value = "/obj", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ServiceObject> getObject(
            @RequestParam("repoId") String repoId,
            @RequestParam("objId") String objId,
            @RequestParam(value = "include", required = false) String include,
            HttpServletRequest httpRequest) {
        return object(repoId, objId, include, httpRequest);
    }

    @GetMapping(value = "/obj/{repoid}/{objid:.+}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ServiceObject> getObjectLegacy(
            @PathVariable("repoid") String repoId,
            @PathVariable("objid") String objId,
            @RequestParam(value = "include", required = false) String include,
            HttpServletRequest httpRequest) {
        return object(repoId, objId, include, httpRequest);
    }

    private ResponseEntity<ServiceObject> object(String repoId, String objId, String include, HttpServletRequest httpRequest) {

        IncludeListSpec includeListSpec = include == null ? null  : new IncludeListSpec(IncludeSpecParser.parse(include));

        OdmaSession session;
        try {
            session = getSessionForRequest(httpRequest);
        } catch (OdmaAuthenticationException ae) {
            HttpHeaders headers = new HttpHeaders();
            headers.set("WWW-Authenticate", "Basic realm=\"OpenDMA REST Service\"");
            return new ResponseEntity<>(headers, HttpStatus.UNAUTHORIZED);
        } catch (Exception e) {
            log.error("Failed acquiring session", e);
            throw OpendmaProblem.serviceFailure();
        }

        OdmaQName[] propertyNames = null;
        if(includeListSpec != null && !includeListSpec.hasWildcards() && !includeListSpec.isDefaultIncluded()) {
            propertyNames = includeListSpec.getIncludedPropertyNames();
        }

        OdmaObject obj;
        try {
            obj = session.getObject(parseId(repoId, "repoId"), parseId(objId, "objId"), propertyNames);
        } catch (OdmaObjectNotFoundException e) {
            throw OpendmaProblem.notFound();
        }
        ServiceObject serviceRoot = new ServiceObject(obj, includeListSpec, rescanPreparedProperties);
        return new ResponseEntity<ServiceObject>(serviceRoot, HttpStatus.OK);

    }
    
    @GetMapping(value = "/obj-by-path", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ServiceObject> getObjectByPath(
            @RequestParam("repoId") String repoId,
            @RequestParam("path") String path,
            @RequestParam(value = "include", required = false) String include,
            HttpServletRequest httpRequest) {

        IncludeListSpec includeListSpec = include == null ? null  : new IncludeListSpec(IncludeSpecParser.parse(include));

        OdmaSession session;
        try {
            session = getSessionForRequest(httpRequest);
        } catch (OdmaAuthenticationException ae) {
            HttpHeaders headers = new HttpHeaders();
            headers.set("WWW-Authenticate", "Basic realm=\"OpenDMA REST Service\"");
            return new ResponseEntity<>(headers, HttpStatus.UNAUTHORIZED);
        } catch (Exception e) {
            log.error("Failed acquiring session", e);
            throw OpendmaProblem.serviceFailure();
        }

        OdmaQName[] propertyNames = null;
        if(includeListSpec != null && !includeListSpec.hasWildcards() && !includeListSpec.isDefaultIncluded()) {
            propertyNames = includeListSpec.getIncludedPropertyNames();
        }

        OdmaObject obj;
        try {
            obj = session.getObjectByPath(parseId(repoId, "repoId"), path, propertyNames);
        } catch (OdmaObjectNotFoundException e) {
            throw OpendmaProblem.notFound();
        }
        ServiceObject serviceRoot = new ServiceObject(obj, includeListSpec, rescanPreparedProperties);
        return new ResponseEntity<ServiceObject>(serviceRoot, HttpStatus.OK);

    }

    @GetMapping(value = "/type", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ServiceObject> getType(
            @RequestParam("repoId") String repoId,
            @RequestParam("qname") String qname,
            @RequestParam(value = "include", required = false) String include,
            HttpServletRequest httpRequest) {
        OdmaId repositoryId = parseId(repoId, "repoId");
        OdmaQName typeName = parseQName(qname, "qname");
        IncludeListSpec includeListSpec = include == null ? null : new IncludeListSpec(IncludeSpecParser.parse(include));

        OdmaSession session;
        try {
            session = getSessionForRequest(httpRequest);
        } catch (OdmaAuthenticationException e) {
            HttpHeaders headers = new HttpHeaders();
            headers.set("WWW-Authenticate", "Basic realm=\"OpenDMA REST Service\"");
            return new ResponseEntity<>(headers, HttpStatus.UNAUTHORIZED);
        } catch (Exception e) {
            log.error("Failed acquiring session", e);
            throw OpendmaProblem.serviceFailure();
        }

        try {
            OdmaClass type = session.getType(repositoryId, typeName);
            return ResponseEntity.ok(new ServiceObject(type, includeListSpec, rescanPreparedProperties));
        } catch (OdmaObjectNotFoundException e) {
            throw OpendmaProblem.notFound();
        }
    }

    @PostMapping(value = "/search", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> search(
            @RequestBody RepositorySearchRequest searchRequest,
            HttpServletRequest httpRequest) {
        return search(searchRequest.getRepoId(), searchRequest, httpRequest);
    }

    @PostMapping(value = "/search/{repoid:.+}", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> searchLegacy(
            @PathVariable("repoid") String repoId,
            @RequestBody SearchRequest searchRequest,
            HttpServletRequest httpRequest) {
        return search(repoId, searchRequest, httpRequest);
    }

    private ResponseEntity<?> search(String repoId, SearchRequest searchRequest, HttpServletRequest httpRequest) {

        OdmaId repositoryId = parseId(repoId, "repoId");
        OdmaQName language = parseQName(searchRequest.getLanguage(), "language");
        String query = searchRequest.getQuery();
        if (query == null) {
            throw OpendmaProblem.invalidRequest("The search body requires a query string.");
        }

        OdmaSession session;
        try {
            session = getSessionForRequest(httpRequest);
        } catch (OdmaAuthenticationException ae) {
            HttpHeaders headers = new HttpHeaders();
            headers.set("WWW-Authenticate", "Basic realm=\"OpenDMA REST Service\"");
            return new ResponseEntity<>(headers, HttpStatus.UNAUTHORIZED);
        } catch (Exception e) {
            log.error("Failed acquiring session", e);
            throw OpendmaProblem.serviceFailure();
        }

        OdmaSearchResult result;
        try {
            result = session.search(repositoryId, language, query);
        } catch (OdmaObjectNotFoundException e) {
            throw OpendmaProblem.notFound();
        } catch (OdmaQuerySyntaxException e) {
            throw OpendmaProblem.querySyntax(e.getMessage());
        } catch (Exception e) {
            log.error("Search failed", e);
            throw OpendmaProblem.serviceFailure();
        }
        
        List<ServiceObject> items = new LinkedList<ServiceObject>();
        for(OdmaObject obj : result.getObjects()) {
            items.add(new ServiceObject(obj, null, rescanPreparedProperties));
        }
        return new ResponseEntity<SearchResponse>(new SearchResponse(items), HttpStatus.OK);
    }

    @GetMapping(value = "/bin", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public ResponseEntity<InputStreamResource> getContent(
            @RequestParam("repoId") String repoId,
            @RequestParam("contentId") String contentId,
            HttpServletRequest httpRequest) {
        return content(repoId, contentId, httpRequest);
    }

    @GetMapping(value = "/bin/{repoid}/{contentid:.+}", produces = {"application/octet-stream"})
    public ResponseEntity<InputStreamResource> getContentLegacy(
            @PathVariable("repoid") String repoId,
            @PathVariable("contentid") String contentId,
            HttpServletRequest httpRequest) {
        return content(repoId, contentId, httpRequest);
    }

    private ResponseEntity<InputStreamResource> content(String repoId, String contentId, HttpServletRequest httpRequest) {
        OdmaId repositoryId = parseId(repoId, "repoId");

        OdmaSession session;
        try {
            session = getSessionForRequest(httpRequest);
        } catch (OdmaAuthenticationException ae) {
            HttpHeaders headers = new HttpHeaders();
            headers.set("WWW-Authenticate", "Basic realm=\"OpenDMA REST Service\"");
            return new ResponseEntity<>(headers, HttpStatus.UNAUTHORIZED);
        } catch (Exception e) {
            log.error("Failed acquiring session", e);
            throw OpendmaProblem.serviceFailure();
        }
        
        List<String> contentIdParts = SafeSplitter.split(contentId);
        if(contentIdParts.size() != 3) {
            throw OpendmaProblem.notFound();
        }
        OdmaId objectId;
        OdmaQName propName;
        try {
            objectId = new OdmaId(contentIdParts.get(0));
            propName = OdmaQName.fromString(contentIdParts.get(1));
        } catch(IllegalArgumentException iae) {
            throw OpendmaProblem.notFound();
        }
        int pos;
        try {
            pos = Integer.parseInt(contentIdParts.get(2));
        } catch(NumberFormatException nfe) {
            throw OpendmaProblem.notFound();
        }
        if(pos < 0) {
            throw OpendmaProblem.notFound();
        }
        
        try {
            OdmaObject obj;
            OdmaProperty prop;
            OdmaContent content;
            try {
                obj = session.getObject(repositoryId, objectId, null);
                prop = obj.getProperty(propName);
                if(prop.isMultiValue()) {
                    List<OdmaContent> streams = prop.getContentList();
                    if (pos >= streams.size()) {
                        throw OpendmaProblem.notFound();
                    }
                    content = streams.get(pos);
                } else {
                    if (pos != 0) {
                        throw OpendmaProblem.notFound();
                    }
                    content = prop.getContent();
                }
            } catch (OdmaObjectNotFoundException | OdmaPropertyNotFoundException e) {
                throw OpendmaProblem.notFound();
            }
            if (content == null) {
                throw OpendmaProblem.notFound();
            }
            return ContentDownload.response(content);
        } catch (OpendmaProblem e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed acquiring object and content", e);
            throw OpendmaProblem.serviceFailure();
        }

    }
    
    private static OdmaId parseId(String value, String parameter) {
        try {
            return new OdmaId(value);
        } catch (IllegalArgumentException e) {
            throw OpendmaProblem.invalidRequest(parameter + " must be a nonblank identifier.");
        }
    }

    private static OdmaQName parseQName(String value, String parameter) {
        if (value != null) {
            try {
                return OdmaQName.fromString(value);
            } catch (IllegalArgumentException e) {
                throw OpendmaProblem.invalidRequest(parameter + " must be a qualified name.");
            }
        }
        throw OpendmaProblem.invalidRequest(parameter + " is required.");
    }

    @ExceptionHandler(OpendmaProblem.class)
    public ResponseEntity<byte[]> handleProblem(OpendmaProblem problem) {
        return problem.toResponse();
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<byte[]> missingRequestParameter(MissingServletRequestParameterException ex) {
        return OpendmaProblem.invalidRequest("Missing required query parameter: " + ex.getParameterName()).toResponse();
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<byte[]> invalidBody() {
        return OpendmaProblem.invalidRequest("The search body must be a JSON object with string fields.").toResponse();
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<byte[]> handleOther(Exception ex, HttpServletRequest request,
            HttpServletResponse response) throws Exception {
        if (response.isCommitted()) {
            if (MediaType.APPLICATION_OCTET_STREAM_VALUE.equals(response.getContentType())) {
                ContentTransferAbort.abort(request, ex);
            }
            throw ex;
        }
        if (MediaType.APPLICATION_OCTET_STREAM_VALUE.equals(response.getContentType())) {
            response.reset();
        }
        log.error("OpenDMA request failed", ex);
        return OpendmaProblem.serviceFailure().toResponse();
    }

    private OdmaSession getSessionForRequest(HttpServletRequest httpRequest) throws OdmaException {

        HttpSession httpSession = httpRequest.getSession(true);
        OdmaSession session = (OdmaSession) httpSession.getAttribute("odmaSession");
        String authMethod = (String) httpSession.getAttribute("odmaAuthMethod");
        
        String authHeader = httpRequest.getHeader("Authorization");
        
        if (authHeader == null) {
            if (session != null) {
                if("NONE".equals(authMethod)) {
                    return session;
                } else {
                    // OdmaSession stored in HttpSession has been authenticated with credentials, but we don't have an "Authorization" header
                    // Request it so we can compare
                    throw new OdmaAuthenticationException();
                }
            }
            if(!ssoSupport) {
                throw new OdmaAuthenticationException();
            }
            session = sessionProvider.getSession();
            if (session != null) {
                httpSession.setAttribute("odmaSession", session);
                httpSession.setAttribute("odmaAuthMethod", "NONE");
            }
        } else  if(authHeader.toLowerCase().startsWith("basic ")) {
            String base64Credentials = authHeader.substring(6).trim();
            byte[] credDecoded = Base64Coder.decode(base64Credentials);
            // byte[] credDecoded = Base64.getDecoder().decode(base64Credentials);
            String credentials = new String(credDecoded, StandardCharsets.UTF_8);
            if (session != null) {
                if("BASIC".equals(authMethod)) {
                    if(sha256(credentials).equals(httpSession.getAttribute("odmaCredentialsHash"))) {
                        return session;
                    } else {
                        return null;
                    }
                } else {
                    session.close();
                    session = null;
                    httpSession.removeAttribute("odmaSession");
                    httpSession.removeAttribute("odmaAuthMethod");
                }
            }
            final String[] credentialsParts = credentials.split(":", 2);
            if (credentialsParts.length != 2) {
                return null;
            }
            session = sessionProvider.getSessionForAccount(credentialsParts[0], credentialsParts[1]);
            if (session != null) {
                httpSession.setAttribute("odmaSession", session);
                httpSession.setAttribute("odmaAuthMethod", "BASIC");
                httpSession.setAttribute("odmaCredentialsHash", sha256(credentials));
            }
        } else  if(authHeader.toLowerCase().startsWith("bearer ")) {
            String bearerToken = authHeader.substring(7).trim();
            if (session != null) {
                if("TOKEN".equals(authMethod)) {
                    if(sha256(bearerToken).equals(httpSession.getAttribute("odmaTokenHash"))) {
                        return session;
                    } else {
                        return null;
                    }
                } else {
                    session.close();
                    session = null;
                    httpSession.removeAttribute("odmaSession");
                    httpSession.removeAttribute("odmaAuthMethod");
                }
            }
            session = sessionProvider.getSessionWithToken(new OdmaQName("http","Bearer"), bearerToken);
            if (session != null) {
                httpSession.setAttribute("odmaSession", session);
                httpSession.setAttribute("odmaAuthMethod", "TOKEN");
                httpSession.setAttribute("odmaTokenHash", sha256(bearerToken));
            }
        }

        return session;
    }

    public static String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] encoded = digest.digest(input.getBytes(StandardCharsets.UTF_8));

            StringBuilder hexString = new StringBuilder();
            for (byte b : encoded) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }

            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not found", e);
        }
    }

}
